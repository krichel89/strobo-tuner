package de.krichel.strobotuner

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

val HARMONICS = intArrayOf(1, 2, 4, 8)

data class Settings(
    val a4: Double = 440.0,
    val temperament: Temperament = Temperaments.all[0],
    val instrument: Instrument = Instruments.all[0],
    /** Fixed MIDI note, or null for automatic detection. */
    val locked: Int? = null,
)

/** Immutable snapshot handed from the audio thread to the UI. */
class Reading(
    val midi: Int,
    val targetHz: Double,
    /** Deviation in cents, NaN while there is no usable signal. */
    val cents: Double,
    /** Strobe rings, one per partial in [HARMONICS]: phase in cycles, */
    val phase: DoubleArray,
    /** drift in cycles per second */
    val drift: DoubleArray,
    /** and brightness 0..1. */
    val level: DoubleArray,
)

/** Platform-independent signal chain; feed it blocks of [hop] samples. */
class Analyzer(private val sampleRate: Int) {
    val hop = sampleRate / 100
    private val history = FloatArray(HISTORY)
    private val pitchInput = FloatArray(PITCH_WINDOW)
    private val detector = PitchDetector(sampleRate, PITCH_WINDOW)
    private val probes = Array(HARMONICS.size) { PhaseProbe(sampleRate) }

    private var total = 0L
    private var blocks = 0
    private var midi = 69
    private var candidate = -1
    private var candidateCount = 0
    private val gate = PitchGate()
    private var detectedHz = 0.0
    private var lastTarget = 0.0
    private val lastPhase = DoubleArray(HARMONICS.size)
    private val drift = DoubleArray(HARMONICS.size)
    private var primed = false

    fun process(block: FloatArray, settings: Settings): Reading {
        require(block.size == hop)
        history.copyInto(history, 0, hop, HISTORY)
        block.copyInto(history, HISTORY - hop)
        total += hop

        var energy = 0.0
        for (v in block) energy += v * v
        val audible = sqrt(energy / hop) > GATE

        if (blocks++ % 5 == 0) {
            history.copyInto(pitchInput, 0, HISTORY - PITCH_WINDOW, HISTORY)
            val jumped = gate.accept(if (audible) detector.detect(pitchInput) else 0.0)
            detectedHz = gate.hz
            if (detectedHz > 0) follow(settings, jumped)
        }
        midi = settings.locked ?: settings.instrument.snap(midi)

        val target = settings.temperament.frequency(midi, settings.a4)
        if (target != lastTarget) {
            lastTarget = target
            primed = false
            drift.fill(0.0)
        }

        val phase = DoubleArray(HARMONICS.size)
        val level = DoubleArray(HARMONICS.size)
        val amplitude = DoubleArray(HARMONICS.size)
        val length = probes[0].windowLength(target, HISTORY)
        for ((i, harmonic) in HARMONICS.withIndex()) {
            val hz = target * harmonic
            if (hz >= sampleRate * 0.45) continue
            val probe = probes[i]
            probe.measure(history, total, hz, length)
            phase[i] = probe.phase
            if (primed) {
                var step = probe.phase - lastPhase[i]
                step -= step.roundToInt()
                drift[i] += SMOOTHING * (step * sampleRate / hop - drift[i])
            }
            lastPhase[i] = probe.phase
            amplitude[i] = probe.amplitude
            val db = 20 * log10(probe.amplitude + 1e-9)
            level[i] = if (audible) ((db + 70) / 35).coerceIn(0.0, 1.0) else 0.0
        }
        primed = true
        // A partial more than 30 dB below the strongest is only noise or
        // distortion: keep its ring pale and do not use it for the fine reading.
        val strongest = amplitude.max()
        for (i in level.indices) if (amplitude[i] < strongest * PARTIAL_FLOOR) level[i] = 0.0

        return Reading(midi, target, deviation(target, level), phase, drift.copyOf(), level)
    }

    /**
     * A confirmed jump switches the note at once; a pitch drifting towards the
     * neighbouring note only after three matching detections in a row.
     */
    private fun follow(settings: Settings, jumped: Boolean) {
        val found = settings.instrument.nearest(detectedHz, settings.temperament, settings.a4)
        if (found == candidate) candidateCount++ else {
            candidate = found
            candidateCount = 1
        }
        if ((jumped || candidateCount >= 3) && found in LOWEST..HIGHEST) midi = found
    }

    /** Coarse value from YIN when far off, fine value from phase drift when close. */
    private fun deviation(target: Double, level: DoubleArray): Double {
        if (detectedHz <= 0) return Double.NaN
        val coarse = cents(detectedHz / target)
        if (abs(coarse) > 30) return coarse
        // Fundamental if it is reasonably strong, otherwise the strongest partial.
        val best = if (level[0] > 0.35) 0 else level.indices.maxBy { level[it] }
        if (level[best] <= 0.1) return coarse
        val fine = cents(1 + drift[best] / (target * HARMONICS[best]))
        return if (abs(fine - coarse) < 15) fine else coarse
    }

    companion object {
        const val LOWEST = 21   // A0
        const val HIGHEST = 108 // C8
        private const val HISTORY = 16384
        private const val PITCH_WINDOW = 8192
        private const val GATE = 0.002
        private const val SMOOTHING = 0.08
        private const val PARTIAL_FLOOR = 0.032 // -30 dB
    }
}
