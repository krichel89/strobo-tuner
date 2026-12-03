package de.krichel.strobotuner

import android.content.Context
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

/** Shared look: light grey case, white dial, black keys, Century lettering. */
object Retro {
    val BACKGROUND = Color.rgb(212, 212, 212)
    val FACE = Color.WHITE
    val INK = Color.rgb(20, 20, 20)
    val BRASS = Color.rgb(176, 141, 72)
    val KEY = Color.rgb(16, 16, 16)
    private val KEY_TOP = Color.rgb(48, 48, 48)
    private val KEY_RIM = Color.rgb(70, 70, 70)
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
        val base = GradientDrawable().apply {
            setColor(KEY_SHADOW)
            cornerRadius = 10 * dp
        }
        val colors = if (down) intArrayOf(KEY, KEY) else intArrayOf(KEY_TOP, KEY)
        val face = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = 10 * dp
            setStroke(px(2), KEY_RIM)
        }
        return LayerDrawable(arrayOf<Drawable>(base, face)).apply {
            val gap = px(4)
            val depth = px(4)
            setLayerInset(0, gap, gap + depth, gap, gap)
            setLayerInset(1, gap, gap + if (down) depth else 0, gap, gap + if (down) 0 else depth)
        }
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
