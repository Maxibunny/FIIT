package com.example.arlocationanchors

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * ЛР6: экранный HUD поверх CameraX. Реальные 3D-кролики рисует GeoGlRenderer.
 *  - вне кадра: указатели из camera-space 3D-векторов / перспективной проекции;
 *  - при распознавании: уголки по реальному OpenCV-контурному изображению;
 *  - при появлении: короткая подтверждающая рамка, затем исчезает;
 *  - внутри кадра: подписи, кликабельные для журнала.
 * Никаких фиктивных стрелок для поверхностей, которые ORB сейчас не распознал.
 */
class GeoArOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var onMarkerClick: ((List<Long>) -> Unit)? = null
    private var scene = GeoScene()
    private var detectedImages: Map<Long, PlaneObservation> = emptyMap()
    private var showLabels = true
    private val acquiredAt = mutableMapOf<Long, Long>()
    private val targets = mutableListOf<Target>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val headline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = dp(13f)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val subtext = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFCEE5E9.toInt(); textAlign = Paint.Align.CENTER; textSize = dp(11f)
    }
    private val frameTimeMs = 1700L
    private fun dp(n: Float) = resources.displayMetrics.density * n

    fun setScene(scene: GeoScene, images: Map<Long, PlaneObservation> = emptyMap(), labels: Boolean = true) {
        val now = SystemClock.uptimeMillis()
        val visibleIds = scene.visible.map { it.anchor.id }.toSet()
        acquiredAt.keys.retainAll(visibleIds)
        for (id in visibleIds) if (id !in acquiredAt) acquiredAt[id] = now
        this.scene = scene
        detectedImages = images.filterKeys { it in visibleIds }
        showLabels = labels
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        targets.clear()
        if (width <= 0 || height <= 0) return
        val now = SystemClock.uptimeMillis()
        // Вне кадра — стрелка именно по перспективной геометрии, а не по
        // compass-only стрелке, которая ошибается при наклоне телефона.
        scene.offscreen.asSequence()
            .sortedWith(compareBy<GeoSceneMarker> { if (it.distanceMeters.isFinite()) it.distanceMeters else Double.MAX_VALUE }
                .thenBy { it.anchor.id })
            .mapNotNull { marker -> ArEdgeGuide.calculate(marker.screenPoint, marker.cameraPosition,
                marker.relativeBearingDegrees)?.let { marker to it } }
            .take(6)
            .forEach { (marker, dir) -> drawEdgeArrow(canvas, marker, dir) }

        val occupied = mutableListOf<RectF>()
        for (marker in scene.visible) {
            val p = marker.screenPoint ?: continue
            val centerX = (p.xFraction * width).toFloat()
            val centerY = (p.yFraction * height).toFloat()
            val name = marker.anchor.name.let { if (it.length > 19) it.take(18) + "…" else it }
            val distance = if (marker.distanceMeters.isFinite())
                AnchorGuidance.meters(marker.distanceMeters.coerceAtLeast(0.0))
                else "распознана опора"
            val color = AnchorCategory.of(marker.anchor.category).color
            val acquired = acquiredAt[marker.anchor.id] ?: now
            if (now - acquired < frameTimeMs) {
                val observation = detectedImages[marker.anchor.id]
                if (observation != null && marker.onPlane) drawImageFrame(canvas, observation, color)
                else drawCorners(canvas, centerX, centerY, dp(51f), dp(58f), color)
            }
            if (!showLabels) continue
            val x = centerX.coerceIn(dp(68f), (width - dp(68f)).coerceAtLeast(dp(68f)))
            val half = min(width / 2f - dp(12f),
                max(dp(68f), max(headline.measureText(name), subtext.measureText(distance)) / 2f + dp(14f)))
            val labelHeight = dp(43f)
            var y = (centerY + dp(54f)).coerceIn(dp(174f), (height - dp(145f)).coerceAtLeast(dp(174f)))
            var rect = RectF(x - half, y, x + half, y + labelHeight)
            repeat(3) {
                if (occupied.any { RectF.intersects(it, rect) }) {
                    y = (y + dp(46f)).coerceAtMost((height - dp(115f)).coerceAtLeast(dp(174f)))
                    rect = RectF(x - half, y, x + half, y + labelHeight)
                }
            }
            occupied += rect
            fill.color = 0xDC10222D.toInt()
            canvas.drawRoundRect(rect, dp(12f), dp(12f), fill)
            stroke.style = Paint.Style.STROKE; stroke.color = color; stroke.strokeWidth = dp(1.1f)
            canvas.drawRoundRect(rect, dp(12f), dp(12f), stroke)
            canvas.drawText(name, x, y + dp(18f), headline)
            canvas.drawText(distance, x, y + dp(34f), subtext)
            targets += Target(RectF(rect.left, min(centerY - dp(40f), rect.top),
                rect.right, rect.bottom), marker.ids)
        }
    }

    /** Four L-corners around a saved image's REAL (live ORB) quadrilateral. */
    private fun drawImageFrame(canvas: Canvas, o: PlaneObservation, color: Int) {
        if (o.frameWidth <= 0 || o.frameHeight <= 0) return
        val points = o.quad.corners.map {
            PlaneViewMapping.imageToView(it, o.frameWidth, o.frameHeight, width, height)
        }
        stroke.style = Paint.Style.STROKE; stroke.color = color
        stroke.strokeWidth = dp(2.5f); stroke.strokeCap = Paint.Cap.ROUND
        for (i in points.indices) {
            val curr = points[i]; val prev = points[(i + 3) % points.size]; val next = points[(i + 1) % points.size]
            val cx = curr.x.toFloat(); val cy = curr.y.toFloat()
            canvas.drawLine(cx, cy, cx + (prev.x.toFloat() - cx) * 0.19f,
                cy + (prev.y.toFloat() - cy) * 0.19f, stroke)
            canvas.drawLine(cx, cy, cx + (next.x.toFloat() - cx) * 0.19f,
                cy + (next.y.toFloat() - cy) * 0.19f, stroke)
        }
    }

    private fun drawCorners(canvas: Canvas, x: Float, y: Float, rx: Float, ry: Float, color: Int) {
        stroke.style = Paint.Style.STROKE; stroke.color = color; stroke.strokeWidth = dp(2f)
        stroke.strokeCap = Paint.Cap.ROUND
        val rect = RectF(x - rx, y - ry, x + rx, y + ry)
        val path = Path()
        val d = dp(15f)
        path.moveTo(rect.left + d, rect.top); path.lineTo(rect.left, rect.top); path.lineTo(rect.left, rect.top + d)
        path.moveTo(rect.right - d, rect.top); path.lineTo(rect.right, rect.top); path.lineTo(rect.right, rect.top + d)
        path.moveTo(rect.left, rect.bottom - d); path.lineTo(rect.left, rect.bottom); path.lineTo(rect.left + d, rect.bottom)
        path.moveTo(rect.right - d, rect.bottom); path.lineTo(rect.right, rect.bottom); path.lineTo(rect.right, rect.bottom - d)
        canvas.drawPath(path, stroke)
    }

    /** Arrow rotates continuously to actual camera ray; it also handles up/down. */
    private fun drawEdgeArrow(canvas: Canvas, marker: GeoSceneMarker, dir: ArEdgeDirection) {
        val x = (dir.xFraction * width).toFloat()
        val y = (dir.yFraction * height).toFloat()
        val color = AnchorCategory.of(marker.anchor.category).color
        fill.color = 0xE0142934.toInt()
        canvas.drawCircle(x, y, dp(29f), fill)
        stroke.style = Paint.Style.STROKE; stroke.color = color; stroke.strokeWidth = dp(1.8f)
        canvas.drawCircle(x, y, dp(29f), stroke)
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(dir.angleDegrees.toFloat())
        val arrow = Path().apply {
            moveTo(dp(17f), 0f)
            lineTo(-dp(9f), -dp(11f))
            lineTo(-dp(4f), 0f)
            lineTo(-dp(9f), dp(11f))
            close()
        }
        fill.color = color
        canvas.drawPath(arrow, fill)
        canvas.restore()
        val distance = if (marker.distanceMeters.isFinite())
            AnchorGuidance.meters(marker.distanceMeters.coerceAtLeast(0.0)) else "опора"
        // For the exact 180-degree case there is no unique shortest turn.
        val label = if (dir.ambiguousTurn) "180° · $distance" else distance
        val labelY = if (y > height * 0.55f) y - dp(41f) else y + dp(41f)
        fill.color = 0xD6112530.toInt()
        val half = max(dp(32f), subtext.measureText(label) / 2f + dp(10f))
        canvas.drawRoundRect(RectF(x - half, labelY - dp(13f), x + half, labelY + dp(7f)), dp(9f), dp(9f), fill)
        canvas.drawText(label, x, labelY + dp(2f), subtext)
        targets += Target(RectF(x - dp(33f), y - dp(33f), x + dp(33f), y + dp(34f)), marker.ids)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> targets.any { it.rect.contains(event.x, event.y) }
        MotionEvent.ACTION_UP -> {
            val target = targets.asReversed().firstOrNull { it.rect.contains(event.x, event.y) }
                ?: return false
            performClick()
            onMarkerClick?.invoke(target.ids)
            true
        }
        else -> super.onTouchEvent(event)
    }

    }

    override fun performClick(): Boolean { super.performClick(); return true }
    private data class Target(val rect: RectF, val ids: List<Long>)
}
