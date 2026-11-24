package com.example.arrabbitgarden.graphics

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.example.arrabbitgarden.core.*

/**
 * Расширенный виртуальный пол 8×6. Его клетки вычисляются через гомографию OpenCV.
 * Рисование НЕ заменяет поиск поверхности: без свежей позы сетка исчезает.
 */
class PlaneOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var onCellTap: ((GardenGrid.Cell) -> Unit)? = null
    var showGrid: Boolean = true
        set(value) { field = value; invalidate() }
    var mode: PlacementMode = PlacementMode.VIEW
        set(value) { field = value; selectedCell = null; invalidate() }

    private var observation: PlaneObservation? = null
    private var selectedCell: GardenGrid.Cell? = null
    private var touchedAtMs = 0L
    private var touchStartedInside = false
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x223EF1BC; style = Paint.Style.FILL }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF55FFD0.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.2f * density
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x8872FDD3.toInt(); style = Paint.Style.STROKE; strokeWidth = 1f * density
    }
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x88FFE39B.toInt(); style = Paint.Style.FILL
    }
    private val help = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 11f * density; textAlign = Paint.Align.CENTER
        setShadowLayer(3f*density, 0f, density, Color.BLACK)
    }

    fun showPlane(newObservation: PlaneObservation?, scanning: Boolean) {
        observation = newObservation
        invalidate()
    }

    private fun projected(uv: PlaneUv, obs: PlaneObservation): PlanePixel? =
        obs.quad.pixelAt(uv)?.let {
            PlaneViewMapping.imageToView(it, obs.frameWidth, obs.frameHeight, width, height)
        }

    private fun cellAtScreen(x: Float, y: Float): GardenGrid.Cell? {
        val o = observation ?: return null
        val imagePoint = PlaneViewMapping.viewToImage(
            PlanePixel(x.toDouble(), y.toDouble()), o.frameWidth, o.frameHeight, width, height
        )
        return o.quad.uvAtExtended(imagePoint)?.let(GardenGrid::cellAt)
    }

    private fun polygon(o: PlaneObservation, vertices: List<PlaneUv>): Path? {
        val path = Path()
        vertices.forEachIndexed { index, uv ->
            val p = projected(uv, o) ?: return null
            if (index == 0) path.moveTo(p.x.toFloat(), p.y.toFloat())
            else path.lineTo(p.x.toFloat(), p.y.toFloat())
        }
        path.close()
        return path
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val o = observation ?: return
        val min = GardenGrid.MIN_UV
        val max = GardenGrid.MAX_UV
        val outer = polygon(o, listOf(
            PlaneUv(min, min), PlaneUv(max, min), PlaneUv(max, max), PlaneUv(min, max)
        )) ?: return
        canvas.drawPath(outer, fill)
        canvas.drawPath(outer, border)

        // Во время постановки сетка показывается независимо от настроек отображения.
        if (showGrid || mode != PlacementMode.VIEW) {
            for (i in 1 until GardenGrid.COLUMNS) {
                val u = min + (max - min) * i / GardenGrid.COLUMNS
                val a = projected(PlaneUv(u, min), o) ?: continue
                val b = projected(PlaneUv(u, max), o) ?: continue
                canvas.drawLine(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), line)
            }
            for (j in 1 until GardenGrid.ROWS) {
                val v = min + (max - min) * j / GardenGrid.ROWS
                val a = projected(PlaneUv(min, v), o) ?: continue
                val b = projected(PlaneUv(max, v), o) ?: continue
                canvas.drawLine(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), line)
            }
        }

        val selected = selectedCell
        if (selected != null && android.os.SystemClock.uptimeMillis() - touchedAtMs < 850L) {
            val col = selected.column
            val row = selected.row
            val du = (max-min)/GardenGrid.COLUMNS
            val dv = (max-min)/GardenGrid.ROWS
            val u0 = min+col*du; val v0 = min+row*dv
            val path = polygon(o, listOf(PlaneUv(u0,v0), PlaneUv(u0+du,v0),
                PlaneUv(u0+du,v0+dv), PlaneUv(u0,v0+dv)))
            if (path != null) canvas.drawPath(path, highlight)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchStartedInside = cellAtScreen(event.x, event.y) != null
                touchStartedInside
            }
            MotionEvent.ACTION_UP -> {
                if (!touchStartedInside) false else {
                    touchStartedInside = false
                    val cell = cellAtScreen(event.x, event.y)
                    if (cell != null) {
                        performClick()
                        if (mode != PlacementMode.VIEW) {
                            selectedCell = cell
                            touchedAtMs = android.os.SystemClock.uptimeMillis()
                            onCellTap?.invoke(cell)
                            invalidate()
                        }
                    }
                    true
                }
            }
            MotionEvent.ACTION_CANCEL -> { touchStartedInside = false; false }
            else -> touchStartedInside
        }
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
