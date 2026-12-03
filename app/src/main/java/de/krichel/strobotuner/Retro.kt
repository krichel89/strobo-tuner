package de.krichel.strobotuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Shared look: white case and dial, black keys, Century lettering. */
object Retro {
    val BACKGROUND = Color.WHITE
    val FACE = Color.WHITE
    val INK = Color.rgb(20, 20, 20)
    val KEY = Color.rgb(16, 16, 16)
    private val KEY_SHADOW = Color.rgb(120, 120, 120)

    /** C059, URW's Century Schoolbook design; call [load] before using it. */
    lateinit var font: Typeface
        private set

    fun load(context: Context) {
        font = Typeface.createFromAsset(context.assets, "fonts/c059_bold.otf")
    }

    /** A raised black key; it sinks while pressed or selected. */
    fun key(context: Context): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), keyShape(context, down = true))
        addState(intArrayOf(android.R.attr.state_selected), keyShape(context, down = true))
        addState(intArrayOf(), keyShape(context, down = false))
    }

    private fun keyShape(context: Context, down: Boolean): Drawable {
        val dp = context.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val shadow = GradientDrawable().apply {
            setColor(KEY_SHADOW)
            cornerRadius = CORNER * dp
        }
        val face = DomedKey(CORNER * dp, BEVEL * dp)
        return LayerDrawable(arrayOf<Drawable>(shadow, face)).apply {
            val gap = px(4)
            val depth = px(4)
            setLayerInset(0, gap, gap + depth, gap, gap)
            setLayerInset(1, gap, gap + if (down) depth else 0, gap, gap + if (down) 0 else depth)
        }
    }

    private const val CORNER = 12f
    private const val BEVEL = 14f
    private const val TOP = 52f
    private const val FALL = 42f
    private const val LIGHT = 90f

    /**
     * Key face that curves down towards all its edges, lit from above: the upper
     * edge catches the light, the sides and the lower edge turn dark.
     */
    private class DomedKey(private val corner: Float, private val bevel: Float) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var image: Bitmap? = null

        override fun onBoundsChange(bounds: Rect) {
            image = null
        }

        override fun draw(canvas: Canvas) {
            val area = bounds
            if (area.isEmpty) return
            val bitmap = image ?: shade(area.width(), area.height()).also { image = it }
            canvas.drawBitmap(bitmap, area.left.toFloat(), area.top.toFloat(), paint)
        }

        private fun shade(w: Int, h: Int): Bitmap {
            val pixels = IntArray(w * h)
            val radius = min(corner, min(w, h) / 2f)
            for (y in 0 until h) {
                val dy = y + 0.5f - h / 2f
                val qy = abs(dy) - (h / 2f - radius)
                for (x in 0 until w) {
                    val qx = abs(x + 0.5f - w / 2f) - (w / 2f - radius)
                    // Signed distance to the rounded rectangle, negative inside.
                    val round = hypot(max(qx, 0f), max(qy, 0f))
                    val distance = round + min(max(qx, qy), 0f) - radius
                    val cover = (0.5f - distance).coerceIn(0f, 1f)
                    if (cover == 0f) continue
                    // How much the nearest edge faces upwards, 0..1
                    val towardsY = when {
                        qx > 0 && qy > 0 -> qy / round
                        qy > qx -> 1f
                        else -> 0f
                    }
                    val up = if (dy < 0) towardsY else 0f
                    val t = (1 + distance / bevel).coerceIn(0f, 1f)
                    val grey = (TOP + t * t * (LIGHT * up - FALL)).toInt().coerceIn(0, 255)
                    pixels[y * w + x] = Color.argb((cover * 255).toInt(), grey, grey, grey)
                }
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Text in the instrument's lettering, with figures of equal height and width. */
    fun letter(view: TextView, color: Int) {
        view.typeface = font
        view.fontFeatureSettings = "lnum, tnum"
        view.setTextColor(color)
        view.gravity = Gravity.CENTER
    }

    /** Lettering for keys and list entries. */
    fun engrave(view: TextView) {
        letter(view, Color.WHITE)
        view.textSize = 18f
    }

    /** Spinner entries in the same style. */
    class Choices(context: Context, items: List<String>) :
        ArrayAdapter<String>(context, android.R.layout.simple_spinner_dropdown_item, items) {

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            styled(super.getView(position, convertView, parent)).apply {
                // Half-width key: smaller lettering, two lines if needed.
                text = "${getItem(position)} ▾"
                textSize = 16f
                isSingleLine = false
                maxLines = 2
                val side = (10 * resources.displayMetrics.density).toInt()
                setPadding(side, 0, side, 0)
            }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
            styled(super.getDropDownView(position, convertView, parent)).apply {
                setBackgroundColor(KEY)
            }

        private fun styled(view: View) = (view as TextView).also { engrave(it) }
    }
}
