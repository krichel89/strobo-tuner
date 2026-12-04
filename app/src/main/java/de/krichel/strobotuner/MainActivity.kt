package de.krichel.strobotuner

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val MUTED = Color.rgb(95, 95, 95)
private val IN_TUNE = Color.rgb(20, 115, 50)

class MainActivity : Activity(), Choreographer.FrameCallback {
    private lateinit var capture: Capture
    private val tone = TonePlayer()
    private var settings = Settings()
    private var currentMidi = 69
    private var toneOn = false
    private var resumed = false
    private var asked = false
    private var frame = 0

    private lateinit var note: TextView
    private lateinit var deviation: TextView
    private lateinit var info: TextView
    private lateinit var a4Label: TextView
    private lateinit var autoButton: Button
    private lateinit var toneButton: Button
    private lateinit var dial: DialView
    private lateinit var strobeButton: Button

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        capture = Capture(applicationContext)
        Retro.load(this)

        val saved = prefs.getString("temperament", null)
        val played = prefs.getString("instrument", null)
        settings = Settings(
            a4 = prefs.getInt("a4_tenths", 4400).coerceIn(3800, 4800) / 10.0,
            temperament = Temperaments.all.firstOrNull { it.label == saved } ?: Temperaments.all[0],
            instrument = Instruments.all.firstOrNull { it.label == played } ?: Instruments.all[0],
        )
        currentMidi = settings.instrument.snap(currentMidi)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Retro.enamel()
        }
        root.setOnApplyWindowInsetsListener { view, insets -> applyInsets(view, insets) }

        note = engraved(64f)
        deviation = engraved(24f)
        info = engraved(16f)
        root.addView(note)
        root.addView(deviation)
        root.addView(info)
        // The dial may reach further to the sides than the keys.
        root.clipToPadding = false
        root.addView(
            DialView(this, { needleValue() }, { strobeReading() }).also { dial = it },
            LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                val reach = (12 * resources.displayMetrics.density).roundToInt()
                setMargins(-reach, 0, -reach, 0)
            }
        )

        autoButton = button("Auto") {
            update(settings.copy(locked = if (settings.locked == null) currentMidi else null))
        }
        root.addView(row(button("◀") { step(-1) }, autoButton, button("▶") { step(1) }))

        a4Label = engraved(18f)
        val lower = button("A –") { changeA4(-10) }
        val raise = button("A +") { changeA4(10) }
        lower.setOnLongClickListener { changeA4(-1); true }
        raise.setOnLongClickListener { changeA4(1); true }
        root.addView(row(lower, a4Label, raise))

        toneButton = button("Referenzton ein") { setTone(!toneOn) }
        root.addView(row(instrumentSpinner(), temperamentSpinner()))
        strobeButton = button("Stroboskop") { showStrobe(!dial.strobe) }
        strobeButton.textSize = 16f
        toneButton.textSize = 16f
        showStrobe(prefs.getBoolean("strobe", false))
        root.addView(row(strobeButton, toneButton))

        val version = packageManager.getPackageInfo(packageName, 0).versionName
        root.addView(label(12f).apply {
            text = "Version $version"
            setTextColor(MUTED)
        })

        setContentView(root)
        update(settings)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (hasMicrophone()) {
            startCapture()
        } else if (!asked) {
            asked = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onPause() {
        resumed = false
        Choreographer.getInstance().removeFrameCallback(this)
        setTone(false)
        capture.stop()
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (resumed && hasMicrophone()) startCapture()
    }

    /** Refreshes the text about ten times per second; the needle redraws itself. */
    override fun doFrame(frameTimeNanos: Long) {
        if (frame++ % 6 == 0) showReading()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun showReading() {
        val reading = capture.latest
        if (!toneOn && reading != null) currentMidi = reading.midi
        val midi = settings.locked ?: currentMidi
        val target = settings.temperament.frequency(midi, settings.a4)
        note.text = "${noteName(midi)}${noteOctave(midi)}"
        info.text = when {
            !hasMicrophone() -> "Mikrofonberechtigung fehlt (App-Einstellungen)"
            else -> String.format(Locale.GERMANY, "Soll %.2f Hz", target)
        }
        val value = reading?.cents ?: Double.NaN
        if (toneOn || value.isNaN() || reading?.midi != midi) {
            deviation.text = "– Cent"
            deviation.setTextColor(MUTED)
        } else {
            val rounded = (value * 10).roundToInt() / 10.0
            deviation.text = String.format(Locale.GERMANY, "%+.1f Cent", rounded)
            deviation.setTextColor(if (abs(rounded) <= 1.0) IN_TUNE else Retro.INK)
        }
    }

    private fun showStrobe(on: Boolean) {
        dial.strobe = on
        // The key names the display it switches to.
        strobeButton.text = if (on) "Zeiger" else "Stroboskop"
        prefs.edit().putBoolean("strobe", on).apply()
    }

    private fun strobeReading(): Reading? {
        val reading = capture.latest ?: return null
        val locked = settings.locked
        return if (toneOn || (locked != null && reading.midi != locked)) null else reading
    }

    /** NaN while the tone plays, without signal, or until a new note is measured. */
    private fun needleValue(): Double {
        val reading = capture.latest ?: return Double.NaN
        val locked = settings.locked
        return if (toneOn || (locked != null && reading.midi != locked)) Double.NaN else reading.cents
    }

    private fun update(next: Settings) {
        settings = next
        capture.settings = next
        currentMidi = next.locked ?: next.instrument.snap(currentMidi)
        tone.frequency = next.temperament.frequency(currentMidi, next.a4)
        autoButton.text = if (next.locked == null) "Auto" else "Fest"
        a4Label.text = String.format(Locale.GERMANY, "A4 = %.1f Hz", next.a4)
        prefs.edit()
            .putInt("a4_tenths", (next.a4 * 10).roundToInt())
            .putString("temperament", next.temperament.label)
            .putString("instrument", next.instrument.label)
            .apply()
        showReading()
    }

    private fun step(delta: Int) {
        val midi = settings.instrument.step(settings.locked ?: currentMidi, delta)
        update(settings.copy(locked = midi))
    }

    private fun changeA4(tenths: Int) {
        val next = ((settings.a4 * 10).roundToInt() + tenths).coerceIn(3800, 4800)
        update(settings.copy(a4 = next / 10.0))
    }

    /** The microphone pauses while the tone plays, so the app does not hear itself. */
    private fun setTone(on: Boolean) {
        if (on == toneOn) return
        toneOn = on
        if (on) {
            capture.stop()
            tone.frequency = settings.temperament.frequency(settings.locked ?: currentMidi, settings.a4)
            tone.start()
        } else {
            tone.stop()
            if (resumed && hasMicrophone()) startCapture()
        }
        toneButton.text = if (on) "Referenzton aus" else "Referenzton ein"
        toneButton.isSelected = on
    }

    private fun startCapture() {
        if (!toneOn && !capture.start()) info.text = "Mikrofon nicht verfügbar"
    }

    private fun hasMicrophone() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun temperamentSpinner() = chooser(
        Temperaments.all.map { it.label }, Temperaments.all.indexOf(settings.temperament)
    ) { update(settings.copy(temperament = Temperaments.all[it])) }

    /** A new instrument returns to automatic detection. */
    private fun instrumentSpinner() = chooser(
        Instruments.all.map { it.label }, Instruments.all.indexOf(settings.instrument)
    ) {
        val chosen = Instruments.all[it]
        // The spinner also reports its initial selection.
        if (chosen != settings.instrument) update(settings.copy(instrument = chosen, locked = null))
    }

    private fun chooser(items: List<String>, selected: Int, choose: (Int) -> Unit) = Spinner(this).apply {
        adapter = Retro.Choices(this@MainActivity, items)
        background = Retro.key(this@MainActivity)
        setPopupBackgroundDrawable(ColorDrawable(Retro.KEY))
        gravity = Gravity.CENTER
        // The list is wider than the key, so long names stay readable.
        dropDownWidth = (260 * resources.displayMetrics.density).roundToInt()
        setPadding(0, 0, 0, 0)
        minimumHeight = keyHeight()
        setSelection(selected)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                choose(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun label(size: Float) = TextView(this).apply {
        textSize = size
        Retro.letter(this, Retro.INK)
    }

    /** Readout in the instrument's lettering. */
    private fun engraved(size: Float) = label(size).apply { Retro.letter(this, Retro.INK) }

    private fun button(title: String, action: () -> Unit) = Button(this).apply {
        text = title
        isAllCaps = false
        Retro.engrave(this)
        background = Retro.key(this@MainActivity)
        stateListAnimator = null
        val side = (12 * resources.displayMetrics.density).toInt()
        setPadding(side, 0, side, 0)
        minHeight = keyHeight()
        minimumHeight = keyHeight()
        setOnClickListener { action() }
    }

    private fun keyHeight() = (62 * resources.displayMetrics.density).roundToInt()

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        for (v in views) addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    @Suppress("DEPRECATION")
    private fun applyInsets(view: View, insets: WindowInsets): WindowInsets {
        val pad = (12 * resources.displayMetrics.density).toInt()
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
        } else {
            view.setPadding(
                insets.systemWindowInsetLeft + pad, insets.systemWindowInsetTop + pad,
                insets.systemWindowInsetRight + pad, insets.systemWindowInsetBottom + pad
            )
        }
        return insets
    }
}
