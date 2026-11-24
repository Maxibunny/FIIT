package com.example.arlocationanchors

/**
 * Географический модуль: SQLite POI + Haversine + события входа/выхода.
 * Никаких импортов AR, OpenCV, CameraX. Уровень представления подписывается на Result.
 */
class LocationZoneManager(private val database: AnchorDatabase) {
    private val engine = ZoneEngine()
    private var pois: List<GeoAnchor> = emptyList()
    var lastResult: ZoneEngine.Result = engine.unavailable()
        private set

    fun reload(): List<GeoAnchor> {
        pois = database.getAll()
        return pois
    }

    fun all(): List<GeoAnchor> = pois

    fun addHere(anchor: GeoAnchor): GeoAnchor {
        require(anchor.latitude.isFinite() && anchor.latitude in -90.0..90.0)
        require(anchor.longitude.isFinite() && anchor.longitude in -180.0..180.0)
        val saved = anchor.copy(id = database.insert(anchor))
        reload()
        return saved
    }

    fun updateLocation(lat: Double, lon: Double, visibleMeters: Double, n: Int = 10): ZoneEngine.Result {
        lastResult = engine.evaluate(lat, lon, pois, visibleMeters, n)
        return lastResult
    }

    fun locationUnavailable(): ZoneEngine.Result {
        lastResult = engine.unavailable()
        return lastResult
    }
}
