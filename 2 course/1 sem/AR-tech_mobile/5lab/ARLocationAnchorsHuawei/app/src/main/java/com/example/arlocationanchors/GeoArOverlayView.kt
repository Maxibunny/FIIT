package com.example.arlocationanchors

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * ТОЛЬКО 2D HUD: названия/расстояния, стрелки, обработка нажатий.
 * 3D-геометрия уже рисуется настоящим OpenGL ES в GeoGlRenderer;
 * этот Canvas НЕ рисует 3D и не имитирует его полигонами.
 */
class GeoArOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var onMarkerClick: ((List<Long>) -> Unit)? = null
    private var scene = GeoScene()
    private var fov = 62.0
    private var pitch = 0f
    private val targets = mutableListOf<Target>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val headline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = dp(14f)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val subtext = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFCEE5E9.toInt(); textAlign = Paint.Align.CENTER; textSize = dp(12f)
    }
    private fun dp(n: Float): Float = resources.displayMetrics.density * n

    fun setScene(scene: GeoScene, fovDegrees: Double, pitchDegrees: Float) {
        this.scene = scene
        fov = fovDegrees.coerceIn(35.0, 100.0)
        pitch = pitchDegrees
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        targets.clear()
        // Лёгкие подписи ТОЛЬКО у моделей внутри кадра. 3D рисует GLES.
        // Внекадровое направление показывает один компактный навигатор AnchorGuideView.
        val occupied = mutableListOf<RectF>()
        for (marker in scene.visible) {
            val p = marker.screenPoint ?: continue
            if (width <= 0 || height <= 0) continue
            val x = (p.xFraction * width).toFloat().coerceIn(dp(68f), (width - dp(68f)).coerceAtLeast(dp(68f)))
            val projectedY = (p.yFraction * height).toFloat()
            val name = marker.anchor.name.let { if (it.length > 19) it.take(18) + "…" else it }
            val distance = if (marker.distanceMeters.isFinite())
                "%.0f м".format(java.util.Locale.US, marker.distanceMeters.coerceAtLeast(0.0))
                else "позиция по поверхности"
            headline.textSize = dp(12.5f)
            subtext.textSize = dp(11f)
            val half = min(width / 2f - dp(12f),
                max(dp(68f), max(headline.measureText(name), subtext.measureText(distance)) / 2f + dp(14f)))
            val labelHeight = dp(43f)
            var y = (projectedY + dp(54f)).coerceIn(dp(125f), (height - dp(95f)).coerceAtLeast(dp(125f)))
            var rect = RectF(x - half, y, x + half, y + labelHeight)
            // Keep labels legible without clustering / deleting their 3D models.
            repeat(4) {
                if (occupied.any { RectF.intersects(it, rect) }) {
                    y = (y + dp(47f)).coerceAtMost((height - dp(63f)).coerceAtLeast(dp(125f)))
                    rect = RectF(x - half, y, x + half, y + labelHeight)
                }
            }
            occupied += rect
            fill.color = 0xD510212B.toInt()
            canvas.drawRoundRect(rect, dp(12f), dp(12f), fill)
            stroke.color = AnchorCategory.of(marker.anchor.category).color
            stroke.strokeWidth = dp(1.1f)
            canvas.drawRoundRect(rect, dp(12f), dp(12f), stroke)
            canvas.drawText(name, x, y + dp(18f), headline)
            canvas.drawText(distance, x, y + dp(34f), subtext)
            targets += Target(RectF(rect.left, min(projectedY - dp(40f), rect.top),
                rect.right, rect.bottom), marker.ids)
        }
    }

    private fun arrow(canvas: Canvas, marker: GeoSceneMarker, right: Boolean) {
        val x = if (right) width - dp(25f) else dp(25f)
        val y = height * 0.38f
        val shape = Path()
        if (right) {
            shape.moveTo(x + dp(12f), y); shape.lineTo(x - dp(9f), y - dp(15f))
            shape.lineTo(x - dp(9f), y + dp(15f))
        } else {
            shape.moveTo(x - dp(12f), y); shape.lineTo(x + dp(9f), y - dp(15f))
            shape.lineTo(x + dp(9f), y + dp(15f))
        }
        shape.close()
        fill.color = AnchorCategory.of(marker.anchor.category).color
        canvas.drawPath(shape, fill)
        canvas.drawText("%.0f м".format(java.util.Locale.US, marker.distanceMeters), x, y + dp(30f), subtext)
        targets += Target(RectF(x - dp(26f), y - dp(24f), x + dp(26f), y + dp(40f)), marker.ids)
    }

    /** Vertical direction arrows for markers outside the camera's pitch FOV. */
    private fun verticalArrow(canvas: Canvas, marker: GeoSceneMarker, above: Boolean) {
        val x = width * 0.5f
        val y = if (above) dp(30f) else height - dp(35f)
        val shape = Path()
        if (above) {
            shape.moveTo(x, y - dp(11f))
            shape.lineTo(x - dp(14f), y + dp(11f))
            shape.lineTo(x + dp(14f), y + dp(11f))
        } else {
            shape.moveTo(x, y + dp(11f))
            shape.lineTo(x - dp(14f), y - dp(11f))
            shape.lineTo(x + dp(14f), y - dp(11f))
        }
        shape.close()
        fill.color = AnchorCategory.of(marker.anchor.category).color
        canvas.drawPath(shape, fill)
        targets += Target(RectF(x - dp(30f), y - dp(24f), x + dp(30f), y + dp(24f)), marker.ids)
    }

    private fun hint(canvas: Canvas, message: String) {
        val x = width / 2f
        val y = height * 0.30f
        val half = min(width / 2f - dp(14f), dp(155f))
        fill.color = 0xCE152732.toInt()
        canvas.drawRoundRect(RectF(x - half, y - dp(22f), x + half, y + dp(25f)), dp(12f), dp(12f), fill)
        subtext.textSize = dp(13f)
        canvas.drawText(message, x, y + dp(5f), subtext)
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
