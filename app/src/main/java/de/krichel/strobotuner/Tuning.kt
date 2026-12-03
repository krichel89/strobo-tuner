package de.krichel.strobotuner

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Cent value of a frequency ratio. */
fun cents(ratio: Double): Double = 1200.0 * ln(ratio) / ln(2.0)

private val PURE_FIFTH = cents(3.0 / 2.0)
private val PYTH_COMMA = cents(531441.0 / 524288.0)
private val SYNT_COMMA = cents(81.0 / 80.0)
private val SCHISMA = PYTH_COMMA - SYNT_COMMA

/**
 * A temperament, described by how much each fifth deviates from a pure one.
 * [tempering] holds 11 fifths in a chain starting at pitch class [start];
 * the twelfth fifth closes the circle and takes up the remainder.
 */
class Temperament(val label: String, start: Int, tempering: DoubleArray) {
    /** Deviation from equal temperament in cents per pitch class (C = 0). */
    val offsets: DoubleArray = DoubleArray(12).also { result ->
        require(tempering.size == 11)
        val absolute = DoubleArray(12)
        var pitchClass = start
        var position = 0.0
        absolute[pitchClass] = position
        for (t in tempering) {
            position += PURE_FIFTH + t
            pitchClass = (pitchClass + 7) % 12
            absolute[pitchClass] = position
        }
        for (pc in 0 until 12) {
            val d = absolute[pc] - absolute[0] - pc * 100.0
            result[pc] = d - 1200.0 * (d / 1200.0).roundToInt()
        }
    }

    /** Frequency of a MIDI note; A4 (69) always equals [a4]. */
    fun frequency(midi: Int, a4: Double): Double {
        val deviation = offsets[Math.floorMod(midi, 12)] - offsets[9]
        return a4 * 2.0.pow((midi - 69) / 12.0 + deviation / 1200.0)
    }

    /** MIDI note whose tempered pitch is closest to [hz]. */
    fun nearest(hz: Double, a4: Double): Int {
        val guess = (69 + 12 * ln(hz / a4) / ln(2.0)).roundToInt()
        return (guess - 1..guess + 1).minBy { abs(cents(hz / frequency(it, a4))) }
    }
}

object Temperaments {
    private const val C = 0
    private const val ES = 3

    // Chain from C: C-G G-D D-A A-E E-H H-Fis Fis-Cis Cis-Gis Gis-Es Es-B B-F
    private fun fromC(vararg tempered: Pair<Int, Double>) =
        DoubleArray(11).also { for ((i, v) in tempered) it[i] = v }

    val all: List<Temperament> = listOf(
        Temperament("Gleichstufig", C, DoubleArray(11) { -PYTH_COMMA / 12 }),
        // Wolf fifth Gis-Es
        Temperament("Pythagoreisch", ES, DoubleArray(11)),
        Temperament("1/4-Komma mitteltönig", ES, DoubleArray(11) { -SYNT_COMMA / 4 }),
        Temperament(
            "Werckmeister III", C,
            (-PYTH_COMMA / 4).let { fromC(0 to it, 1 to it, 2 to it, 5 to it) }
        ),
        Temperament(
            "Kirnberger III", C,
            (-SYNT_COMMA / 4).let { fromC(0 to it, 1 to it, 2 to it, 3 to it, 6 to -SCHISMA) }
        ),
        // Six tempered fifths F-C-G-D-A-E-H, chain starting at F
        Temperament("Vallotti", 5, DoubleArray(11) { if (it < 6) -PYTH_COMMA / 6 else 0.0 }),
        Temperament("Young II", C, DoubleArray(11) { if (it < 6) -PYTH_COMMA / 6 else 0.0 }),
    )
}

private val NAMES = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "G♯", "A", "B", "H")

fun noteName(midi: Int): String = NAMES[Math.floorMod(midi, 12)]
fun noteOctave(midi: Int): Int = Math.floorDiv(midi, 12) - 1
