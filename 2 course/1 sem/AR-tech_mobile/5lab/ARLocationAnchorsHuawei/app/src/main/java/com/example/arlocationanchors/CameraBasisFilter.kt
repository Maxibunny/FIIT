package com.example.arlocationanchors

import kotlin.math.acos

/** Fast adaptive smoothing of the *whole* camera orientation, not yaw alone. */
class CameraBasisFilter {
    private var previous: CameraBasis? = null
    fun reset() { previous = null }
    fun push(raw: CameraBasis): CameraBasis {
        val old = previous ?: return raw.also { previous = it }
        val dot = old.forward.dot(raw.forward).coerceIn(-1.0, 1.0)
        val changeDeg = Math.toDegrees(acos(dot))
        val alpha = when {
            changeDeg >= 25.0 -> 0.82
            changeDeg >= 10.0 -> 0.60
            changeDeg >= 3.0 -> 0.40
            else -> 0.23
        }
        fun blend(a: Vec3, b: Vec3) = (a * (1.0 - alpha) + b * alpha).normalized()
        val fwd = blend(old.forward, raw.forward)
        val approximateRight = blend(old.right, raw.right)
        val up = approximateRight.cross(fwd).normalized()
        val right = fwd.cross(up).normalized()
        return CameraBasis(right, up, fwd).also { previous = it }
    }
}
