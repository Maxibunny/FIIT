package com.example.arlocationanchors

/** JVM regression: creating a GPS POI must show a real 3D scene target without touching a plane. */
fun main() {
    fun poi(id: Long, bearing: Double? = 0.0, elev: Double? = 0.0) = GeoAnchor(
        id = id, name = "Кролик $id", latitude = 47.2, longitude = 39.7,
        altitude = null, createdAt = id, placed = true, placementKind = "geo",
        previewBearingDegrees = bearing, previewElevationDegrees = elev
    )
    val north = CameraBasis.facingNorth()
    fun scene(pois: List<GeoAnchor>, basis: CameraBasis? = north) = GeoScenePlanner.planCamera(
        latitude = 47.2, longitude = 39.7, accuracyMeters = 15f,
        basis = basis, anchors = pois, cutoffMeters = 600.0,
        horizontalFovDegrees = 65.0, viewportAspect = 0.65, focusedId = -1L
    )
    val first = poi(1)
    val created = scene(listOf(first))
    check(created.visible.size == 1) { "New GPS marker at the same coordinates must be visible" }
    check(created.visible.single().cameraPosition!!.forward > 1.0)
    check(created.visible.single().screenPoint!!.within())
    check(!created.visible.single().onPlane) // No false claim of a real-world plane anchor
    check(created.visible.single().anchor.contentKey == "geo_bunny.obj")
    check(scene(listOf(first), basis=null).visible.size == 1) // sensor fallback
    // Turning 180° hides the saved direction instead of locking the bunny to the display.
    val south = CameraBasis(Vec3(-1.0,0.0,0.0), Vec3(0.0,0.0,1.0), Vec3(0.0,-1.0,0.0))
    check(scene(listOf(first),south).visible.isEmpty())
    val nearFirst = poi(2, -12.0)
    val nearSecond = poi(3, 12.0)
    val together = scene(listOf(first,nearFirst,nearSecond))
    check(together.visible.size == 3)
    check(together.visible.map { it.anchor.id }.toSet() == setOf(1L,2L,3L))
    check(together.visible.map { it.screenPoint!!.xFraction }.distinct().size == 3)
    check(GeoInstantPlacement.bearingOffset(0) == 0.0)
    check(GeoInstantPlacement.bearingOffset(1) == -12.0)
    check(GeoInstantPlacement.bearingOffset(2) == 12.0)
    check(scene(listOf(first.copy(hidden = true))).visible.isEmpty())
    check(scene(listOf(first.copy(placed = false))).visible.isEmpty()) // not yet placed
    check(scene(listOf(first.copy(placementKind = "texture"))).visible.isEmpty())
    check(scene(listOf(first.copy(placementKind = "arcore"))).visible.isEmpty())
    println("PASS: immediate bunny, independent three POIs, rotating camera, fallback, no fake plane")
}
