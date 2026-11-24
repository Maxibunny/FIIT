package com.example.arrabbitgarden.core

import kotlin.math.abs
import kotlin.math.max

/** Чистая геометрия: координаты пикселей повёрнутого кадра ImageAnalysis. */
data class PlanePixel(val x: Double, val y: Double)
data class PlaneUv(val u: Double, val v: Double)

/** Четыре угла видимого участка плоскости: сверху-слева, справа, снизу-справа, слева. */
data class PlaneQuad(val corners: List<PlanePixel>) {
    init { require(corners.size == 4) }

    /** Проективное преобразование UV-квадрата в найденный контур кадра. */
    fun pixelAt(uv: PlaneUv): PlanePixel? {
        val h = coefficients() ?: return null
        val denominator = h[6] * uv.u + h[7] * uv.v + 1.0
        if (!denominator.isFinite() || abs(denominator) < 1e-7) return null
        return PlanePixel((h[0] * uv.u + h[1] * uv.v + h[2]) / denominator,
            (h[3] * uv.u + h[4] * uv.v + h[5]) / denominator)
    }

    /** Обратная гомография: касание задаёт фиксированную координату поверхности. */
    fun uvAt(pixel: PlanePixel): PlaneUv? = uvAtInRange(pixel, 0.0, 1.0)

    /** Касание расширенной (1.6×) сетки; исходная гомография не меняется. */
    fun uvAtExtended(pixel: PlanePixel): PlaneUv? =
        uvAtInRange(pixel, GardenGrid.MIN_UV, GardenGrid.MAX_UV)

    private fun uvAtInRange(pixel: PlanePixel, min: Double, max: Double): PlaneUv? {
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
        return if (u.isFinite() && v.isFinite() && u in (min-1e-6)..(max+1e-6) && v in (min-1e-6)..(max+1e-6))
            PlaneUv(u.coerceIn(min, max), v.coerceIn(min, max)) else null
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

/** Оси камеры: вправо, вверх, вперёд. Модель ориентируется по нормали плоскости. */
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
    /** С маркером размер измерен; в режиме фактуры масштаб только приблизительный. */
    val physicalWidthMeters: Double = 0.80,
    val physicalHeightMeters: Double = 0.56,
    val precisionMarker: Boolean = false
)

/** Соответствие пикселей кадра и PreviewView с центральным обрезанием. */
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

/** Корректируем экранную позицию наблюдаемым пикселем, сохраняя оценку поворота/глубины solvePnP. */
fun PlaneObservation.screenAlignedPose(hfov: Double, viewportAspect: Double, viewW: Int, viewH: Int): PlanePose? {
    // Поставленная модель хранит локальную UV-координату плоскости, а не пиксель.
    // При наклоне опоры её глубина отличается от глубины центра.
    val u = placedAt.u - 0.5
    val v = placedAt.v - 0.5
    val center = Vec3(pose.position.right, pose.position.up, pose.position.forward)
    val local = center + pose.surfaceRight * (u * physicalWidthMeters) +
        pose.surfaceDown * (v * physicalHeightMeters)
    if (!local.x.isFinite() || !local.y.isFinite() || !local.z.isFinite() || local.z <= 0.10) return null
    val pixel = quad.pixelAt(placedAt) ?: return null
    val onScreen = PlaneViewMapping.imageToView(pixel, frameWidth, frameHeight, viewW, viewH)
    // CameraX обрезает края видеопотока: совмещаем опору с наблюдаемым
    // пикселем каждого кадра, а не с неподвижным центром экрана.
    val halfTan = kotlin.math.tan(Math.toRadians(hfov.coerceIn(18.0, 100.0) / 2.0))
    val depth = local.z
    val x = (onScreen.x / viewW.coerceAtLeast(1) - 0.5) * 2.0 * depth * halfTan
    val y = (0.5 - onScreen.y / viewH.coerceAtLeast(1)) * 2.0 * depth * halfTan /
        viewportAspect.coerceIn(0.2, 3.0)
    return pose.copy(position = CameraPoint(x, y, depth))
}

/** Фильтрация дрожания; при потере поверхности старая поза не сохраняется. */
object PlaneTrackSmoother {
    fun push(previous: PlaneObservation?, current: PlaneObservation): PlaneObservation {
        if (previous == null || previous.frameWidth != current.frameWidth ||
            previous.frameHeight != current.frameHeight) return current
        val shift = current.quad.corners.zip(previous.quad.corners).map { (a,b) ->
            kotlin.math.hypot(a.x-b.x, a.y-b.y)
        }.average()
        // Быстрый поворот камеры пропускаем, мелкое дрожание ORB сглаживаем.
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
