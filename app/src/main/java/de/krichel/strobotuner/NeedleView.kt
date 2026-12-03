package de.krichel.strobotuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Vintage meter: a needle on a 170 degree scale from -50 to +50 cents.
 * [source] returns the deviation in cents, NaN without a usable signal.
 */
class NeedleView(context: Context, private val source: () -> Double) : View(context) {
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
        contentDescription = "Zeigerinstrument, Abweichung in Cent"
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        // Leave room for the curve above and below the dial.
        radius = min(w * DIAL_WIDTH, h / (1 + 2 * BEND / DIAL_WIDTH))
        val depth = radius * BEND / DIAL_WIDTH
        base = h / 2f + radius / 2f
        halfDisc(face, w / 2f, base, radius, base)
        bend = shadeBend(w, h, depth)
    }

    /**
     * The case surface curving down to the dial, lit from above: it darkens
     * where it falls away from the light and brightens where it faces it, and
     * starts without any edge in the colour of the case.
     */
    private fun shadeBend(w: Int, h: Int, depth: Float): Bitmap {
        val pixels = IntArray(w * h)
        val surface = Color.red(Retro.BACKGROUND)
        val cx = w / 2f
        for (y in 0 until h) {
            val below = y + 0.5f - base
            for (x in 0 until w) {
                val dx = x + 0.5f - cx
                val centre = hypot(dx, below)
                val round = centre - radius
                // Distance outside the dial and the outward direction's y part
                val outRound = max(round, 0f)
                val outFlat = max(below, 0f)
                val distance =
                    if (round > 0 && below > 0) hypot(round, below) else max(round, below)
                if (distance >= depth || distance < -2) continue
                val sum = outRound + outFlat
                val ny = when {
                    sum > 0 -> (outRound * (if (centre > 0) below / centre else 0f) + outFlat) / sum
                    round > below -> below / centre
                    else -> 1f
                }
                val t = 1 - max(distance, 0f) / depth
                val grey = (surface - t * t * (OCCLUSION - LIGHT * ny)).toInt().coerceIn(0, 255)
                pixels[y * w + x] = Color.rgb(grey, grey, grey)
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
        // Needle and hub stay inside the window.
        canvas.save()
        canvas.clipPath(face)
        val shadow = r * 0.018f
        fill(Color.argb(55, 0, 0, 0))
        drawNeedle(canvas, px + shadow, py + shadow, r)
        fill(if (live) RED else IDLE_RED)
        drawNeedle(canvas, px, py, r)

        fill(INK)
        canvas.drawCircle(px, py, r * 0.085f, paint)
        fill(BRASS)
        canvas.drawCircle(px, py, r * 0.03f, paint)
        canvas.restore()

        if (isShown) postInvalidateOnAnimation()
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
        const val STOP = 50.0
        const val STIFFNESS = 70.0
        const val DAMPING = 13.0
        const val BASE_HALF_WIDTH = 0.038f
        const val TIP_HALF_WIDTH = 0.005f
        /** Dial radius and width of the curve, as parts of the view width. */
        const val DIAL_WIDTH = 0.458f
        const val BEND = 0.042f
        const val OCCLUSION = 45f
        const val LIGHT = 80f
        val FACE = Retro.FACE
        val INK = Retro.INK
        val BRASS = Retro.BRASS
        val RED = Color.rgb(190, 30, 20)
        val IDLE_RED = Color.rgb(200, 150, 130)
        val GREEN = Color.rgb(70, 160, 75)
    }
}
