package com.example.arlocationanchors

import kotlin.math.abs
import kotlin.math.max

/** Pure geometry: pixels in the rotated ImageAnalysis frame (not screen pixels). */
data class PlanePixel(val x: Double, val y: Double)
data class PlaneUv(val u: Double, val v: Double)

/** A live textured planar patch, in clockwise order: TL, TR, BR, BL. */
data class PlaneQuad(val corners: List<PlanePixel>) {
    init { require(corners.size == 4) }

    /** Exact homography from the unit square to the detected quadrilateral. */
    fun pixelAt(uv: PlaneUv): PlanePixel? {
        val h = coefficients() ?: return null
        val denominator = h[6] * uv.u + h[7] * uv.v + 1.0
        if (!denominator.isFinite() || abs(denominator) < 1e-7) return null
        return PlanePixel((h[0] * uv.u + h[1] * uv.v + h[2]) / denominator,
            (h[3] * uv.u + h[4] * uv.v + h[5]) / denominator)
    }

    /** Inverse projective map: a tap selects a FIXED point in patch coordinates. */
    fun uvAt(pixel: PlanePixel): PlaneUv? {
        val h = coefficients() ?: return null
        val a = h[0] - pixel.x * h[6]
        val b = h[1] - pixel.x * h[7]
        val c = pixel.x - h[2]
        val d = h[3] - pixel.y * h[6]
        val e = h[4] - pixel.y * h[7]
        val f = pixel.y - h[5]
        val det = a * e - b * d
        if (abs(det) < 1e-8 || !det.isFinite()) return null
        val u = (c * e - b * f) / det
        val v = (a * f - c * d) / det
        return if (u.isFinite() && v.isFinite() && u in -1e-6..1.000001 && v in -1e-6..1.000001)
            PlaneUv(u.coerceIn(0.0, 1.0), v.coerceIn(0.0, 1.0)) else null
    }

