package com.example.arimagegallery

import android.content.Context
import android.graphics.BitmapFactory
import androidx.camera.core.ImageProxy
import org.opencv.android.Utils
import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.DMatch
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.features2d.BFMatcher
import org.opencv.features2d.ORB
import org.opencv.imgproc.Imgproc
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max

/**
 * Собственный planar Image Tracker без ARCore и Google Play Services for AR.
 *
 * Вся цепочка на одном кадре:
 *  1. CameraX отдаёт Y-plane (градации серого).
 *  2. ORB ищет характерные точки и строит бинарные дескрипторы.
 *  3. BFMatcher сопоставляет дескрипторы кадра с эталоном marker_target.png.
 *  4. Lowe ratio test удаляет неоднозначные пары.
 *  5. RANSAC + findHomography оставляет геометрически согласованные совпадения.
 *  6. Homography переносит четыре угла эталона в координаты кадра.
 *  7. solvePnP вычисляет 3D pose плоскости метки относительно камеры.
 *  8. TrackingResult уходит в OpenGlArView, а модель рисует GPU через OpenGL ES.
 *
 * Почему именно так для Huawei P Smart 2021:
 * ARCore на таких конфигурациях может зависеть от отсутствующих Google-компонентов.
 * Здесь трекинг полностью локальный: CameraX + OpenCV внутри APK.
 */
