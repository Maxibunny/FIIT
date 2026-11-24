package com.example.arrabbitgarden.core

import kotlin.math.floor

/**
 * Расширенная сетка поверх опорной фактуры OpenCV.
 * Размеры в метрах приблизительны: без измеренного маркера масштаб неизвестен.
 */
object GardenGrid {
    const val MIN_UV = -0.30
    const val MAX_UV = 1.30
    const val COLUMNS = 8
    const val ROWS = 6

    data class Cell(val column: Int, val row: Int, val center: PlaneUv) {
        /** Человеческая нумерация с единицы. */
        val title: String get() = "${column + 1}:${row + 1}"
    }

    fun contains(uv: PlaneUv): Boolean = uv.u in MIN_UV..MAX_UV && uv.v in MIN_UV..MAX_UV

    /** Объекты ставятся в ЦЕНТР квадрата, а не в случайный пиксель касания. */
    fun cellAt(uv: PlaneUv): Cell? {
        if (!contains(uv)) return null
        val u = (uv.u - MIN_UV) / (MAX_UV - MIN_UV)
        val v = (uv.v - MIN_UV) / (MAX_UV - MIN_UV)
        val col = floor(u * COLUMNS).toInt().coerceIn(0, COLUMNS - 1)
        val row = floor(v * ROWS).toInt().coerceIn(0, ROWS - 1)
        return cell(col, row)
    }

    fun cell(col: Int, row: Int): Cell {
        require(col in 0 until COLUMNS && row in 0 until ROWS)
        val u = MIN_UV + (col + 0.5) * (MAX_UV - MIN_UV) / COLUMNS
        val v = MIN_UV + (row + 0.5) * (MAX_UV - MIN_UV) / ROWS
        return Cell(col, row, PlaneUv(u, v))
    }
}