    fun isValid(frameWidth: Int, frameHeight: Int): Boolean {
        if (frameWidth <= 0 || frameHeight <= 0) return false
        if (corners.any { !it.x.isFinite() || !it.y.isFinite() || it.x < -frameWidth * 0.2 ||
                it.x > frameWidth * 1.2 || it.y < -frameHeight * 0.2 || it.y > frameHeight * 1.2 }) return false
        val area = kotlin.math.abs(corners.indices.sumOf { i ->
            val a = corners[i]; val b = corners[(i + 1) % 4]
            a.x * b.y - b.x * a.y
        }) / 2
        if (area !in (frameWidth * frameHeight * 0.007)..(frameWidth * frameHeight * 0.78)) return false
        val cross = corners.indices.map { i ->
            val a = corners[i]; val b = corners[(i + 1) % 4]; val c = corners[(i + 2) % 4]
            (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
        }
        return cross.all { it > 0 } || cross.all { it < 0 }
    }

    private fun coefficients(): DoubleArray? {
        val (p0, p1, p2, p3) = corners
        val dx1 = p1.x - p2.x; val dy1 = p1.y - p2.y
        val dx2 = p3.x - p2.x; val dy2 = p3.y - p2.y
        val dx3 = p0.x - p1.x + p2.x - p3.x
        val dy3 = p0.y - p1.y + p2.y - p3.y
        val denominator = dx1 * dy2 - dx2 * dy1
        val g: Double; val h: Double
        if (abs(dx3) < 1e-8 && abs(dy3) < 1e-8) {
            g = 0.0; h = 0.0
        } else {
            if (abs(denominator) < 1e-8) return null
            g = (dx3 * dy2 - dx2 * dy3) / denominator
            h = (dx1 * dy3 - dx3 * dy1) / denominator
        }
        return doubleArrayOf(p1.x - p0.x + g * p1.x, p3.x - p0.x + h * p3.x, p0.x,
            p1.y - p0.y + g * p1.y, p3.y - p0.y + h * p3.y, p0.y, g, h)
    }
}

/** Relative to camera: x right, y up, z forward. Model stands along the surface normal. */
data class PlanePose(
    val position: CameraPoint,
    val surfaceRight: Vec3,
    val surfaceDown: Vec3,
    val normalTowardsCamera: Vec3
)

data class PlaneObservation(
    val quad: PlaneQuad,
    val frameWidth: Int,
    val frameHeight: Int,
    val placedAt: PlaneUv,
    val pose: PlanePose,
    val matched: Int,
    val inliers: Int,
    val observedElapsedMs: Long,
    /** Marker-based pose has a measured side length; texture-only mode is approximate. */
    val physicalWidthMeters: Double = 0.80,
    val physicalHeightMeters: Double = 0.56,
    val precisionMarker: Boolean = false
)

/** Center-crop mapping matches PreviewView.ScaleType.FILL_CENTER. */
object PlaneViewMapping {
    fun imageToView(p: PlanePixel, frameW: Int, frameH: Int, viewW: Int, viewH: Int): PlanePixel {
        val scale = max(viewW.toDouble() / frameW.coerceAtLeast(1), viewH.toDouble() / frameH.coerceAtLeast(1))
        return PlanePixel(p.x * scale + (viewW - frameW * scale) / 2,
            p.y * scale + (viewH - frameH * scale) / 2)
    }
    fun viewToImage(p: PlanePixel, frameW: Int, frameH: Int, viewW: Int, viewH: Int): PlanePixel {
        val scale = max(viewW.toDouble() / frameW.coerceAtLeast(1), viewH.toDouble() / frameH.coerceAtLeast(1))
        return PlanePixel((p.x - (viewW - frameW * scale) / 2) / scale,
            (p.y - (viewH - frameH * scale) / 2) / scale)
    }
}

/** Adapt translation to the actual observed plane pixel while keeping solvePnP rotation/depth. */
fun PlaneObservation.screenAlignedPose(hfov: Double, viewportAspect: Double, viewW: Int, viewH: Int): PlanePose? {
    // The tap is a LOCAL point on the tracked plane, not a fixed display pixel.
    // Its true depth is different from the center when the plane is tilted.
    val u = placedAt.u - 0.5
    val v = placedAt.v - 0.5
    val center = Vec3(pose.position.right, pose.position.up, pose.position.forward)
    val local = center + pose.surfaceRight * (u * physicalWidthMeters) +
        pose.surfaceDown * (v * physicalHeightMeters)
    if (!local.x.isFinite() || !local.y.isFinite() || !local.z.isFinite() || local.z <= 0.10) return null
    val pixel = quad.pixelAt(placedAt) ?: return null
    val onScreen = PlaneViewMapping.imageToView(pixel, frameWidth, frameHeight, viewW, viewH)
    // Video can be center-cropped by CameraX. Reconcile the projected anchor with
    // the observed feature pixel each frame, not with the screen center.
    val halfTan = kotlin.math.tan(Math.toRadians(hfov.coerceIn(18.0, 100.0) / 2.0))
    val depth = local.z
    val x = (onScreen.x / viewW.coerceAtLeast(1) - 0.5) * 2.0 * depth * halfTan
    val y = (0.5 - onScreen.y / viewH.coerceAtLeast(1)) * 2.0 * depth * halfTan /
        viewportAspect.coerceIn(0.2, 3.0)
    return pose.copy(position = CameraPoint(x, y, depth))
}

/** Smooths jitter without retaining a pose once OpenCV loses the plane. */
object PlaneTrackSmoother {
    fun push(previous: PlaneObservation?, current: PlaneObservation): PlaneObservation {
        if (previous == null || previous.frameWidth != current.frameWidth ||
            previous.frameHeight != current.frameHeight) return current
        val shift = current.quad.corners.zip(previous.quad.corners).map { (a,b) ->
            kotlin.math.hypot(a.x-b.x, a.y-b.y)
        }.average()
        // Follow fast camera turns quickly; filter small low-amplitude ORB jitter.
        val alpha = (0.55 + shift / current.frameWidth.coerceAtLeast(1) * 4.0).coerceIn(0.55,1.0)
        fun mix(a:Double,b:Double) = a*(1-alpha)+b*alpha
        fun vec(a:Vec3,b:Vec3) = (a*(1-alpha)+b*alpha).normalized()
        val corners = previous.quad.corners.zip(current.quad.corners).map { (a,b) ->
            PlanePixel(mix(a.x,b.x),mix(a.y,b.y))
        }
        val x = vec(previous.pose.surfaceRight,current.pose.surfaceRight)
        val downUncorrected = vec(previous.pose.surfaceDown,current.pose.surfaceDown)
        val down = (downUncorrected + x * -downUncorrected.dot(x)).normalized()
        val n = x.cross(down).normalized()
        val pose = current.pose.copy(position=CameraPoint(
            mix(previous.pose.position.right,current.pose.position.right),
            mix(previous.pose.position.up,current.pose.position.up),
            mix(previous.pose.position.forward,current.pose.position.forward)
        ),surfaceRight=x,surfaceDown=down,normalTowardsCamera=n)
        return current.copy(quad=PlaneQuad(corners),pose=pose)
    }
}
