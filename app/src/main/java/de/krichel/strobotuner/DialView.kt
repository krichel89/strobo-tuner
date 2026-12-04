package de.krichel.strobotuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The half-round dial, showing either of two instruments:
 *
 * A needle on a 170 degree scale from -50 to +50 cents; [source] returns the
 * deviation in cents, NaN without a usable signal.
 *
 * A strobe of striped discs, one per partial of [strobeSource], the inner one for
 * the fundamental. Clockwise = sharp, counter-clockwise = flat, still = in tune.
 */
class DialView(
    context: Context,
    private val source: () -> Double,
    private val strobeSource: () -> Reading?,
) : View(context) {
    var strobe = false
        set(value) {
            field = value
            contentDescription =
                if (value) "Stroboskopanzeige" else "Zeigerinstrument, Abweichung in Cent"
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val needle = Path()
    private val face = Path()
    private val cut = Path()
    private var bend: Bitmap? = null
    // Half-round dial: [radius] and [base], its flat lower edge.
    private var radius = 0f
    private var base = 0f

    // Needle state, in cents; it starts on the left stop.
    private var position = -STOP
    private var velocity = 0.0
    private var lastNanos = 0L

    init {
        strobe = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        // Leave room for the curve above and below the dial.
        radius = min(w * DIAL_WIDTH, h / (1 + 2 * BEND / DIAL_WIDTH))
        val depth = radius * BEND / DIAL_WIDTH
        base = h / 2f + radius / 2f
        // The dial is a half ring: a half-round cover of the case hides the pivot.
        halfDisc(face, w / 2f, base, radius, base)
        cut.rewind()
        cut.addCircle(w / 2f, base, radius * COVER, Path.Direction.CW)
        face.op(cut, Path.Op.DIFFERENCE)
        bend = shadeBend(w, h, depth)
    }

    /**
     * The case surface curving down to the dial, lit from above: it darkens
     * where it falls away from the light and brightens where it faces it, and
     * starts without any edge in the colour of the case.
     */
    private fun shadeBend(w: Int, h: Int, depth: Float): Bitmap {
        val pixels = IntArray(w * h)
        val cx = w / 2f
        val inner = radius * COVER
        for (y in 0 until h) {
            val below = y + 0.5f - base
            for (x in 0 until w) {
                val dx = x + 0.5f - cx
                val centre = hypot(dx, below)
                // Distance from the dial and the y part of the direction away from it
                val distance: Float
                val ny: Float
                if (below > 0) {
                    distance = hypot(maxOf(inner - abs(dx), abs(dx) - radius, 0f), below)
                    ny = below / distance
                } else {
                    val outer = centre - radius
                    val covered = inner - centre
                    distance = maxOf(outer, covered, below)
                    ny = when (distance) {
                        outer -> below / centre
                        covered -> if (centre > 0) -below / centre else 0f
                        else -> 1f
                    }
                }
                if (distance >= depth || distance < -2) continue
                val t = 1 - max(distance, 0f) / depth
                // Shade and glint lie over the enamel, whatever its tone there.
                val glint = (t - 0.5f) / 0.14f
                val change = -t * t * (OCCLUSION - LIGHT * ny) +
                    GLINT * exp(-glint * glint) * (0.35f + 0.65f * maxOf(ny, 0f))
                pixels[y * w + x] =
                    if (change < 0) Color.argb(min((-change).toInt(), 255), 0, 0, 0)
                    else Color.argb(min((change * 14).toInt(), 255), 255, 255, 255)
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    override fun onDraw(canvas: Canvas) {
        val value = source()
        val live = !value.isNaN()
        move(if (live) value.coerceIn(-STOP, STOP) else -STOP)

        val px = width / 2f
        val r = radius * 0.945f
        val py = base - radius * 0.045f

        // Flat white dial at the bottom of the curved surface
        bend?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        fill(FACE)
        canvas.drawPath(face, paint)

        if (strobe) {
            drawStrobe(canvas, px)
        } else {
            drawMeter(canvas, px, py, r, live)
        }

        if (isShown) postInvalidateOnAnimation()
    }

    /** The discs lie one around the other; the fundamental's is the widest. */
    private fun drawStrobe(canvas: Canvas, px: Float) {
        val reading = strobeSource()
        canvas.save()
        canvas.clipPath(face)
        var edge = radius * (COVER + 0.025f)
        val unit = (radius * 0.925f - edge) / DISC_WIDTHS.sum()
        for ((i, harmonic) in HARMONICS.withIndex()) {
            val width = unit * DISC_WIDTHS[i]
            val ring = edge + width / 2
            val segments = SEGMENTS * harmonic
            val pitch = 360f / segments
            // Beyond about half a segment per frame the pattern would seem to run
            // backwards, so fade it out like a real strobe blurs.
            val speed = abs(reading?.drift?.get(i) ?: 0.0)
            val sharpness = (1.0 - (speed - 12.0) / 14.0).coerceIn(0.0, 1.0)
            val level = reading?.level?.get(i) ?: 0.0
            val lit = if (level > 0) (0.65 + 0.35 * level) * sharpness else 0.0
            // The inner disc is printed deepest.
            val full = if (i == 0) 255 else OUTER_INK
            val turn = ((reading?.phase?.get(i) ?: 0.0) * pitch).toFloat()

            stroke(Color.argb((IDLE_STRIPE + (full - IDLE_STRIPE) * lit).toInt(), 20, 20, 20),
                width - radius * 0.022f)
            arc(px, base, ring)
            for (n in 0 until segments) {
                canvas.drawArc(box, turn + n * pitch - 90f, pitch / 2, false, paint)
            }
            edge += width
            groove(canvas, px, edge)
        }
        groove(canvas, px, radius * (COVER + 0.025f))

        // Fixed index mark at twelve o'clock
        stroke(INK, radius * 0.014f)
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(px, base - radius * 0.985f, px, base - radius * 0.935f, paint)
        paint.strokeCap = Paint.Cap.BUTT
        canvas.restore()
    }

    /** The gap between two discs: a soft shadow with a bright lip outside it. */
    private fun groove(canvas: Canvas, px: Float, at: Float) {
        stroke(Color.argb(35, 0, 0, 0), radius * 0.016f)
        arc(px, base, at)
        canvas.drawArc(box, 180f, 180f, false, paint)
        stroke(Color.argb(110, 0, 0, 0), radius * 0.004f)
        canvas.drawArc(box, 180f, 180f, false, paint)
        stroke(Color.WHITE, radius * 0.004f)
        arc(px, base, at + radius * 0.006f)
        canvas.drawArc(box, 180f, 180f, false, paint)
    }

    private fun drawMeter(canvas: Canvas, px: Float, py: Float, r: Float, live: Boolean) {
        // In-tune zone (±1 cent) and the scale arc
        stroke(GREEN, r * 0.10f)
        arc(px, py, r * 0.91f)
        canvas.drawArc(box, 270f - degrees(1.0), 2 * degrees(1.0), false, paint)
        stroke(INK, r * 0.008f)
        arc(px, py, r * 0.86f)
        canvas.drawArc(box, 270f - SPAN / 2, SPAN, false, paint)

        for (cent in -50..50 step 2) {
            val major = cent % 10 == 0
            stroke(INK, r * if (major) 0.014f else 0.006f)
            radial(canvas, px, py, cent.toDouble(), r * 0.86f, r * if (major) 0.96f else 0.92f)
        }

        fill(INK)
        paint.typeface = Retro.font
        paint.fontFeatureSettings = "lnum"
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = r * 0.085f
        for (cent in -50..50 step 10) {
            val a = Math.toRadians(degrees(cent.toDouble()).toDouble())
            val label = if (cent > 0) "+$cent" else "$cent"
            canvas.drawText(
                label,
                px + (r * 0.75f * sin(a)).toFloat(),
                py - (r * 0.75f * cos(a)).toFloat() + paint.textSize * 0.35f,
                paint
            )
        }
        paint.textSize = r * 0.10f
        canvas.drawText("CENT", px, py - r * 0.40f, paint)
        paint.textSize = r * 0.18f
        canvas.drawText("♭", px - r * 0.45f, py - r * 0.20f, paint)
        canvas.drawText("♯", px + r * 0.45f, py - r * 0.20f, paint)

        // Tapered needle with a soft shadow; paler while there is no signal.
        // The needle stays inside the window, its pivot under the cover.
        canvas.save()
        canvas.clipPath(face)
        val shadow = r * 0.018f
        fill(Color.argb(55, 0, 0, 0))
        drawNeedle(canvas, px + shadow, py + shadow, r)
        fill(if (live) RED else IDLE_RED)
        drawNeedle(canvas, px, py, r)

        canvas.restore()
    }

    /** Damped spring, so the needle swings like a moving-coil instrument. */
    private fun move(target: Double) {
        val now = System.nanoTime()
        var remaining = if (lastNanos == 0L) 0.0 else min((now - lastNanos) / 1e9, 0.1)
        lastNanos = now
        while (remaining > 0) {
            val dt = min(remaining, 0.005)
            velocity += (STIFFNESS * (target - position) - DAMPING * velocity) * dt
            position += velocity * dt
            remaining -= dt
        }
        if (position < -STOP || position > STOP) {
            position = position.coerceIn(-STOP, STOP)
            velocity = 0.0
        }
    }

    /** Upper half of a circle around ([px], [cy]), cut off below [bottom]. */
    private fun halfDisc(path: Path, px: Float, cy: Float, radius: Float, bottom: Float) {
        path.rewind()
        path.addCircle(px, cy, radius, Path.Direction.CW)
        cut.rewind()
        cut.addRect(px - radius, cy - radius, px + radius, bottom, Path.Direction.CW)
        path.op(cut, Path.Op.INTERSECT)
    }

    /** Wide at the pivot, narrow at the tip. */
    private fun drawNeedle(canvas: Canvas, px: Float, py: Float, r: Float) {
        val a = Math.toRadians(degrees(position).toDouble())
        val s = sin(a).toFloat()
        val c = cos(a).toFloat()
        val base = r * BASE_HALF_WIDTH
        val tip = r * TIP_HALF_WIDTH
        val tx = px + r * 0.95f * s
        val ty = py - r * 0.95f * c
        needle.rewind()
        needle.moveTo(px - base * c, py - base * s)
        needle.lineTo(tx - tip * c, ty - tip * s)
        needle.lineTo(tx + tip * c, ty + tip * s)
        needle.lineTo(px + base * c, py + base * s)
        needle.close()
        canvas.drawPath(needle, paint)
    }

    private fun degrees(cent: Double) = (cent / 50.0 * (SPAN / 2)).toFloat()

    private fun radial(canvas: Canvas, px: Float, py: Float, cent: Double, from: Float, to: Float) {
        val a = Math.toRadians(degrees(cent).toDouble())
        val s = sin(a).toFloat()
        val c = cos(a).toFloat()
        canvas.drawLine(px + from * s, py - from * c, px + to * s, py - to * c, paint)
    }

    private fun arc(px: Float, py: Float, radius: Float) =
        box.set(px - radius, py - radius, px + radius, py + radius)

    private fun fill(color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    private fun stroke(color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = width
    }

    private companion object {
        const val SPAN = 170f
        /** Stripes per full turn on the disc of the fundamental. */
        const val SEGMENTS = 8
        const val IDLE_STRIPE = 28
        const val OUTER_INK = 215
        /** Relative widths of the discs, inner first. */
        val DISC_WIDTHS = floatArrayOf(2.0f, 1.1f, 0.95f, 0.85f)
        const val STOP = 50.0
        const val STIFFNESS = 70.0
        const val DAMPING = 13.0
        const val BASE_HALF_WIDTH = 0.038f
        const val TIP_HALF_WIDTH = 0.005f
        /** Dial radius and width of the curve, as parts of the view width. */
        const val DIAL_WIDTH = 0.468f
        const val BEND = 0.024f
        const val COVER = 0.30f
        const val OCCLUSION = 31f
        const val LIGHT = 19f
        const val GLINT = 15f
        val FACE = Retro.FACE
        val INK = Retro.INK
        val RED = Color.rgb(190, 30, 20)
        val IDLE_RED = Color.rgb(200, 150, 130)
        val GREEN = Color.rgb(70, 160, 75)
    }
}
