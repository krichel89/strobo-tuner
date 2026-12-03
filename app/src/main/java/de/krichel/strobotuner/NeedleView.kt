package de.krichel.strobotuner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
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

    // Needle state, in cents; it starts on the left stop.
    private var position = -STOP
    private var velocity = 0.0
    private var lastNanos = 0L

    init {
        contentDescription = "Zeigerinstrument, Abweichung in Cent"
    }

    override fun onDraw(canvas: Canvas) {
        val value = source()
        val live = !value.isNaN()
        move(if (live) value.coerceIn(-STOP, STOP) else -STOP)

        val r = min(width * 0.48f, height * 0.78f)
        val px = width / 2f
        val py = height / 2f + r * 0.46f

        // Brass frame and cream face
        box.set(px - r * 1.03f, py - r * 1.10f, px + r * 1.03f, py + r * 0.18f)
        fill(BRASS)
        canvas.drawRoundRect(box, r * 0.08f, r * 0.08f, paint)
        box.inset(r * 0.025f, r * 0.025f)
        fill(CREAM)
        canvas.drawRoundRect(box, r * 0.06f, r * 0.06f, paint)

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
        paint.typeface = Retro.FONT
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

        // Tapered needle with a soft shadow; paler while there is no signal
        val shadow = r * 0.018f
        fill(Color.argb(55, 0, 0, 0))
        drawNeedle(canvas, px + shadow, py + shadow, r)
        fill(if (live) RED else IDLE_RED)
        drawNeedle(canvas, px, py, r)

        fill(INK)
        canvas.drawCircle(px, py, r * 0.085f, paint)
        fill(BRASS)
        canvas.drawCircle(px, py, r * 0.03f, paint)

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
        val CREAM = Retro.CREAM
        val INK = Retro.INK
        val BRASS = Retro.BRASS
        val RED = Color.rgb(190, 30, 20)
        val IDLE_RED = Color.rgb(200, 150, 130)
        val GREEN = Color.rgb(70, 160, 75)
    }
}
