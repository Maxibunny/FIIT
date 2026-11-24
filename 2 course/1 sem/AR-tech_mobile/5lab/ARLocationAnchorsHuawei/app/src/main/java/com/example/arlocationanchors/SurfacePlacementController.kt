package com.example.arlocationanchors

/**
 * AR-автомат конечных состояний: никаких координат, GPS или Location API.
 * Получает ТОЛЬКО идентификаторы POI из событий географического модуля.
 */
class SurfacePlacementController {
    private val allowed = LinkedHashSet<Long>()
    var activePoiId: Long? = null
        private set
    val insideAnyZone: Boolean get() = allowed.isNotEmpty()
    val allowedPoiIds: Set<Long> get() = allowed.toSet()

    /** Возвращает true, если надо переключить активную поверхность/объект. */
    fun accept(events: List<ZoneEngine.Event>, prefer: Long? = null): Boolean {
        val previous = activePoiId
        events.forEach { event -> when (event) {
            is ZoneEngine.Event.Enter -> allowed.add(event.poiId)
            is ZoneEngine.Event.Exit -> allowed.remove(event.poiId)
        } }
        activePoiId = when {
            prefer != null && prefer in allowed -> prefer
            previous != null && previous in allowed -> previous
            else -> allowed.firstOrNull()
        }
        return previous != activePoiId
    }

    fun select(id: Long): Boolean {
        if (id !in allowed) return false
        activePoiId = id
        return true
    }

    fun canPlace(id: Long?): Boolean = id != null && id in allowed && id == activePoiId

    /** GPS отключён / вышли из зоны — повторное размещение запрещено. */
    fun reset() {
        allowed.clear()
        activePoiId = null
    }
}
