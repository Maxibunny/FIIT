package com.example.arlocationanchors

import kotlin.math.abs

/** Pure JVM regression cases; run with kotlinc -include-runtime (no Android). */
fun main() {
    fun approx(actual: Double, expected: Double) {
        check(abs(actual - expected) < 0.0001) { "expected $expected, got $actual" }
    }
    fun cue(x: Double, y: Double, fwd: Boolean = true, cam: CameraPoint = CameraPoint(1.0, 0.0, 2.0)) =
        ArEdgeGuide.calculate(ScreenPoint(x, y, fwd), cam, 0.0)!!
    check(cue(1.4, 0.5).xFraction > 0.9) // Right
    check(cue(-0.4, 0.5, cam = CameraPoint(-1.0,0.0,2.0)).xFraction < 0.1) // Left
    check(cue(0.5, -0.5).yFraction < 0.3) // Up
    check(cue(0.5, 1.6).yFraction > 0.7) // Down
    val topRight = cue(0.9, -0.7)
    check(topRight.xFraction > 0.5 && topRight.yFraction < 0.5)
    check(topRight.angleDegrees < 0.0 && topRight.angleDegrees > -90.0)
    val bottomLeft = cue(-1.6, 2.8, cam = CameraPoint(-2.0,-1.0,2.0))
    check(bottomLeft.xFraction < 0.5 && bottomLeft.yFraction > 0.5)
    check(ArEdgeGuide.calculate(ScreenPoint(.5, .5, true), CameraPoint(0.0,0.0,2.0), 0.0) == null) // Hide on sight
    check(ArEdgeGuide.calculate(null, null, 90.0) == null) // No fake cue for lost ORB
    val leftBehind = ArEdgeGuide.calculate(ScreenPoint(Double.NaN,Double.NaN,false),
        CameraPoint(-1.0,0.0,-3.0), -160.0)!!
    check(leftBehind.behind && leftBehind.xFraction < 0.5)
    val rightBehind = ArEdgeGuide.calculate(ScreenPoint(Double.NaN,Double.NaN,false),
        CameraPoint(1.0,0.0,-3.0), 160.0)!!
    check(rightBehind.behind && rightBehind.xFraction > 0.5)
    val exactlyBehind = ArEdgeGuide.calculate(ScreenPoint(Double.NaN,Double.NaN,false),
        CameraPoint(0.0,0.0,-3.0), 180.0)!!
    check(exactlyBehind.ambiguousTurn && exactlyBehind.behind)
    check(ArEdgeGuide.calculate(null, CameraPoint(Double.NaN,0.0,1.0), 0.0) == null)
    val rotated = ArEdgeGuide.calculate(ScreenPoint(.5,.5,true), CameraPoint(0.0,0.0,2.0),0.0)
    check(rotated == null)
    val basis = CameraBasis.facingNorth()
    val east = basis.toCamera(CameraProjection.enuMeters(47.2,39.7,47.2,39.701))
    check(east.right > 0 && abs(east.up) < 0.01)
    val projection = CameraProjection.project(east, 60.0, 9.0/16.0)
    check(!projection.within()) // east of north-facing camera, outside FOV
    println("PASS: LAB6 camera-space arrows (left/right/up/down/diagonal/behind/180°/lost/visible), ENU projection")
}