class ImageTracker(
    context: Context,
    assetName: String = MarkerConfig.ASSET_NAME
) {
    companion object {
        /** Минимум хороших descriptor matches до попытки строить homography. */
        private const val MIN_GOOD_MATCHES = 12

        /** Минимум геометрически согласованных RANSAC-inliers. */
        private const val MIN_INLIERS = 8

        /** Минимальная доля inliers среди прошедших Lowe test совпадений. */
        private const val MIN_INLIER_RATIO = 0.38

        /** Чем меньше число, тем строже Lowe ratio test. */
        private const val LOWE_RATIO = 0.75f

        /** Допустимая ошибка reprojection для RANSAC в пикселях. */
        private const val RANSAC_REPROJECTION_THRESHOLD_PX = 4.0

        /** Сглаживание углов: 0 = очень плавно/медленно, 1 = без сглаживания. */
        private const val CORNER_SMOOTHING_ALPHA = 0.42
    }

    /**
     * ORB выбран из-за скорости и отсутствия патентных/внешних runtime-зависимостей.
     * 900 features достаточно для 640x480 и не перегружает слабый мобильный CPU.
     */
    private val orb = ORB.create(
        900,            // nfeatures: верхняя граница числа ключевых точек
        1.2f,           // scaleFactor пирамиды
        8,              // nlevels
        31,             // edgeThreshold
        0,              // firstLevel
        2,              // WTA_K
        ORB.HARRIS_SCORE,
        31,             // patchSize
        12              // fastThreshold: чуть мягче ради технической ч/б метки
    )

    /** ORB-descriptors бинарные, поэтому используем Hamming distance. */
    private val matcher = BFMatcher.create(Core.NORM_HAMMING, false)

    /** Эталонная метка и её признаки вычисляются ОДИН раз при старте приложения. */
    private val templateGray = Mat()
    private val templateKeypoints = MatOfKeyPoint()
    private val templateDescriptors = Mat()
    private val templateSize: Pair<Int, Int>

    /** Можно вывести на защите: сколько признаков содержит сама эталонная метка. */
    val templateFeatureCount: Int
        get() = templateKeypoints.rows().toInt()

    /** Предыдущие углы используются только для визуального сглаживания дрожания. */
    private var previousCorners: Array<Point>? = null

    init {
        // PNG хранится в assets, то есть является частью APK и не требует интернета.
        val bitmap = try {
            context.assets.open(assetName).use(BitmapFactory::decodeStream)
        } catch (e: IOException) {
            throw IllegalStateException("Не удалось открыть $assetName", e)
        } ?: throw IllegalStateException("Не удалось декодировать $assetName")

        // OpenCV удобнее работать с Mat. ORB цвет не нужен, переводим в grayscale.
        val rgba = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        Imgproc.cvtColor(rgba, templateGray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        bitmap.recycle()

        val emptyMask = Mat()
        orb.detectAndCompute(templateGray, emptyMask, templateKeypoints, templateDescriptors)
        emptyMask.release()

        require(!templateDescriptors.empty()) {
            "На $assetName не найдено ORB-признаков"
        }

        templateSize = templateGray.cols() to templateGray.rows()
    }

    /**
     * Анализирует один ImageProxy от CameraX.
     *
     * Метод никогда не должен «ронять» поток камеры из-за обычной неудачи распознавания:
     * вместо исключений по нормальным веткам возвращается TrackerOutput с diagnostics.
     */
    fun process(
        image: ImageProxy,
        calibrationSource: CameraCalibrationSource
    ): TrackerOutput {
        val frame = imageProxyToGray(image)
        val frameKeypoints = MatOfKeyPoint()
        val frameDescriptors = Mat()

        try {
            // 1. Ищем ORB-признаки на текущем кадре.
            val frameMask = Mat()
            orb.detectAndCompute(frame, frameMask, frameKeypoints, frameDescriptors)
            frameMask.release()

            val frameFeatureCount = frameKeypoints.rows().toInt()
            if (frameDescriptors.empty() || frameFeatureCount < 4) {
                return output(TrackingStage.NO_FEATURES, frameFeatureCount)
            }

            // 2. Сопоставляем эталонные descriptors с descriptors текущего кадра.
            val goodMatches = findGoodMatches(templateDescriptors, frameDescriptors)
            if (goodMatches.size < MIN_GOOD_MATCHES) {
                return output(
                    stage = TrackingStage.TOO_FEW_MATCHES,
                    frameKeypoints = frameFeatureCount,
                    goodMatches = goodMatches.size
                )
            }

            val templateKp = templateKeypoints.toArray()
            val frameKp = frameKeypoints.toArray()
            val templatePoints = MatOfPoint2f()
            val scenePoints = MatOfPoint2f()

            templatePoints.fromList(goodMatches.map { match -> templateKp[match.queryIdx].pt })
            scenePoints.fromList(goodMatches.map { match -> frameKp[match.trainIdx].pt })

            // 3. RANSAC оценивает planar homography и создаёт маску inlier/outlier.
            val inlierMask = Mat()
            val homography = Calib3d.findHomography(
                templatePoints,
                scenePoints,
                Calib3d.RANSAC,
                RANSAC_REPROJECTION_THRESHOLD_PX,
                inlierMask
            )

            if (homography.empty()) {
                templatePoints.release()
                scenePoints.release()
                inlierMask.release()
                homography.release()
                return output(
                    TrackingStage.HOMOGRAPHY_FAILED,
                    frameFeatureCount,
                    goodMatches.size
                )
            }

            val inliers = Core.countNonZero(inlierMask)
            val inlierRatio = inliers.toDouble() / goodMatches.size.toDouble()

            templatePoints.release()
            scenePoints.release()
            inlierMask.release()

            if (inliers < MIN_INLIERS || inlierRatio < MIN_INLIER_RATIO) {
                homography.release()
                return output(
                    TrackingStage.TOO_FEW_INLIERS,
                    frameFeatureCount,
                    goodMatches.size,
                    inliers
                )
            }

            // 4. Переносим 4 угла шаблона в текущий кадр.
            val rawCorners = projectTemplateCorners(homography)
            homography.release()

            // Защита от ложной homography: площадь, границы кадра, длины рёбер, выпуклость.
            if (!isReasonableQuadrilateral(rawCorners, frame.cols(), frame.rows())) {
                return output(
                    TrackingStage.BAD_QUADRILATERAL,
                    frameFeatureCount,
                    goodMatches.size,
                    inliers
                )
            }

            // 5. Сглаживаем только уже подтверждённую геометрию.
            val corners = smooth(rawCorners)

            // 6. Вычисляем матрицу камеры именно под размер текущего повернутого кадра.
            val intrinsics = calibrationSource.forFrame(frame.cols(), frame.rows())

            // 7. Из 2D углов и известного размера плоской метки получаем 3D pose.
            val pose = estimatePose(corners, intrinsics)
                ?: return output(
                    TrackingStage.POSE_FAILED,
                    frameFeatureCount,
                    goodMatches.size,
                    inliers
                )

            val result = TrackingResult(
                corners = corners.flatMap { listOf(it.x.toFloat(), it.y.toFloat()) }.toFloatArray(),
                frameWidth = frame.cols(),
                frameHeight = frame.rows(),
                rotation = pose.first,
                translation = pose.second,
                intrinsics = intrinsics,
                goodMatches = goodMatches.size,
                inliers = inliers
            )

            return TrackerOutput(
                result = result,
                diagnostics = TrackingDiagnostics(
                    stage = TrackingStage.TRACKED,
                    frameKeypoints = frameFeatureCount,
                    goodMatches = goodMatches.size,
                    inliers = inliers
                )
            )
        } catch (_: Exception) {
            // MainActivity продолжит анализ следующих кадров; камера не должна останавливаться.
            return output(TrackingStage.INTERNAL_ERROR)
        } finally {
            frame.release()
            frameKeypoints.release()
            frameDescriptors.release()
        }
    }

    /** Удобный конструктор результата для веток, где метка не подтверждена. */
    private fun output(
        stage: TrackingStage,
        frameKeypoints: Int = 0,
        goodMatches: Int = 0,
        inliers: Int = 0
    ): TrackerOutput = TrackerOutput(
        result = null,
        diagnostics = TrackingDiagnostics(stage, frameKeypoints, goodMatches, inliers)
    )

    /**
     * KNN match(k=2) + Lowe ratio test.
     * Если первый кандидат существенно лучше второго, совпадение считаем достаточно уникальным.
     */
    private fun findGoodMatches(query: Mat, train: Mat): List<DMatch> {
        val knn = mutableListOf<MatOfDMatch>()
        matcher.knnMatch(query, train, knn, 2)

        val good = ArrayList<DMatch>(knn.size)
        knn.forEach { pairMat ->
            val pair = pairMat.toArray()
            if (pair.size >= 2 && pair[0].distance < LOWE_RATIO * pair[1].distance) {
                good += pair[0]
            }
            pairMat.release()
        }
        return good
    }

    /** Преобразует TL/TR/BR/BL эталона через найденную homography. */
    private fun projectTemplateCorners(homography: Mat): Array<Point> {
        val (w, h) = templateSize
        val sourceCorners = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((w - 1).toDouble(), 0.0),
            Point((w - 1).toDouble(), (h - 1).toDouble()),
            Point(0.0, (h - 1).toDouble())
        )
        val destinationCorners = MatOfPoint2f()
        Core.perspectiveTransform(sourceCorners, destinationCorners, homography)
        val result = destinationCorners.toArray()
        sourceCorners.release()
        destinationCorners.release()
        return result
    }

    /**
     * Exponential moving average для четырёх углов.
     * Сглаживание полезно на старой мобильной камере, где автофокус/шум двигают keypoints.
     */
    private fun smooth(current: Array<Point>): Array<Point> {
        val previous = previousCorners
        if (previous == null || previous.size != 4) {
            previousCorners = current.map { Point(it.x, it.y) }.toTypedArray()
            return current
        }

        val smoothed = Array(4) { i ->
            Point(
                previous[i].x * (1.0 - CORNER_SMOOTHING_ALPHA) +
                    current[i].x * CORNER_SMOOTHING_ALPHA,
                previous[i].y * (1.0 - CORNER_SMOOTHING_ALPHA) +
                    current[i].y * CORNER_SMOOTHING_ALPHA
            )
        }
        previousCorners = smoothed.map { Point(it.x, it.y) }.toTypedArray()
        return smoothed
    }

    /**
     * Pose estimation плоского квадрата.
     *
     * objectPoints — реальные углы метки в метрах относительно её центра;
     * imagePoints — те же четыре угла в пикселях камеры.
     */
    private fun estimatePose(
        corners: Array<Point>,
        intrinsics: CameraIntrinsics
    ): Pair<DoubleArray, DoubleArray>? {
        val halfW = MarkerConfig.WIDTH_M / 2.0
        val halfH = MarkerConfig.HEIGHT_M / 2.0

        // Порядок обязан совпадать с template corners: TL, TR, BR, BL.
        val objectPoints = MatOfPoint3f(
            Point3(-halfW, +halfH, 0.0),
            Point3(+halfW, +halfH, 0.0),
            Point3(+halfW, -halfH, 0.0),
            Point3(-halfW, -halfH, 0.0)
        )
        val imagePoints = MatOfPoint2f(*corners)

        val cameraMatrix = Mat.eye(3, 3, CvType.CV_64F)
        cameraMatrix.put(0, 0, intrinsics.fx)
        cameraMatrix.put(0, 2, intrinsics.cx)
        cameraMatrix.put(1, 1, intrinsics.fy)
        cameraMatrix.put(1, 2, intrinsics.cy)

        // Для учебного проекта остаточную lens distortion считаем нулевой.
        // Это не мешает основной демонстрации planar tracking + 3D pose.
        val distortion = MatOfDouble(0.0, 0.0, 0.0, 0.0, 0.0)
        val rvec = Mat()
        val tvec = Mat()

        val ok = Calib3d.solvePnP(
            objectPoints,
            imagePoints,
            cameraMatrix,
            distortion,
            rvec,
            tvec,
            false,
            Calib3d.SOLVEPNP_IPPE
        )

        if (!ok || tvec.empty()) {
            objectPoints.release()
            imagePoints.release()
            cameraMatrix.release()
            distortion.release()
            rvec.release()
            tvec.release()
            return null
        }

        // OpenCV возвращает Rodrigues rotation vector; для рендера удобнее матрица 3x3.
        val rotationMat = Mat()
        Calib3d.Rodrigues(rvec, rotationMat)

        val rotation = DoubleArray(9)
        val translation = DoubleArray(3)
        rotationMat.get(0, 0, rotation)
        tvec.get(0, 0, translation)

        objectPoints.release()
        imagePoints.release()
        cameraMatrix.release()
        distortion.release()
        rvec.release()
        tvec.release()
        rotationMat.release()

        // Z <= 0 означало бы, что плоскость математически оказалась за камерой.
        if (translation[2] <= 0.0 || translation.any { !it.isFinite() }) return null
        return rotation to translation
    }

    /**
     * Отсекает очевидно ложные четырёхугольники до solvePnP.
     * Это заметно снижает случайные «вспышки» модели на похожих контрастных объектах.
     */
    private fun isReasonableQuadrilateral(
        points: Array<Point>,
        width: Int,
        height: Int
    ): Boolean {
        if (points.size != 4 || points.any { !it.x.isFinite() || !it.y.isFinite() }) return false

        // Shoelace formula: метка должна занимать хотя бы ~1% анализируемого кадра.
        var twiceArea = 0.0
        for (i in 0 until 4) {
            val a = points[i]
            val b = points[(i + 1) % 4]
            twiceArea += a.x * b.y - b.x * a.y
        }
        val area = abs(twiceArea) / 2.0
        val frameArea = width.toDouble() * height.toDouble()
        if (area < frameArea * 0.010 || area > frameArea * 1.25) return false

        // Homography может немного вывести угол за экран, но не должна «улетать» далеко.
        val marginX = width * 0.25
        val marginY = height * 0.25
        if (points.any {
                it.x < -marginX || it.x > width + marginX ||
                    it.y < -marginY || it.y > height + marginY
            }
        ) return false

        // Любое ребро должно иметь разумную длину.
        val minEdgePx = max(width, height) * 0.02
        for (i in 0 until 4) {
            val a = points[i]
            val b = points[(i + 1) % 4]
            val dx = a.x - b.x
            val dy = a.y - b.y
            if (dx * dx + dy * dy < minEdgePx * minEdgePx) return false
        }

        // Все последовательные повороты должны иметь один знак -> контур выпуклый,
        // без самопересечения типа «бантик».
        var expectedSign = 0
        for (i in 0 until 4) {
            val a = points[i]
            val b = points[(i + 1) % 4]
            val c = points[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-6) return false
            val sign = if (cross > 0.0) 1 else -1
            if (expectedSign == 0) expectedSign = sign else if (sign != expectedSign) return false
        }

        return true
    }

    /**
     * CameraX отдаёт YUV_420_888. ORB нужен только яркостный Y-plane, поэтому мы не тратим
     * CPU на преобразование YUV -> RGB. Это важно для Kirin 710A.
     */
    private fun imageProxyToGray(image: ImageProxy): Mat {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        val grayBytes = ByteArray(width * height)

        if (pixelStride == 1 && rowStride == width) {
            buffer.rewind()
            buffer.get(grayBytes, 0, grayBytes.size)
        } else {
            // Vendor-камеры иногда добавляют padding в конец строки.
            var out = 0
            for (row in 0 until height) {
                val rowStart = row * rowStride
                for (col in 0 until width) {
                    grayBytes[out++] = buffer.get(rowStart + col * pixelStride)
                }
            }
        }

        val raw = Mat(height, width, CvType.CV_8UC1).apply {
            put(0, 0, grayBytes)
        }

        // Не заставляем CameraX перепаковывать кадр. Поворачиваем Y-plane сами по metadata.
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360
        if (rotation == 0) return raw

        val rotated = Mat()
        when (rotation) {
            90 -> Core.rotate(raw, rotated, Core.ROTATE_90_CLOCKWISE)
            180 -> Core.rotate(raw, rotated, Core.ROTATE_180)
            270 -> Core.rotate(raw, rotated, Core.ROTATE_90_COUNTERCLOCKWISE)
            else -> return raw // CameraX обычно отдаёт только 0/90/180/270.
        }
        raw.release()
        return rotated
    }

    /** Вызывается после нескольких подряд потерянных кадров, чтобы не тянуть старую позу. */
    fun resetSmoothing() {
        previousCorners = null
    }

    /** Освобождаем native OpenCV memory при уничтожении Activity. */
    fun release() {
        templateGray.release()
        templateKeypoints.release()
        templateDescriptors.release()
        orb.clear()
        matcher.clear()
    }
}
