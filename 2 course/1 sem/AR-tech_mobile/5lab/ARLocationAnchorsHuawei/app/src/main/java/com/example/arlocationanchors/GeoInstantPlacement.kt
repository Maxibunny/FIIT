package com.example.arlocationanchors

import kotlin.math.cos
import kotlin.math.sin

/**
 * Немедленный 3D-предпросмотр для POI прямо у ног пользователя.
 * GPS с точностью в метры НЕ может указать физическую точку на столе:
 * эта приблизительная виртуальная позиция основана на сохранённом направлении
 * камеры. Для настоящей привязки используйте отдельно OpenCV/ARCore.
 */
object GeoInstantPlacement {
    private const val PREVIEW_DISTANCE_METERS = 2.2

    fun cameraPoint(poi: GeoAnchor, basis: CameraBasis?): CameraPoint {
        val bearing = poi.previewBearingDegrees
        val elevation = poi.previewElevationDegrees
        if (bearing == null || elevation == null || basis == null ||
            !bearing.isFinite() || !elevation.isFinite()) {
            // На телефонах без датчика ориентации модель всё равно видна сразу;
            // при таком fallback она может двигаться вместе с камерой.
            return CameraPoint(0.0, -0.15, PREVIEW_DISTANCE_METERS)
        }
        val azimuth = Math.toRadians(bearing)
        val tilt = Math.toRadians(elevation.coerceIn(-85.0, 85.0))
        val direction = Vec3(
            cos(tilt) * sin(azimuth),
            cos(tilt) * cos(azimuth),
            sin(tilt)
        )
        return basis.toCamera(direction * PREVIEW_DISTANCE_METERS)
    }

    /** Соседние POI, созданные с одного места, не должны перекрывать друг друга. */
    fun bearingOffset(existingNearbyCount: Int): Double {
        if (existingNearbyCount <= 0) return 0.0
        val row = (existingNearbyCount + 1) / 2
        return row.coerceAtMost(6) * (if (existingNearbyCount % 2 == 1) -12.0 else 12.0)
    }
}
