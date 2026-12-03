package de.krichel.strobotuner

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.roundToInt

/**
 * YIN pitch detector (de Cheveigné & Kawahara 2002). Short periods are searched
 * at the full sample rate, long ones at half rate to save time.
 */
class PitchDetector(private val sampleRate: Int, private val inputSize: Int) {
    private val half = FloatArray(inputSize / 2)

    /** Returns the fundamental in Hz, or 0 if no clear pitch is present. */
    fun detect(input: FloatArray): Double {
        require(input.size == inputSize)
        val high = search(input, 2, SPLIT_LAG, sampleRate / MAX_HZ)
        if (high > 0) return sampleRate / refine(input, high)
        for (i in half.indices) half[i] = 0.5f * (input[2 * i] + input[2 * i + 1])
        val rate = sampleRate / 2
        val low = search(half, SPLIT_LAG / 2 - 2, (rate / MIN_HZ).toInt(), 0.0)
        return if (low > 0) rate / low else 0.0
    }

    private fun difference(data: FloatArray, lag: Int, window: Int): Float {
        var sum = 0f
        for (i in 0 until window) {
            val d = data[i] - data[i + lag]
            sum += d * d
        }
        return sum
    }

    /** Period in samples of the first clear dip between [from] and [to], else 0. */
    private fun search(data: FloatArray, from: Int, to: Int, shortest: Double): Double {
        val window = data.size - to - 2
        val diff = DoubleArray(to + 2)
        var running = 0.0
        diff[0] = 1.0
        var found = 0
        var inDip = false
        // Take the deepest point of the first dip below the threshold, so that
        // noise ripples on its flanks do not count as minima.
        for (lag in 1..to) {
            val sum = difference(data, lag, window)
            running += sum
            diff[lag] = if (running > 0) sum * lag / running else 1.0
            if (lag < maxOf(from, shortest.toInt())) continue
            if (diff[lag] < THRESHOLD) {
                inDip = true
                if (found == 0 || diff[lag] < diff[found]) found = lag
            } else if (inDip) {
                break
            }
        }
        // A minimum on the edge of the search range is not a real one.
        if (found > 0) {
            if (diff[found + 1] == 0.0) {
                val next = difference(data, found + 1, window)
                diff[found + 1] = next * (found + 1) / (running + next)
            }
            if (diff[found - 1] < diff[found] || diff[found + 1] < diff[found]) found = 0
        }
        if (found == 0) return 0.0
        return found + vertex(diff[found - 1], diff[found], diff[found + 1])
    }

    /** Measures across several periods, which divides the interpolation error. */
    private fun refine(data: FloatArray, period: Double): Double {
        val multiple = (REFINE_LAG / period).toInt()
        if (multiple < 2) return period
        val centre = (multiple * period).roundToInt()
        val reach = maxOf(2, (period / 3).toInt())
        val window = data.size - centre - reach - 2
        var best = centre
        var bestValue = Float.MAX_VALUE
        for (lag in centre - reach..centre + reach) {
            val value = difference(data, lag, window)
            if (value < bestValue) {
                bestValue = value
                best = lag
            }
        }
        val shift = vertex(
            difference(data, best - 1, window).toDouble(),
            bestValue.toDouble(),
            difference(data, best + 1, window).toDouble()
        )
        return (best + shift) / multiple
    }

    /** Offset of a parabola's minimum through three equally spaced points. */
    private fun vertex(a: Double, b: Double, c: Double): Double {
        val curve = a - 2 * b + c
        return if (curve > 0) (0.5 * (a - c) / curve).coerceIn(-1.0, 1.0) else 0.0
    }

    private companion object {
        const val MIN_HZ = 25.0
        const val MAX_HZ = 4500.0
        const val THRESHOLD = 0.15
        const val SPLIT_LAG = 192
        const val REFINE_LAG = 400
    }
}

/**
 * Compares the signal with a reference oscillator that runs on absolute sample
 * time. The resulting phase stands still when the input matches the reference,
 * and advances (input sharp) or recedes (input flat) otherwise.
 */
class PhaseProbe(private val sampleRate: Int) {
    /** Phase in cycles, -0.5..0.5. */
    var phase = 0.0
        private set
    /** Peak amplitude of the matched component, full scale = 1. */
    var amplitude = 0.0
        private set

    private var window = DoubleArray(0)

    fun windowLength(referenceHz: Double, maxLength: Int): Int =
        (12 * sampleRate / referenceHz).roundToInt().coerceIn(2048, maxLength)

    /**
     * [history] ends with the newest sample, whose absolute index is [end] - 1.
     */
    fun measure(history: FloatArray, end: Long, hz: Double, length: Int) {
        if (window.size != length) {
            window = DoubleArray(length) { 0.5 - 0.5 * cos(2 * PI * it / length) }
        }
        val offset = history.size - length
        val cyclesPerSample = hz / sampleRate
        val startCycles = (cyclesPerSample * (end - length)) % 1.0
        var c = cos(2 * PI * startCycles)
        var s = sin(2 * PI * startCycles)
        val stepC = cos(2 * PI * cyclesPerSample)
        val stepS = sin(2 * PI * cyclesPerSample)
        var re = 0.0
        var im = 0.0
        for (i in 0 until length) {
            val x = history[offset + i] * window[i]
            re += x * c
            im -= x * s
            val next = c * stepC - s * stepS
            s = s * stepC + c * stepS
            c = next
        }
        phase = atan2(im, re) / (2 * PI)
        amplitude = 4 * hypot(re, im) / length
    }
}
