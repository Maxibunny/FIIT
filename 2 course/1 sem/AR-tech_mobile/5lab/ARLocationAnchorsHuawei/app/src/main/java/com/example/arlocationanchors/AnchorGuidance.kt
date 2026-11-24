package com.example.arlocationanchors

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Экранный навигатор работает независимо от 3D-трекинга.
 * Направление из GPS можно показывать всегда, но оно приблизительно,
 * а при расстоянии внутри GPS-погрешности направление вовсе не вычисляется.
 * Это НЕ физическая 3D-привязка: её обеспечивает ArUco + solvePnP.
 */
data class AnchorGuide(
    val anchorId: Long? = null,
    val title: String,
    val detail: String,
    val directionDegrees: Double? = null,
    val distanceMeters: Double? = null,
    val ready: Boolean = false,
    val tracked: Boolean = false,
    val close: Boolean = false
)

object AnchorGuidance {
    fun select(
        anchors: List<GeoAnchor>,
        latitude: Double?, longitude: Double?,
        accuracyMeters: Float?, headingDegrees: Float?,
        cutoffMeters: Double,
        preferredId: Long = -1,
        planeAnchorId: Long? = null,
        planeVisible: Boolean = false,
        planeRecognized: Boolean = false,
        precisionEnabled: Boolean = false
    ): AnchorGuide {
        val candidates = anchors.filter { !it.hidden }
        if (candidates.isEmpty()) return AnchorGuide(title = "Нет меток", detail = "Нажми «+ Метка»")
        val byId = candidates.firstOrNull { it.id == preferredId }
        val target = byId ?: if (latitude != null && longitude != null)
            candidates.minByOrNull { GeoMath.distanceMeters(latitude, longitude, it.latitude, it.longitude) }!!
        else candidates.first()
        val name = target.name
        if (latitude == null || longitude == null) return AnchorGuide(
            anchorId = target.id, title = name, detail = "Ищем GPS · нажми для выбора метки"
        )
        val distance = GeoMath.distanceMeters(latitude, longitude, target.latitude, target.longitude)
        // Результат всегда доступен: даже метка за радиусом остаётся в навигаторе.
        if (distance > cutoffMeters) {
            val turn = if (headingDegrees == null) null else GeoMath.signedAngleDifference(
                GeoMath.bearingDegrees(latitude, longitude, target.latitude, target.longitude),
                headingDegrees.toDouble())
            return AnchorGuide(target.id, name,
                "${meters(distance)} · за AR-радиусом ${cutoffMeters.roundToInt()} м",
                directionDegrees = turn, distanceMeters = distance)
        }
        val near = distance < FixQuality.nearRadiusMeters(accuracyMeters, target.accuracyMeters)
        if (precisionEnabled && planeAnchorId == target.id && near) {
            return AnchorGuide(target.id, name, if (planeVisible)
                "3D на плоскости · точная визуальная привязка"
            else "Покажи ArUco 0 · локальный якорь вне кадра",
                distanceMeters = distance, ready = true, tracked = planeVisible, close = true)
        }
        if (near) return AnchorGuide(target.id, name,
            when {
                precisionEnabled && planeRecognized -> "Рядом · нажми «На опору»"
                precisionEnabled -> "${meters(distance)} · наведи на ArUco #0"
                else -> "${meters(distance)} · рядом: направление GPS неточно"
            }, distanceMeters = distance, ready = true, close = true)
        if (headingDegrees == null || !headingDegrees.isFinite()) return AnchorGuide(target.id,
            name, "${meters(distance)} · компас недоступен", distanceMeters = distance, ready = true)
        val relative = GeoMath.signedAngleDifference(
            GeoMath.bearingDegrees(latitude, longitude, target.latitude, target.longitude),
            headingDegrees.toDouble())
        val hint = when {
            abs(relative) < 14 -> "впереди"
            abs(relative) >= 155 -> "позади"
            relative > 0 -> "поверни вправо"
            else -> "поверни влево"
        }
        return AnchorGuide(target.id, name, "${meters(distance)} · $hint",
            directionDegrees = relative, distanceMeters = distance, ready = true)
    }

    fun meters(value: Double): String = if (value < 1000.0) "${value.roundToInt()} м"
        else "%.1f км".format(java.util.Locale.US, value / 1000.0)
}
