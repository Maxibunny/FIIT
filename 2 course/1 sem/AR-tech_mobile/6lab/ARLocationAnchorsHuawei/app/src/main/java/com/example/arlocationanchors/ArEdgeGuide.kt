package com.example.arlocationanchors

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * ЛР6: краевой указатель вычисляется в координатах КАМЕРЫ, а не по
 * условному «лево/право» GPS-азимуту. Все экранные доли относятся к тому же
 * CameraX PreviewView, для которого GeoScenePlanner вычисляет ScreenPoint.
 *
 * Для цели за камерой используется полный 3D-вектор. Ровно на 180° направление
 * поворота неоднозначно (оба направления равноправны); явно помечаем это.
 */
data class ArEdgeDirection(
    val xFraction: Double,
    val yFraction: Double,
    val angleDegrees: Double, // 0 вправо, 90 вниз, -90 вверх
    val behind: Boolean,
    val ambiguousTurn: Boolean
)

object ArEdgeGuide {
    fun calculate(
        point: ScreenPoint?,
        camera: CameraPoint?,
        relativeBearingDegrees: Double,
        leftInset: Double = 0.095,
        rightInset: Double = 0.095,
        topInset: Double = 0.205,
        bottomInset: Double = 0.215
    ): ArEdgeDirection? {
        if (point?.within(0.03) == true) return null
        if (camera == null || !camera.right.isFinite() ||
            !camera.up.isFinite() || !camera.forward.isFinite()) return null
        val behind = point?.inFront != true
        val dx: Double
        val dy: Double
        var ambiguous = false
        if (!behind && point != null && point.xFraction.isFinite() && point.yFraction.isFinite()) {
            // Perspective-projected target, INCLUDING diagonals and vertical FOV.
            dx = point.xFraction - 0.5
            dy = point.yFraction - 0.5
        } else {
            // A projection behind the camera is undefined: take the actual
            // camera-space bearing and elevation, not a clamped NaN.
            val yaw = atan2(camera.right, camera.forward)
            val horizontal = hypot(camera.right, camera.forward)
            val elevation = atan2(camera.up, horizontal)
            var x = sin(yaw)
            val y = -sin(elevation)
            if (abs(x) < 1e-5 && abs(y) < 1e-5) {
                // Facing exactly away: both clockwise and counter-clockwise
                // rotations are equally short. Show an explicit 180° cue.
                ambiguous = true
                x = if (relativeBearingDegrees < 0.0) -1.0 else 1.0
            }
            dx = x
            dy = y
        }
        if (!dx.isFinite() || !dy.isFinite() || hypot(dx, dy) < 1e-8) return null
        // Ray / inset-rectangle intersection: always points to the actual side
        // of the viewport, even for diagonal and vertical displacement.
        val sx = if (dx > 0.0) (0.5 - rightInset) / dx else if (dx < 0.0)
            (0.5 - leftInset) / -dx else Double.POSITIVE_INFINITY
        val sy = if (dy > 0.0) (0.5 - bottomInset) / dy else if (dy < 0.0)
            (0.5 - topInset) / -dy else Double.POSITIVE_INFINITY
        val t = min(sx, sy)
        if (!t.isFinite() || t <= 0.0) return null
        return ArEdgeDirection(
            (0.5 + t * dx).coerceIn(leftInset, 1.0 - rightInset),
            (0.5 + t * dy).coerceIn(topInset, 1.0 - bottomInset),
            Math.toDegrees(atan2(dy, dx)), behind, ambiguous
        )
    }
}
