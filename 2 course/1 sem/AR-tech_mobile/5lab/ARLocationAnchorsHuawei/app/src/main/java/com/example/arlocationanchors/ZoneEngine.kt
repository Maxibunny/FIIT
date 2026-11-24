package com.example.arlocationanchors

/**
 * Чистая, не зависящая от Android/ARCore/OpenCV модель геозон.
 * Вход, выход, радиус зоны и выбор N ближайших вычисляются только по GPS-координатам.
 */
class ZoneEngine {
    data class Nearby(val poi: GeoAnchor, val meters: Double)
    sealed class Event {
        data class Enter(val poiId: Long) : Event()
        data class Exit(val poiId: Long) : Event()
    }
    data class Result(
        val events: List<Event>,
        val insideIds: Set<Long>,
        val nearestVisible: List<Nearby>
    )

    private var insideIds: Set<Long> = emptySet()

    /** Не сохраняем старые события, если геоданные недоступны. */
    fun unavailable(): Result {
        val events = insideIds.sorted().map { Event.Exit(it) }
        insideIds = emptySet()
        return Result(events, emptySet(), emptyList())
    }

    /** Дистанция Haversine; геозона POI и радиус видимости — РАЗНЫЕ величины. */
    fun evaluate(
        latitude: Double, longitude: Double, anchors: List<GeoAnchor>,
        visibilityMeters: Double, maxNearest: Int
    ): Result {
        require(latitude.isFinite() && latitude in -90.0..90.0)
        require(longitude.isFinite() && longitude in -180.0..180.0)
        require(visibilityMeters.isFinite() && visibilityMeters >= 0.0)
        require(maxNearest >= 0)
        val distances = anchors.asSequence()
            .filter { !it.hidden && it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }
            .map { Nearby(it, GeoMath.distanceMeters(latitude, longitude, it.latitude, it.longitude)) }
            .sortedWith(compareBy<Nearby> { it.meters }.thenBy { it.poi.id }).toList()
        val next = distances.filter { it.meters <= it.poi.zoneRadiusMeters }
            .mapTo(LinkedHashSet()) { it.poi.id }
        val exit = (insideIds - next).sorted().map { Event.Exit(it) }
        val enter = (next - insideIds).sorted().map { Event.Enter(it) }
        insideIds = next
        return Result(exit + enter, next, distances.filter { it.meters <= visibilityMeters }.take(maxNearest))
    }
}
