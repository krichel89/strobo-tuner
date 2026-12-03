package de.krichel.strobotuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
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
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Shared look: white enamel case, white dial, black keys, Century lettering. */
object Retro {
    val BACKGROUND = Color.rgb(237, 238, 234)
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
        val face = MelamineKey(dp)
        return LayerDrawable(arrayOf<Drawable>(shadow, face)).apply {
            val gap = px(4)
            val depth = px(4)
            setLayerInset(0, gap, gap + depth, gap, gap)
            setLayerInset(1, gap, gap + if (down) depth else 0, gap, gap + if (down) 0 else depth)
        }
    }

    private const val CORNER = 7f
    private const val EDGE = 3.5f
    private const val DISH = 3.2f
    private const val RIM = 4f

    /**
     * Key of glossy black melamine with a tight rounded edge and a shallow dish
     * in the middle. Its shine is the mirror image of a light from above.
     */
    private class MelamineKey(private val dp: Float) : Drawable() {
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
            val radius = min(CORNER * dp, min(w, h) / 2f)
            val edge = EDGE * dp

            // Signed distance to the rounded rectangle, negative inside.
            fun distance(x: Float, y: Float): Float {
                val qx = abs(x - w / 2f) - (w / 2f - radius)
                val qy = abs(y - h / 2f) - (h / 2f - radius)
                return hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - radius
            }

            // Height of the surface: rounded edge minus the dish.
            fun height(x: Float, y: Float): Float {
                val inside = (-distance(x, y)).coerceIn(0f, edge)
                var z = sqrt(edge * edge - (edge - inside) * (edge - inside)) - edge
                val u = (x - w / 2f) / (w / 2f - RIM * dp)
                val v = (y - h / 2f) / (h / 2f - RIM * dp)
                val s = u * u + v * v
                if (s < 1) z -= DISH * dp * (1 - s) * (1 - s)
                return z
            }

            for (y in 0 until h) {
                for (x in 0 until w) {
                    val px = x + 0.5f
                    val py = y + 0.5f
                    val cover = (0.5f - distance(px, py)).coerceIn(0f, 1f)
                    if (cover == 0f) continue
                    val sx = height(px + 0.5f, py) - height(px - 0.5f, py)
                    val sy = height(px, py + 0.5f) - height(px, py - 0.5f)
                    val nz = 1 / sqrt(sx * sx + sy * sy + 1)
                    // How far up the mirrored line of sight points.
                    val up = 2 * nz * nz * sy
                    val window = (up - 0.62f) / 0.28f
                    val table = (up + 0.7f) / 0.25f
                    val grey = (12 + 22 * nz + 30 * max(up, 0f) +
                        88 * exp(-window * window) + 28 * exp(-table * table))
                        .toInt().coerceIn(0, 255)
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

    /** White enamel: smooth, with soft reflections running across it. */
    fun enamel(): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

        override fun onBoundsChange(bounds: Rect) {
            paint.shader = LinearGradient(
                0f, 0f, bounds.width() * 0.9f, bounds.height().toFloat(),
                intArrayOf(
                    BACKGROUND, Color.rgb(252, 253, 250), BACKGROUND,
                    BACKGROUND, Color.rgb(246, 247, 243), Color.rgb(226, 228, 223)
                ),
                floatArrayOf(0f, 0.17f, 0.34f, 0.60f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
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
