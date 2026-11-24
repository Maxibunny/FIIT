package com.example.arlocationanchors

private fun anchor(id:Long, lat:Double, lon:Double, accuracy:Float=7f) = GeoAnchor(
    id=id, name="Точка $id", latitude=lat, longitude=lon, altitude=null,
    createdAt=123L+id, accuracyMeters=accuracy)
private fun checkThat(ok:Boolean, message:String) { check(ok) { message } }
fun main() {
    val home=anchor(1,0.0,0.0)
    val east=anchor(2,0.0,0.001)
    val north=anchor(3,0.001,0.0)
    val all=listOf(home,east,north)
    val empty=AnchorGuidance.select(emptyList(),0.0,0.0,5f,0f,500.0)
    checkThat(empty.anchorId==null && empty.title=="Нет меток","Empty")
    val withoutGps=AnchorGuidance.select(all,null,null,null,null,500.0)
    checkThat(withoutGps.anchorId == 1L && withoutGps.directionDegrees==null,"No GPS")
    val eastGuide=AnchorGuidance.select(listOf(east),0.0,0.0,5f,0f,500.0)
    checkThat(eastGuide.directionDegrees!! in 89.0..91.0,"East arrow should rotate right")
    val ahead=AnchorGuidance.select(listOf(north),0.0,0.0,5f,0f,500.0)
    checkThat(ahead.directionDegrees!! in -1.0..1.0,"North is forward")
    val behind=AnchorGuidance.select(listOf(north),0.0,0.0,5f,180f,500.0)
    checkThat(kotlin.math.abs(behind.directionDegrees!!)>=179.0,"Behind is 180 degrees")
    val preferred=AnchorGuidance.select(all,0.0,0.0,5f,0f,500.0,preferredId=2L)
    checkThat(preferred.anchorId==2L,"Manual selection wins")
    val auto=AnchorGuidance.select(all,0.0,0.0009,5f,0f,500.0)
    checkThat(auto.anchorId==2L,"Nearest automatically selected")
    val outside=AnchorGuidance.select(listOf(east),0.0,0.0,5f,0f,25.0)
    checkThat(outside.directionDegrees!! in 89.0..91.0 && outside.detail.contains("радиусом"),
        "Outside AR cutoff still has navigation, not a 3D world object")
    val close=AnchorGuidance.select(listOf(home),0.0,0.0,10f,0f,500.0)
    checkThat(close.close && close.directionDegrees==null && close.detail.contains("направление GPS неточно"),
        "Near GPS must not invent bearing")
    val tracked=AnchorGuidance.select(listOf(home),0.0,0.0,10f,0f,500.0,planeAnchorId=1L,planeVisible=true,precisionEnabled=true)
    checkThat(tracked.tracked && tracked.detail.contains("плоскости"),"Plane found")
    val precision=AnchorGuidance.select(listOf(home),0.0,0.0,10f,0f,500.0,
        precisionEnabled=true)
    checkThat(precision.detail.contains("ArUco"),"Precision mode prompts for printed marker")
    val hidden=AnchorGuidance.select(listOf(home.copy(hidden=true)),0.0,0.0,5f,0f,500.0)
    checkThat(hidden.anchorId==null,"Hidden anchor is excluded")
    val noCompass=AnchorGuidance.select(listOf(east),0.0,0.0,5f,null,500.0)
    checkThat(noCompass.directionDegrees==null && noCompass.detail.contains("компас"),"No compass")
    val two=AnchorGuidance.meters(1580.0)
    checkThat(two.contains("км"),"Display km")
    println("PASS: 14 navigation scenarios, standard and precision modes")
}
