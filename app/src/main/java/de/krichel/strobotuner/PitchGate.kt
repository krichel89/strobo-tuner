package de.krichel.strobotuner

import kotlin.math.abs

/**
 * Keeps stray detections off the display: a pitch far from the last accepted
 * one counts only after it has been found several times in a row.
 */
class PitchGate {
    /** Last accepted pitch in Hz, 0 without a signal. */
    var hz = 0.0
        private set

    private var candidate = 0.0
    private var count = 0
    private var misses = 0

    /**
     * Feeds one detection, 0 meaning none. Returns true when [hz] has just
     * started or jumped to a different pitch.
     */
    fun accept(found: Double): Boolean {
        if (found <= 0) {
            count = 0
            if (++misses >= DROPOUTS) hz = 0.0
            return false
        }
        misses = 0
        if (hz > 0 && abs(cents(found / hz)) < NEAR) {
            hz = found
            count = 0
            return false
        }
        count = if (count > 0 && abs(cents(found / candidate)) < SAME) count + 1 else 1
        candidate = found
        if (count < needed(found)) return false
        hz = found
        count = 0
        return true
    }

    /** Harmonics are the usual mistake, so such jumps need longer proof. */
    private fun needed(found: Double): Int {
        if (hz <= 0) return START
        val jump = abs(cents(found / hz))
        return if (HARMONIC_JUMPS.any { abs(jump - it) < SAME }) HARMONIC else JUMP
    }

    private companion object {
        const val NEAR = 80.0
        const val SAME = 50.0
        const val START = 2
        const val JUMP = 4
        const val HARMONIC = 8
        const val DROPOUTS = 3
        // Octave, octave plus fifth, two octaves
        val HARMONIC_JUMPS = doubleArrayOf(1200.0, 1902.0, 2400.0)
    }
}
