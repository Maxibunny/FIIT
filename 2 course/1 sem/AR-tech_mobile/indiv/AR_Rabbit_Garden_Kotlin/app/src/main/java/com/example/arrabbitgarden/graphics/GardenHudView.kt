package com.example.arrabbitgarden.graphics

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.example.arrabbitgarden.core.ScreenPoint
import kotlin.math.hypot

/** Подпись объекта располагается над 3D-моделью, стрелка меняет цвет при возвращении домой. */
data class RabbitHudLabel(val id: Long, val progress: Int, val head: ScreenPoint)
data class RouteHudArrow(val from: ScreenPoint, val to: ScreenPoint, val homeward: Boolean)

class GardenHudView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val dp = resources.displayMetrics.density
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2.5f * dp; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 11f * dp; textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        setShadowLayer(3f * dp, 0f, 1f * dp, Color.BLACK)
    }
    private var arrows: List<RouteHudArrow> = emptyList()
    private var labels: List<RabbitHudLabel> = emptyList()

    fun showScene(routes: List<RouteHudArrow>, rabbitLabels: List<RabbitHudLabel>) {
        arrows = routes.toList()
        labels = rabbitLabels.toList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Ненавязчивый центральный прицел: помогает удерживать найденную опору.
        pen.color = 0xA8ECFFF5.toInt()
        canvas.drawCircle(width * 0.5f, height * 0.52f, 5f * dp, pen)
        // Движущиеся шевроны визуально показывают текущее направление пути.
        for (route in arrows) {
            if (!route.from.within(0.2) || !route.to.within(0.2)) continue
            val x0 = (route.from.xFraction * width).toFloat()
            val y0 = (route.from.yFraction * height).toFloat()
            val x1 = (route.to.xFraction * width).toFloat()
            val y1 = (route.to.yFraction * height).toFloat()
            val dx = x1 - x0; val dy = y1 - y0
            val length = hypot(dx, dy)
            if (length < 24f * dp) continue
            val nx = dx / length; val ny = dy / length
            val color = if (route.homeward) 0xFF7CC8FF.toInt() else 0xFFFFD374.toInt()
            pen.color = color
            pen.alpha = 180
            canvas.drawLine(x0, y0, x1, y1, pen)
            pen.alpha = 255
            val phase = (SystemClock.uptimeMillis() % 950L) / 950f
            for (i in 0..2) {
                val t = ((phase + i / 3f) % 1f) * 0.82f + 0.09f
                val x = x0 + dx * t; val y = y0 + dy * t
                val wing = 7f * dp
                val p = Path().apply {
                    moveTo(x - nx*wing - ny*wing*0.70f, y - ny*wing + nx*wing*0.70f)
                    lineTo(x, y)
                    lineTo(x - nx*wing + ny*wing*0.70f, y - ny*wing - nx*wing*0.70f)
                }
                canvas.drawPath(p, pen)
            }
            txt.color = color
            canvas.drawText(if (route.homeward) "ДОМОЙ" else "К ТРАВЕ",
                (x0+x1)/2f, (y0+y1)/2f - 9f*dp, txt)
        }
        // Лейбл каждого кролика отдельно: номер и настоящий процент роста.
        for (label in labels) {
            if (!label.head.within(0.1)) continue
            val x = (label.head.xFraction * width).toFloat().coerceIn(54f*dp, width-54f*dp)
            val y = (label.head.yFraction * height).toFloat().coerceIn(76f*dp, height-140f*dp)
            val rect = RectF(x-48f*dp,y-37f*dp,x+48f*dp,y+11f*dp)
            fill.color = 0xD8183026.toInt()
            canvas.drawRoundRect(rect, 12f*dp, 12f*dp, fill)
            txt.color = Color.WHITE; txt.textSize = 12f*dp
            canvas.drawText("Кролик №${label.id}", x, y-18f*dp, txt)
            txt.textSize = 11f*dp
            canvas.drawText("Рост ${label.progress}%", x, y-3f*dp, txt)
            fill.color = 0x885D8E7B.toInt()
            canvas.drawRoundRect(RectF(x-37f*dp,y+2f*dp,x+37f*dp,y+6f*dp),2f*dp,2f*dp,fill)
            fill.color = 0xFF77E9C1.toInt()
            canvas.drawRoundRect(RectF(x-37f*dp,y+2f*dp,x+(-37f+74f*label.progress/100f)*dp,y+6f*dp),
                2f*dp,2f*dp,fill)
        }
    }
}
