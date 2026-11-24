package com.example.arlocationanchors

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Чистая географическая математика без Android API.
 * Отдельный объект удобен тем, что формулы можно проверять обычным JVM/Python-тестом.
 */
object GeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    /** Расстояние между двумя координатами по формуле haversine. */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)

        val a = sin(dPhi / 2.0) * sin(dPhi / 2.0) +
            cos(phi1) * cos(phi2) * sin(dLambda / 2.0) * sin(dLambda / 2.0)
        // Численная устойчивость вблизи противоположных точек земного шара.
        val boundedA = a.coerceIn(0.0, 1.0)
        val c = 2.0 * atan2(sqrt(boundedA), sqrt(1.0 - boundedA))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Начальный азимут от точки 1 к точке 2: 0° = север, 90° = восток.
     * Результат всегда нормализован в [0, 360).
     */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)

        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return normalize360(Math.toDegrees(atan2(y, x)))
    }

    /** Приводит любой угол к диапазону [0, 360). */
    fun normalize360(value: Double): Double {
        var out = value % 360.0
        if (out < 0.0) out += 360.0
        return out
    }

    /**
     * Кратчайшая разница углов в [-180, 180].
     * Например, цель 5°, камера 355° -> +10°, а не -350°.
     */
    fun signedAngleDifference(target: Double, current: Double): Double {
        var diff = normalize360(target) - normalize360(current)
        if (diff > 180.0) diff -= 360.0
        if (diff < -180.0) diff += 360.0
        return diff
    }
}
