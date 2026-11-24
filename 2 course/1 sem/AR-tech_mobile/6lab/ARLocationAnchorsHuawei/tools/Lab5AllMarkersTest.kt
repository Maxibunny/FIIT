package com.example.arlocationanchors

/** Pure JVM regression: several independent surface rabbits, camera FOV, no false GPS fallback. */
fun main() {
    fun poi(id: Long, type: String = "texture") = GeoAnchor(
        id=id, name="Кролик $id", latitude=47.2, longitude=39.7,
        altitude=null, createdAt=1L, placed=true, placementKind=type,
        placementU=0.4, placementV=0.6)
    val a = poi(1); val b = poi(2); val c = poi(3)
    val plane = PlanePose(CameraPoint(0.0, 0.0, 1.5),
        Vec3(1.0,0.0,0.0), Vec3(0.0,-1.0,0.0), Vec3(0.0,0.0,-1.0))
    val left = plane.copy(position=CameraPoint(-0.35,0.0,1.6))
    val right = plane.copy(position=CameraPoint(0.35,0.0,1.6))
    fun scene(poses: Map<Long, PlanePose>, items: List<GeoAnchor> = listOf(a,b,c),
              lat: Double? = 47.2, lon: Double? = 39.7) = GeoScenePlanner.planCamera(
        latitude=lat,longitude=lon,accuracyMeters=15f,basis=CameraBasis.facingNorth(),
        anchors=items,cutoffMeters=600.0,horizontalFovDegrees=60.0,
        viewportAspect=0.6,focusedId=-1L,planePlacements=poses)
    val both = scene(mapOf(1L to left,2L to right))
    check(both.visible.size == 2) { "3D POIs must not be clustered into one mesh" }
    check(both.visible.map { it.anchor.id }.toSet() == setOf(1L,2L))
    check(both.visible.all { it.onPlane && it.planePose != null })
    check(scene(mapOf(1L to left)).visible.map { it.anchor.id } == listOf(1L))
    check(scene(emptyMap()).visible.isEmpty()) // no fake surface after ORB lost
    check(scene(mapOf(1L to left,2L to right),lat=null,lon=null).visible.size == 2)
    check(scene(mapOf(1L to plane.copy(position=CameraPoint(4.0,0.0,1.0)))).visible.isEmpty())
    // Native ARCore session placement is NOT a persisted world anchor.
    check(scene(emptyMap(), listOf(poi(4,"arcore"))).visible.isEmpty())
    val zones = ZoneEngine(); val permission = SurfacePlacementController()
    permission.accept(zones.evaluate(47.2,39.7,listOf(a,b,c),600.0,10).events)
    check(permission.insideAnyZone)
    permission.accept(zones.evaluate(47.205,39.7,listOf(a,b,c),600.0,10).events)
    check(!permission.insideAnyZone)
    check(scene(mapOf(1L to left,2L to right)).visible.size == 2) // exiting changes no persisted model
    println("PASS: 2 independent rabbits, lost reference, no GPS imitation, outside FOV, GPS loss, exit")
}
