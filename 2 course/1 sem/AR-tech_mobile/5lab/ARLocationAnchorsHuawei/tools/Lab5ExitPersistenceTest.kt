package com.example.arlocationanchors

/** JVM regression: выход из зоны блокирует новые тапы, но не уничтожает видимую опору. */
fun main() {
    val poi = GeoAnchor(id=1L, name="Stored bunny", latitude=47.2, longitude=39.7,
        altitude=null, createdAt=1L, placed=true, placementKind="texture")
    val zones=ZoneEngine()
    val ar=SurfacePlacementController()
    val entered=zones.evaluate(47.2,39.7,listOf(poi),600.0,10)
    ar.accept(entered.events)
    check(ar.canPlace(1L))
    val out=zones.evaluate(47.203,39.7,listOf(poi),600.0,10)
    ar.accept(out.events)
    check(!ar.insideAnyZone && !ar.canPlace(1L))
    val pose=PlanePose(CameraPoint(0.0,0.0,1.2), Vec3(1.0,0.0,0.0),
        Vec3(0.0,-1.0,0.0), Vec3(0.0,0.0,-1.0))
    fun scene(currentPose: PlanePose?) = GeoScenePlanner.planCamera(
        latitude=null, longitude=null, accuracyMeters=null, basis=null,
        anchors=listOf(poi), cutoffMeters=600.0, horizontalFovDegrees=58.0,
        viewportAspect=0.55, focusedId=-1L,
        planePlacement=currentPose, planeAnchorId=poi.id)
    check(scene(pose).visible.single().onPlane)
    check(scene(null).visible.isEmpty()) // НЕ приклеивать к экрану при потере опоры
    check(poi.placed && poi.placementKind=="texture") // никакой мутации данных от событий выхода
    val back=zones.evaluate(47.2,39.7,listOf(poi),600.0,10)
    ar.accept(back.events)
    check(ar.canPlace(1L))
    println("PASS: exit blocks placement, tracked 3D survives GPS loss, lost surface hides object, reentry enabled")
}
