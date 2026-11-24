package com.example.arlocationanchors

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/** Only a visual guide/selection surface. The actual 3D model is rendered by GLES20. */
class PlaneOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var onPlaneTap: ((Float, Float, Int, Int) -> Unit)? = null
    /** Сетка нужна только в диагностике. Обычно показываем лёгкий контур и точку. */
    var showGrid: Boolean = false
        set(value) { field = value; invalidate() }
    private var observation: PlaneObservation? = null
    private var looking = false
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL; color=0x3330E7B4 }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE; strokeWidth=2.8f*density; color=0xFF48F5C2.toInt()
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE;strokeWidth=density; color=0xAA76FFDF.toInt()
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.WHITE;textSize=12*density;isFakeBoldText=true;textAlign=Paint.Align.CENTER
        setShadowLayer(3*density,0f,density,Color.BLACK)
    }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xFFFFD46B.toInt() }
    private var touchStartedInside = false

    fun showPlane(newObservation: PlaneObservation?, scanning: Boolean) {
        observation = newObservation
        looking = scanning
        invalidate()
    }

    private fun map(p: PlanePixel, observation: PlaneObservation): PlanePixel =
        PlaneViewMapping.imageToView(p, observation.frameWidth, observation.frameHeight, width, height)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val o = observation ?: run {
            // Маленький прицел только при создании: пустой кадр не выдаём за плоскость.
            if (looking) {
                val x = width * 0.5f
                val y = height * 0.52f
                marker.style = Paint.Style.STROKE
                marker.strokeWidth = 2f * density
                canvas.drawCircle(x, y, 10f * density, marker)
                canvas.drawLine(x - 16f * density, y, x - 6f * density, y, marker)
                canvas.drawLine(x + 6f * density, y, x + 16f * density, y, marker)
                canvas.drawLine(x, y - 16f * density, x, y - 6f * density, marker)
                canvas.drawLine(x, y + 6f * density, x, y + 16f * density, marker)
                marker.style = Paint.Style.FILL
            }
            return
        } // пока не найдена плоскость, рисуем только прицел
        val corners = o.quad.corners.map { map(it, o) }
        val path = Path()
        corners.forEachIndexed { index, v ->
            if (index == 0) path.moveTo(v.x.toFloat(), v.y.toFloat())
            else path.lineTo(v.x.toFloat(), v.y.toFloat())
        }
        path.close()
        val precision = o.precisionMarker
        border.color = if (precision) 0xB35DF5B9.toInt() else 0xB9FFD083.toInt()
        border.strokeWidth = if (showGrid) 2.4f * density else 1.7f * density
        if (showGrid) {
            canvas.drawPath(path, fill)
            canvas.drawPath(path, border)
            for (step in 1..3) {
                val f = step / 4.0
                listOf(Pair(PlaneUv(f,0.0), PlaneUv(f,1.0)),
                    Pair(PlaneUv(0.0,f), PlaneUv(1.0,f))).forEach { (a,b) ->
                    val p0 = o.quad.pixelAt(a) ?: return@forEach
                    val p1 = o.quad.pixelAt(b) ?: return@forEach
                    val v0 = map(p0,o); val v1 = map(p1,o)
                    canvas.drawLine(v0.x.toFloat(),v0.y.toFloat(),v1.x.toFloat(),v1.y.toFloat(),grid)
                }
            }
        } else {
            // Только четыре коротких уголка: не закрывают изображение камеры.
            for (i in corners.indices) {
                val curr = corners[i]
                val prev = corners[(i+3)%4]
                val next = corners[(i+1)%4]
                val cX = curr.x.toFloat(); val cY = curr.y.toFloat()
                val factor = 0.17f
                canvas.drawLine(cX,cY,cX+(prev.x.toFloat()-cX)*factor,
                    cY+(prev.y.toFloat()-cY)*factor,border)
                canvas.drawLine(cX,cY,cX+(next.x.toFloat()-cX)*factor,
                    cY+(next.y.toFloat()-cY)*factor,border)
            }
        }
        val selected = o.quad.pixelAt(o.placedAt) ?: return
        val position = map(selected,o)
        val x = position.x.toFloat(); val y = position.y.toFloat()
        // Золотое кольцо обозначает реальную точку касания внутри найденной опоры.
        marker.style = Paint.Style.STROKE
        marker.strokeWidth = 2.5f*density
        canvas.drawCircle(x,y,11*density,marker)
        marker.style = Paint.Style.FILL
        canvas.drawCircle(x,y,3.5f*density,marker)
        if (showGrid) {
            canvas.drawText(if (precision) "ArUco 0 · физическая опора" else "Фактура · приблизительно",
                width / 2f,(y-27*density).coerceAtLeast(28*density),text)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val o=observation ?: return false
        fun isInside(x:Float,y:Float):Boolean {
            val pixel=PlaneViewMapping.viewToImage(PlanePixel(x.toDouble(),y.toDouble()),
                o.frameWidth,o.frameHeight,width,height)
            return o.quad.uvAt(pixel)!=null
        }
        return when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchStartedInside=isInside(event.x,event.y)
                touchStartedInside
            }
            MotionEvent.ACTION_UP -> {
                if (!touchStartedInside) false else {
                    touchStartedInside=false
                    if(isInside(event.x,event.y)) {
                        performClick()
                        onPlaneTap?.invoke(event.x,event.y,width,height)
                    }
                    true
                }
            }
            MotionEvent.ACTION_CANCEL -> {touchStartedInside=false;false}
            else -> touchStartedInside
        }
    }
    override fun performClick():Boolean {super.performClick();return true}
}
