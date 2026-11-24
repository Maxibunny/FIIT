package com.example.arimagegallery

import kotlin.math.tan

/**
 * Данные о камере, необходимые для перехода от 3D-координат к пикселям изображения.
 *
 * В идеальном случае Camera2 отдаёт физическое фокусное расстояние и размер сенсора.
 * На отдельных Huawei/vendor-прошивках metadata могут быть неполными. Поэтому здесь
 * есть fallback через приблизительный горизонтальный угол обзора.
 */
data class CameraCalibrationSource(
    val focalLengthMm: Double? = null,
    val sensorWidthMm: Double? = null,
    val sensorHeightMm: Double? = null,
    val fallbackHorizontalFovDeg: Double = 62.0
) {
    /** true означает, что физические Camera2 metadata использовать нельзя. */
    val isApproximate: Boolean
        get() = focalLengthMm == null || sensorWidthMm == null || sensorHeightMm == null ||
            focalLengthMm <= 0.0 || sensorWidthMm <= 0.0 || sensorHeightMm <= 0.0

    /**
     * Переводит параметры конкретной камеры в pinhole intrinsics текущего кадра.
     *
     * fx/fy — фокусное расстояние в пикселях;
     * cx/cy — главная точка, здесь берём центр кадра.
     */
    fun forFrame(frameWidth: Int, frameHeight: Int): CameraIntrinsics {
        if (!isApproximate) {
            val focal = requireNotNull(focalLengthMm)
            val sensorW = requireNotNull(sensorWidthMm)
            val sensorH = requireNotNull(sensorHeightMm)
            val portrait = frameHeight > frameWidth

            // После ручного поворота Y-plane portrait-кадр фактически меняет оси сенсора.
            val physicalWidth = if (portrait) sensorH else sensorW
            val physicalHeight = if (portrait) sensorW else sensorH

            return CameraIntrinsics(
                fx = focal / physicalWidth * frameWidth,
                fy = focal / physicalHeight * frameHeight,
                cx = frameWidth / 2.0,
                cy = frameHeight / 2.0
            )
        }

        // Запасная pinhole-модель. Для лабораторной этого достаточно, чтобы модель
        // визуально держалась на найденной плоскости даже при неполных vendor metadata.
        val fovRad = Math.toRadians(fallbackHorizontalFovDeg.coerceIn(35.0, 95.0))
        val focalPx = frameWidth / (2.0 * tan(fovRad / 2.0))
        return CameraIntrinsics(
            fx = focalPx,
            fy = focalPx,
            cx = frameWidth / 2.0,
            cy = frameHeight / 2.0
        )
    }

    companion object {
        /** Создаёт безопасную приблизительную калибровку. */
        fun approximate(): CameraCalibrationSource = CameraCalibrationSource()
    }
}

/** Внутренние параметры камеры в пикселях для конкретного кадра. */
data class CameraIntrinsics(
    val fx: Double,
    val fy: Double,
    val cx: Double,
    val cy: Double
)

/**
 * Результат УСПЕШНОГО распознавания метки.
 *
 * corners — TL, TR, BR, BL в координатах анализируемого кадра;
 * rotation/translation — pose из системы координат метки в систему камеры;
 * goodMatches/inliers — числа для диагностики и демонстрации работы алгоритма.
 */
data class TrackingResult(
    val corners: FloatArray,
    val frameWidth: Int,
    val frameHeight: Int,
    val rotation: DoubleArray,
    val translation: DoubleArray,
    val intrinsics: CameraIntrinsics,
    val goodMatches: Int,
    val inliers: Int
)

/**
 * На каком этапе текущий кадр перестал проходить проверку.
 * Эти состояния не нужны для математики AR, но очень полезны при отладке на реальном телефоне.
 */
enum class TrackingStage {
    TRACKED,
    NO_FEATURES,
    TOO_FEW_MATCHES,
    HOMOGRAPHY_FAILED,
    TOO_FEW_INLIERS,
    BAD_QUADRILATERAL,
    POSE_FAILED,
    INTERNAL_ERROR
}

/**
 * Диагностические числа одного анализируемого кадра.
 * frameKeypoints показывает, насколько «информативен» текущий кадр для ORB.
 */
data class TrackingDiagnostics(
    val stage: TrackingStage,
    val frameKeypoints: Int = 0,
    val goodMatches: Int = 0,
    val inliers: Int = 0
) {
    /** Короткая строка, которую можно показывать прямо поверх камеры. */
    fun toUiText(): String = when (stage) {
        TrackingStage.TRACKED ->
            "ORB: $frameKeypoints точек • matches: $goodMatches • RANSAC: $inliers"

        TrackingStage.NO_FEATURES ->
            "ORB: мало признаков • приблизьте метку и уберите блики"

        TrackingStage.TOO_FEW_MATCHES ->
            "ORB: $frameKeypoints точек • совпадений: $goodMatches"

        TrackingStage.HOMOGRAPHY_FAILED ->
            "Совпадения есть ($goodMatches), но homography не построена"

        TrackingStage.TOO_FEW_INLIERS ->
            "RANSAC: $inliers/$goodMatches • держите метку видимой целиком"

        TrackingStage.BAD_QUADRILATERAL ->
            "Контур нестабилен • отодвиньтесь или уменьшите наклон"

        TrackingStage.POSE_FAILED ->
            "Метка найдена, но pose не рассчитан"

        TrackingStage.INTERNAL_ERROR ->
            "Один кадр пропущен • трекер продолжает работу"
    }
}

/**
 * ImageTracker всегда возвращает объект этого типа.
 * result == null означает, что метка на этом конкретном кадре не подтверждена.
 */
data class TrackerOutput(
    val result: TrackingResult?,
    val diagnostics: TrackingDiagnostics
)
