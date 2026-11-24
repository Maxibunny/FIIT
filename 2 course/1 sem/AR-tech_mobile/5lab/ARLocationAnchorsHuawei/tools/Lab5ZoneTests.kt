package com.example.arlocationanchors

import kotlin.math.abs

/** `kotlinc ... -include-runtime -d /tmp/zone-tests.jar && java -jar /tmp/zone-tests.jar` */
fun main() {
    fun poi(id: Long, lat: Double, lon: Double, radius: Double = 80.0,
            hidden: Boolean = false): GeoAnchor = GeoAnchor(id = id, name = "POI $id",
        latitude = lat, longitude = lon, altitude = null, createdAt = 1,
        zoneRadiusMeters = radius, hidden = hidden)

    val engine = ZoneEngine()
    val ar = SurfacePlacementController()
    val base = poi(1, 47.200, 39.700)
    val near = poi(2, 47.2002, 39.700)
    val far = poi(3, 47.210, 39.700)
    val hidden = poi(4, 47.200, 39.700, hidden = true)
    check(abs(GeoMath.distanceMeters(base.latitude, base.longitude, base.latitude, base.longitude)) < 0.00001)
    check(GeoMath.distanceMeters(base.latitude, base.longitude, near.latitude, near.longitude) in 20.0..25.0)
    // Математический край: противоположная точка и линия перемены дат.
    check(GeoMath.distanceMeters(0.0, 0.0, 0.0, 180.0).isFinite())
    check(GeoMath.distanceMeters(0.0, 179.9, 0.0, -179.9) in 20_000.0..25_000.0)
    val first = engine.evaluate(47.200, 39.700, listOf(base, near, far, hidden), 1500.0, 2)
    check(first.events.toSet() == setOf(ZoneEngine.Event.Enter(1), ZoneEngine.Event.Enter(2)))
    check(first.insideIds == setOf(1L, 2L))
    check(first.nearestVisible.map { it.poi.id } == listOf(1L, 2L))
    check(ar.accept(first.events, prefer = 2))
    check(ar.canPlace(2) && !ar.canPlace(1) && !ar.canPlace(3))
    check(!ar.accept(engine.evaluate(47.200, 39.700, listOf(base, near, far, hidden), 1500.0, 2).events, 2))
    val leave = engine.evaluate(47.215, 39.700, listOf(base, near, far, hidden), 2000.0, 10)
    check(leave.events.contains(ZoneEngine.Event.Exit(1)))
    check(leave.events.contains(ZoneEngine.Event.Exit(2)))
    ar.accept(leave.events)
    check(!ar.canPlace(2))
    val invalid = engine.unavailable()
    ar.accept(invalid.events)
    check(ar.allowedPoiIds.isEmpty())
    val newVisit = engine.evaluate(47.200, 39.700, listOf(base), 700.0, 10)
    check(newVisit.events == listOf(ZoneEngine.Event.Enter(1)))
    check(ar.accept(newVisit.events))
    check(ar.canPlace(1))
    ar.reset()
    check(!ar.canPlace(1))
    check(engine.evaluate(47.200, 39.700, emptyList(), 700.0, 10).events == listOf(ZoneEngine.Event.Exit(1)))
    println("PASS: Haversine, sorted N, hidden, enter/exit, no duplicate events, AR gating, GPS loss")
}
