package com.example.arlocationanchors

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Минималистичный «навигатор» поверх камеры. Даже если 3D-якорь за кадром,
 * здесь остаётся его название, расстояние и примерное направление.
 * Иконка — 2D указатель, а не подменяющая реальную AR-привязку 3D-модель.
 */
class AnchorGuideView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDF10222D.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.8f); color = 0xFF67909B.toInt() }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF59E4BC.toInt() }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = dp(15.5f); typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9D0D6.toInt(); textSize = dp(12f) }
    private val arrow = Path().apply {
        moveTo(0f, -dp(16f)); lineTo(-dp(8f), dp(11f)); lineTo(0f, dp(5f))
        lineTo(dp(8f), dp(11f)); close()
    }
    private var data = AnchorGuide(title = "Геометки", detail = "Ищем GPS и сохранённые точки")
    private fun dp(v: Float) = v * density

    fun setGuide(guide: AnchorGuide) {
        if (data == guide) return
        data = guide
        contentDescription = "${guide.title}. ${guide.detail}. Коснись для выбора метки"
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(80f).toInt(), MeasureSpec.EXACTLY))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w < dp(155f)) return
        canvas.drawRoundRect(RectF(dp(1f), dp(1f), w-dp(1f),h-dp(1f)),dp(18f),dp(18f),background)
        val cx = dp(44f); val cy = h/2f
        ring.color = when { data.tracked -> 0xFF55F5B8.toInt(); data.close -> 0xFFF3C678.toInt(); data.ready -> 0xFF67909B.toInt(); else -> 0xFF6A8292.toInt() }
        canvas.drawCircle(cx,cy,dp(27f),ring)
        // Снимок nullable-угла: Kotlin может безопасно проверить локальный val,
        // в отличие от свойства, которое теоретически меняется между чтениями.
        val directionDegrees = data.directionDegrees
        if (directionDegrees != null) {
            canvas.save(); canvas.translate(cx,cy)
            canvas.rotate(directionDegrees.toFloat())
            arrowPaint.color = 0xFF56E4BE.toInt()
            canvas.drawPath(arrow,arrowPaint)
            canvas.restore()
        } else {
            arrowPaint.color = if(data.tracked) 0xFF56E4BE.toInt() else 0xFFF3C678.toInt()
            canvas.drawCircle(cx,cy,dp(9f),arrowPaint)
            arrowPaint.color = 0xFF10222D.toInt()
            canvas.drawCircle(cx,cy,dp(3.5f),arrowPaint)
        }
        val x = dp(85f)
        canvas.drawText(shorten(data.title,titlePaint,w - x - dp(18f)),x,dp(33f),titlePaint)
        canvas.drawText(shorten(data.detail,detailPaint,w-x-dp(15f)),x,dp(55f),detailPaint)
    }

    private fun shorten(str: String, paint: Paint, limit: Float): String {
        if (paint.measureText(str) <= limit) return str
        val ellipsis = "…"
        var n = str.length
        while (n > 0 && paint.measureText(str.substring(0,n) + ellipsis) > limit) n--
        return str.substring(0, n) + ellipsis
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
