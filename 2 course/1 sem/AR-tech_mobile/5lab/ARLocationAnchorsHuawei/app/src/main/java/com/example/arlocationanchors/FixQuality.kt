package com.example.arlocationanchors

/**
 * Policy is independent of Android to make GPS edge cases testable on JVM.
 * Time is MONOTONIC (elapsedRealtimeNanos), never System.currentTimeMillis().
 * An enabled GPS switch is not a valid position fix.
 */
object FixQuality {
    const val MAX_FIX_AGE_MS = 15_000L
    const val MAX_SAVE_ACCURACY_M = 50f

    fun ageMillis(nowElapsedNanos: Long, fixElapsedNanos: Long): Long =
        (nowElapsedNanos - fixElapsedNanos) / 1_000_000L

    fun isFresh(nowElapsedNanos: Long, fixElapsedNanos: Long): Boolean {
        val ageMs = ageMillis(nowElapsedNanos, fixElapsedNanos)
        return ageMs in -1000L..MAX_FIX_AGE_MS
    }

    /** Prevent a slightly worse network fix from immediately replacing precise GPS. */
    fun shouldReplace(oldTimestampNanos: Long?, oldAccuracy: Float?,
                      candidateTimestampNanos: Long, candidateAccuracy: Float,
                      nowElapsedNanos: Long): Boolean {
        if (!candidateAccuracy.isFinite() || candidateAccuracy <= 0f ||
            !isFresh(nowElapsedNanos, candidateTimestampNanos)) return false
        if (oldTimestampNanos == null || oldAccuracy == null ||
            !isFresh(nowElapsedNanos, oldTimestampNanos)) return true
        if (candidateTimestampNanos <= oldTimestampNanos) return false
        val oldAge = ageMillis(nowElapsedNanos, oldTimestampNanos)
        // Always refresh after 5s to prevent an old excellent fix from freezing AR.
        return oldAge >= 5_000L || candidateAccuracy <= oldAccuracy + 18f
    }

    /** Both positions have uncertainty: near-preview is safer within combined error. */
    fun nearRadiusMeters(currentAccuracy: Float?, savedAccuracy: Float?): Double {
        val a = (currentAccuracy?.takeIf { it.isFinite() && it >= 0f } ?: 30f).toDouble()
        // Legacy SQLite anchors may not have recorded accuracy; do not assume 0m.
        val b = (savedAccuracy?.takeIf { it.isFinite() && it >= 0f } ?: 15f).toDouble()
        return kotlin.math.max(7.0, kotlin.math.hypot(a, b) * 0.70)
    }
}
