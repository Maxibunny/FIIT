package com.example.arlocationanchors
import kotlin.math.abs

fun main() {
    fun eq(a: Double, b: Double, epsilon: Double=1e-5) { check(abs(a-b)<epsilon) { "$a != $b" } }
    val cases = listOf(
        PlaneQuad(listOf(PlanePixel(50.0,60.0),PlanePixel(250.0,60.0),PlanePixel(250.0,180.0),PlanePixel(50.0,180.0))),
        PlaneQuad(listOf(PlanePixel(30.0,40.0),PlanePixel(310.0,80.0),PlanePixel(245.0,210.0),PlanePixel(70.0,175.0)))
    )
    var n=0
    for(q in cases) {
        check(q.isValid(400,300));n++
        for (u in listOf(0.0,0.1,0.5,0.9,1.0)) for (v in listOf(0.0,0.15,0.5,0.85,1.0)) {
            val p=q.pixelAt(PlaneUv(u,v))!!; val recovered=q.uvAt(p)!!
            eq(recovered.u,u);eq(recovered.v,v);n++
        }
        check(q.uvAt(PlanePixel(-10000.0, -10000.0))==null);n++
    }
    val p=PlanePixel(180.0,95.0)
    val mapped=PlaneViewMapping.imageToView(p,480,640,1080,2400)
    val back=PlaneViewMapping.viewToImage(mapped,480,640,1080,2400)
    eq(back.x,p.x);eq(back.y,p.y);n++
    val pose=PlanePose(CameraPoint(0.0,0.0,1.5),Vec3(1.0,0.0,0.0),Vec3(0.0,-1.0,0.0),Vec3(0.0,0.0,-1.0))
    val obs=PlaneObservation(cases[0],400,300,PlaneUv(.5,.5),pose,30,25,100)
    check(obs.screenAlignedPose(60.0,1.0,400,300)!!.position.forward==1.5);n++
    val invalid=PlaneQuad(listOf(PlanePixel(0.0,0.0),PlanePixel(300.0,300.0),PlanePixel(0.0,300.0),PlanePixel(300.0,0.0)))
    check(!invalid.isValid(400,300));n++
    println("V8 plane geometry PASS: $n checks")
}
