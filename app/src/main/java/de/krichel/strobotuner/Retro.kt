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

/** Shared look of the vintage instrument: cream, brass and ink. */
object Retro {
    val CREAM = Color.rgb(244, 232, 200)
    val CREAM_DARK = Color.rgb(214, 196, 154)
    val INK = Color.rgb(30, 22, 14)
    val BRASS = Color.rgb(176, 141, 72)
    private val BRASS_DARK = Color.rgb(94, 72, 34)
    val FONT: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)

    /** A raised key with brass rim; it sinks while pressed or selected. */
    fun key(context: Context): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), keyShape(context, down = true))
        addState(intArrayOf(android.R.attr.state_selected), keyShape(context, down = true))
        addState(intArrayOf(), keyShape(context, down = false))
    }

    private fun keyShape(context: Context, down: Boolean): Drawable {
        val dp = context.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val base = GradientDrawable().apply {
            setColor(BRASS_DARK)
            cornerRadius = 10 * dp
        }
        val colors = if (down) intArrayOf(CREAM_DARK, CREAM_DARK) else intArrayOf(CREAM, CREAM_DARK)
        val face = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = 10 * dp
            setStroke(px(3), BRASS)
        }
        return LayerDrawable(arrayOf<Drawable>(base, face)).apply {
            val gap = px(4)
            val depth = px(4)
            setLayerInset(0, gap, gap + depth, gap, gap)
            setLayerInset(1, gap, gap + if (down) depth else 0, gap, gap + if (down) 0 else depth)
        }
    }

    /** Lettering for keys and list entries. */
    fun engrave(view: TextView) {
        view.typeface = FONT
        view.textSize = 18f
        view.setTextColor(INK)
        view.gravity = Gravity.CENTER
    }

    /** Spinner entries in the same style. */
    class Choices(context: Context, items: List<String>) :
        ArrayAdapter<String>(context, android.R.layout.simple_spinner_dropdown_item, items) {

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            styled(super.getView(position, convertView, parent)).apply {
                text = "${getItem(position)}  ▾"
            }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
            styled(super.getDropDownView(position, convertView, parent)).apply {
                setBackgroundColor(CREAM)
            }

        private fun styled(view: View) = (view as TextView).also { engrave(it) }
    }
}
