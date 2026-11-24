package com.example.arrabbitgarden.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Положение задней камеры относительно локальной системы ENU:
 * East (+X), North (+Y), Up (+Z). Оси камеры: вправо, вверх, вперёд.
 *
 * В отличие от простой формулы «азимут -> X», учитывает крен и наклон телефона.
 * Чистый Kotlin: математика тестируется на JVM без Android и без ARCore.
 */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun norm() = sqrt(dot(this))
    fun normalized(): Vec3 = this * (1.0 / norm().coerceAtLeast(1e-9))
}

data class CameraPoint(val right: Double, val up: Double, val forward: Double)

data class ScreenPoint(val xFraction: Double, val yFraction: Double, val inFront: Boolean) {
    fun within(margin: Double = 0.0): Boolean = inFront &&
        xFraction >= -margin && xFraction <= 1.0 + margin &&
        yFraction >= -margin && yFraction <= 1.0 + margin
}

data class CameraBasis(val right: Vec3, val up: Vec3, val forward: Vec3) {
    fun toCamera(world: Vec3) = CameraPoint(world.dot(right), world.dot(up), world.dot(forward))
    val headingDegrees: Double get() = normalize360(Math.toDegrees(atan2(forward.x, forward.y)))
    val elevationDegrees: Double get() = Math.toDegrees(atan2(forward.z, sqrt(forward.x * forward.x + forward.y * forward.y)))

    companion object {
        /** Из Android SensorManager.getRotationMatrix(): row-major device -> магнитный ENU. */
        fun fromAndroidRotation(r: FloatArray, declinationDeg: Double): CameraBasis {
            require(r.size >= 9)
            fun trueEnu(v: Vec3): Vec3 {
                val d = Math.toRadians(declinationDeg)
                val c = cos(d); val s = sin(d)
                return Vec3(v.x * c + v.y * s, v.y * c - v.x * s, v.z)
            }
            // Для задней камеры портретного телефона оптическая ось = -Z устройства.
            val right = trueEnu(Vec3(r[0].toDouble(), r[3].toDouble(), r[6].toDouble())).normalized()
            val up = trueEnu(Vec3(r[1].toDouble(), r[4].toDouble(), r[7].toDouble())).normalized()
            val forward = trueEnu(Vec3(-r[2].toDouble(), -r[5].toDouble(), -r[8].toDouble())).normalized()
            return CameraBasis(right, up, forward)
        }

        /** Математический reference для тестов: камера смотрит на север, X — восток, Y — вверх. */
        fun facingNorth() = CameraBasis(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), Vec3(0.0, 1.0, 0.0))
        fun normalize360(value: Double): Double = ((value % 360.0) + 360.0) % 360.0
    }
}

object CameraProjection {
    private const val EARTH_RADIUS = 6_371_000.0

    /** Приближённая локальная ENU-позиция для сотен метров: физическая горизонтальная разница. */
    fun enuMeters(originLat: Double, originLon: Double, targetLat: Double, targetLon: Double, upMeters: Double = 0.0): Vec3 {
        val latMean = Math.toRadians((originLat + targetLat) * 0.5)
        return Vec3(
            EARTH_RADIUS * Math.toRadians(targetLon - originLon) * cos(latMean),
            EARTH_RADIUS * Math.toRadians(targetLat - originLat),
            upMeters
        )
    }

    fun project(camera: CameraPoint, horizontalFovDegrees: Double, aspectWidthOverHeight: Double): ScreenPoint {
        if (camera.forward <= 0.1) return ScreenPoint(Double.NaN, Double.NaN, false)
        val halfTangentX = tan(Math.toRadians(horizontalFovDegrees.coerceIn(18.0, 110.0) * 0.5))
        val halfTangentY = halfTangentX / aspectWidthOverHeight.coerceIn(0.2, 3.0)
        val x = 0.5 + camera.right / (2.0 * camera.forward * halfTangentX)
        val y = 0.5 - camera.up / (2.0 * camera.forward * halfTangentY)
        return ScreenPoint(x, y, true)
    }

    fun visibleHorizontalFovFromVertical(verticalFovDeg: Double, viewportAspect: Double): Double =
        Math.toDegrees(2.0 * kotlin.math.atan(tan(Math.toRadians(verticalFovDeg / 2.0)) * viewportAspect))
            .coerceIn(18.0, 100.0)
}
