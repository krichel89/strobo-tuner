package de.krichel.strobotuner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * Strobe disc: one ring per partial, inner = fundamental. Clockwise = sharp,
 * counter-clockwise = flat, standing still = in tune.
 */
class StrobeView(context: Context, private val source: () -> Reading?) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    init {
        contentDescription = "Stroboskop-Scheibe"
    }

    override fun onDraw(canvas: Canvas) {
        val reading = source()
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(cx, cy) * 0.97f
        val hub = radius * 0.24f
        val ringWidth = (radius - hub) / HARMONICS.size

        paint.style = Paint.Style.FILL
        paint.color = DISC
        canvas.drawCircle(cx, cy, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = ringWidth * 0.86f
        for ((i, harmonic) in HARMONICS.withIndex()) {
            val r = hub + ringWidth * (i + 0.5f)
            box.set(cx - r, cy - r, cx + r, cy + r)
            val segments = 4 * harmonic
            val pitch = 360f / segments
            val rotation = ((reading?.phase?.get(i) ?: 0.0) * pitch).toFloat()
            // Beyond about half a segment per frame the pattern would seem to run
            // backwards, so fade it out like a real strobe blurs.
            val speed = abs(reading?.drift?.get(i) ?: 0.0)
            val sharpness = (1.0 - (speed - 12.0) / 14.0).coerceIn(0.0, 1.0)
            val level = reading?.level?.get(i) ?: 0.0
            // Any ring with a signal is clearly lit; empty rings stay faint.
            val lit = if (level > 0) (0.6 + 0.4 * level) * sharpness else 0.0
            val alpha = (IDLE + (255 - IDLE) * lit).toInt()
            paint.color = Color.argb(alpha, 255, 196, 0)
            for (s in 0 until segments) {
                canvas.drawArc(box, rotation + s * pitch - 90f, pitch / 2, false, paint)
            }
        }

        // Fixed index mark at twelve o'clock
        paint.strokeWidth = radius * 0.012f
        paint.color = Color.WHITE
        canvas.drawLine(cx, cy - radius, cx, cy - hub, paint)

        if (isShown) postInvalidateOnAnimation()
    }

    private companion object {
        val DISC = Color.rgb(10, 12, 15)
        const val IDLE = 28
    }
}
