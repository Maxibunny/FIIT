import com.example.arlocationanchors.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private fun test(ok: Boolean, message: String) { check(ok) { message }; println("PASS: $message") }
fun main() {
    val basis = CameraBasis.facingNorth()
    val sensorR = floatArrayOf(1f,0f,0f, 0f,0f,-1f, 0f,1f,0f)
    val deviceBasis = CameraBasis.fromAndroidRotation(sensorR,0.0)
    test(abs(deviceBasis.headingDegrees) < 0.0001, "SensorManager portrait rear camera points north")
    test(abs(deviceBasis.elevationDegrees) < 0.0001, "SensorManager portrait camera is level")
    test(abs(CameraBasis.fromAndroidRotation(sensorR, 10.0).headingDegrees - 10.0) < 0.001,
        "geomagnetic declination rotates to true north")
    val forward = basis.toCamera(Vec3(0.0, 50.0, 0.0))
    val center = CameraProjection.project(forward, 45.0,0.5)
    test(center.within() && abs(center.xFraction-0.5)<1e-9 && abs(center.yFraction-0.5)<1e-9,
        "north anchor projects to screen center")
    val east = CameraProjection.project(basis.toCamera(Vec3(8.0,50.0,0.0)), 45.0,0.5)
    test(east.xFraction > 0.5, "east anchor shifts to screen right")
    val up = CameraProjection.project(basis.toCamera(Vec3(0.0,50.0,3.0)), 45.0,0.5)
    test(up.yFraction < 0.5, "elevated anchor projects upward")
    val r = Math.toRadians(25.0)
    val tilted = CameraBasis(Vec3(1.0,0.0,0.0), Vec3(0.0,-sin(r),cos(r)),Vec3(0.0,cos(r),sin(r)))
    val tiltedPos = CameraProjection.project(tilted.toCamera(Vec3(0.0,50.0,0.0)),45.0,0.5)
    test(tiltedPos.yFraction > 0.5, "look upward -> horizon goes lower")
    val anchor = GeoAnchor(1,"тест",55.0,37.0, null,0L)
    val nearby=GeoScenePlanner.planCamera(55.0,37.0,15f,basis,listOf(anchor),150.0,45.0,0.5,-1)
    test(nearby.visible.isEmpty(), "zero distance requires a captured plane; no camera-fixed preview")
    val nearNoCompass=GeoScenePlanner.planCamera(55.0,37.0,15f,null,listOf(anchor),150.0,45.0,0.5,-1)
    test(nearNoCompass.visible.isEmpty(),"near mark is hidden without a tracked surface")
    val planePose=PlanePose(CameraPoint(0.2,-0.3,2.0),Vec3(1.0,0.0,0.0),
        Vec3(0.0,-1.0,0.0),Vec3(0.0,0.0,-1.0))
    val plane=GeoScenePlanner.planCamera(55.0,37.0,15f,null,listOf(anchor),150.0,45.0,0.5,-1,
        planePlacement = planePose,planeAnchorId=anchor.id)
    test(plane.visible.single().onPlane && plane.visible.single().planePose != null,
        "tracked plane supplies 3D position and normal")
    val distantAnchor = anchor.copy(latitude=55.0003)
    val geo=GeoScenePlanner.planCamera(55.0,37.0,5f,basis,listOf(distantAnchor),150.0,45.0,0.5,-1)
    test(geo.visible.size==1 && !geo.visible.single().onPlane, "north geolocation 33m visible with real pose")
    val culled=GeoScenePlanner.planCamera(55.0,37.0,5f,basis,listOf(distantAnchor),25.0,45.0,0.5,-1)
    test(culled.visible.isEmpty(),"distance culling works")
    val hidden=GeoScenePlanner.planCamera(55.0,37.0,5f,basis,listOf(anchor.copy(hidden=true)),150.0,45.0,0.5,-1)
    test(hidden.visible.isEmpty(),"hidden anchors do not render")
    val behind=GeoScenePlanner.planCamera(55.0,37.0,5f,basis,listOf(anchor.copy(latitude=54.9997)),150.0,45.0,0.5,-1)
    test(behind.visible.isEmpty(),"model behind camera is not drawn")
}
