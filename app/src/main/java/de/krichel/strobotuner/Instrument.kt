package de.krichel.strobotuner

import kotlin.math.abs

/** Open strings as MIDI notes in playing order; none for the chromatic tuner. */
class Instrument(val label: String, vararg val strings: Int) {

    /** The note to tune to when the signal sounds at [hz]. */
    fun nearest(hz: Double, temperament: Temperament, a4: Double): Int =
        if (strings.isEmpty()) temperament.nearest(hz, a4)
        else strings.minBy { abs(cents(hz / temperament.frequency(it, a4))) }

    /** [midi] itself if the instrument has it, otherwise the closest string. */
    fun snap(midi: Int): Int =
        if (strings.isEmpty() || midi in strings) midi else strings.minBy { abs(it - midi) }

    /** The neighbouring note or string, stopping at either end. */
    fun step(midi: Int, delta: Int): Int =
        if (strings.isEmpty()) (midi + delta).coerceIn(Analyzer.LOWEST, Analyzer.HIGHEST)
        else strings[(strings.indexOf(snap(midi)) + delta).coerceIn(0, strings.lastIndex)]
}

object Instruments {
    val all: List<Instrument> = listOf(
        Instrument("Chromatisch"),
        Instrument("Gitarre", 40, 45, 50, 55, 59, 64),
        Instrument("Bass", 28, 33, 38, 43),
        Instrument("Violine", 55, 62, 69, 76),
        Instrument("Viola", 48, 55, 62, 69),
        Instrument("Cello", 36, 43, 50, 57),
        Instrument("Ukulele", 67, 60, 64, 69),
    )
}
