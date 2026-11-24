package com.example.arlocationanchors
import kotlin.math.abs
fun main() {
    // A point at UV=(0.8,0.9) on a sloped 14 cm tag must have different
    // depth from the tag center. V8 incorrectly inherited its center depth.
    val n = kotlin.math.sqrt(3.0)/2.0
    val plane = PlanePose(CameraPoint(0.0,0.0,1.0),
        Vec3(1.0,0.0,0.0), Vec3(0.0,-n,0.5), Vec3(0.0,-0.5,-n))
    val q = PlaneQuad(listOf(PlanePixel(100.0,50.0),PlanePixel(300.0,70.0),
        PlanePixel(305.0,270.0),PlanePixel(90.0,260.0)))
    val point = PlaneUv(0.8,0.9)
    val obs = PlaneObservation(q,400,320,point,plane,4,4,0L,
        physicalWidthMeters=0.14,physicalHeightMeters=0.14,precisionMarker=true)
    val transformed = obs.screenAlignedPose(65.0,1.0,400,320)!!
    val predictedDepth = 1.0 + (point.v - 0.5) * 0.14 * 0.5
    check(abs(transformed.position.forward-predictedDepth)<1e-8)
    val actual = q.pixelAt(point)!!
    val selectedAgain = q.uvAt(actual)!!
    check(abs(selectedAgain.u-point.u)<1e-5 && abs(selectedAgain.v-point.v)<1e-5)
    check(obs.precisionMarker)
    println("v9 selected physical placement PASS: local UV, depth, homography")
}
