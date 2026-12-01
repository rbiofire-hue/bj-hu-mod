package com.andrerinas.openheadunit.view

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.DrawableCompat
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.utils.CarSignal
import kotlin.math.abs

/**
 * BJ30E climate strip at the right edge of the Android Auto screen, in the space the right inset leaves free.
 * Laid out like rr's mock-up: gear row and speed on top; below, two pages (temperature, fan and power;
 * A/C, AUTO, MAX) that change with a swipe or the dots. A double-tap on the top opens the full panel.
 * Everything reads the car once a second; the car's own panel stays in charge as well.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ClimateStrip private constructor(context: Context, private val hvac: IBinder) : LinearLayout(context) {

    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    /** Each view that shows car state registers how to redraw itself here. */
    private val updaters = mutableListOf<() -> Unit>()
    private val pages = mutableListOf<View>()
    private val dots = LinearLayout(context).apply { gravity = Gravity.CENTER }
    private var page = 0
    private lateinit var panel: View

    private val refresh = object : Runnable {
        override fun run() {
            update()
            main.postDelayed(this, REFRESH_MS)
        }
    }

    private val closePanel = Runnable { panel.visibility = GONE }

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.BLACK)

        addView(head(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(View(context).apply { setBackgroundColor(LINE) }, LayoutParams(LayoutParams.MATCH_PARENT, 1))
        val pager = Pager(context).apply {
            addView(page(stepper(temp = true), stepper(temp = false), switch("Power", R.drawable.ic_climate_power, AdayoHvac.ID_POWER, AdayoHvac.REQ_POWER, short = true)))
            addView(page(
                switch("A/C", R.drawable.ic_climate_ac, AdayoHvac.ID_AC, AdayoHvac.REQ_AC),
                switch("AUTO", R.drawable.ic_climate_auto, AdayoHvac.ID_AUTO, AdayoHvac.REQ_AUTO),
                switch("MAX", R.drawable.ic_climate_fan, AdayoHvac.ID_MAX, AdayoHvac.REQ_MAX),
            ))
        }
        for (i in 0 until pager.childCount) pages += pager.getChildAt(i)
        addView(pager, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        repeat(pages.size) { i ->
            dots.addView(FrameLayout(context).apply {
                addView(View(context), FrameLayout.LayoutParams(dp(6), dp(6), Gravity.CENTER))
                setOnClickListener { showPage(i) }
            }, LayoutParams(dp(26), LayoutParams.MATCH_PARENT))
        }
        addView(dots, LayoutParams(LayoutParams.MATCH_PARENT, dp(26)))
        showPage(0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh.run()
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(refresh)
        main.removeCallbacks(closePanel)
        super.onDetachedFromWindow()
    }

    private fun showPage(i: Int) {
        page = i.coerceIn(0, pages.size - 1)
        pages.forEachIndexed { n, v -> v.visibility = if (n == page) VISIBLE else GONE }
        for (n in 0 until dots.childCount) {
            val dot = (dots.getChildAt(n) as FrameLayout).getChildAt(0)
            dot.layoutParams = (dot.layoutParams as FrameLayout.LayoutParams).apply { width = dp(if (n == page) 14 else 6) }
            dot.background = rounded(if (n == page) TEXT else DOT, dp(3))
        }
    }

    private fun togglePanel() {
        main.removeCallbacks(closePanel)
        if (panel.visibility == VISIBLE) {
            panel.visibility = GONE
        } else {
            panel.visibility = VISIBLE
            update()
            main.postDelayed(closePanel, PANEL_CLOSE_MS)
        }
    }

    private fun update() = updaters.forEach { it() }

    // --- car calls ---

    private fun get(id: Int): Int? = AdayoHvac.get(hvac, id)

    private fun send(req: Int, value: Int) {
        AdayoHvac.send(hvac, req, value)
        main.postDelayed(::update, 300)
    }

    private fun climateOn() = get(AdayoHvac.ID_POWER) == 1

    private fun stepTemp(up: Boolean) {
        val raw = get(AdayoHvac.ID_TEMP_LEFT) ?: return
        if (raw <= 0) return // climate off: no temperature to step from
        send(AdayoHvac.REQ_TEMP_LEFT, AdayoHvac.tempStep(raw, up))
    }

    private fun stepFan(up: Boolean) {
        val raw = get(AdayoHvac.ID_FAN) ?: return
        send(AdayoHvac.REQ_FAN, AdayoHvac.fanStep(raw, up))
    }

    /** Temperature with a small °, as in the mock-up. */
    private fun tempText(): CharSequence {
        val t = get(AdayoHvac.ID_TEMP_LEFT)
        if (!climateOn() || t == null || t <= 0) return "--"
        return SpannableStringBuilder("$t").appendSpan("°", RelativeSizeSpan(0.55f))
    }

    /** Tinted blue below 22° and red above, as in the mock-up. */
    private fun tempColor(): Int {
        val t = get(AdayoHvac.ID_TEMP_LEFT) ?: return OFF
        if (!climateOn() || t <= 0) return OFF
        val f = ((t - 22) / 7f).coerceIn(-1f, 1f)
        return blend(TEXT, if (f < 0) COLD_TEMP else WARM_TEMP, abs(f))
    }

    private fun fanText(): String {
        if (get(AdayoHvac.ID_AUTO) == 1 && climateOn()) return "Auto"
        val level = get(AdayoHvac.ID_FAN)?.let(AdayoHvac::fanLevel) ?: return "--"
        return if (level == 0) "Off" else "$level"
    }

    // --- strip parts ---

    /** Gear row with the current gear lit, speed, and a double-tap that opens the full panel. */
    private fun head(): View {
        val gears = label(12f, bold = true).apply { letterSpacing = 0.04f }
        val speed = label(26f, bold = true)
        updaters += {
            val lit = when (CarSignal.gear) { 9 -> "P"; 8 -> "R"; 10 -> "N"; 11 -> "D"; else -> null }
            gears.text = SpannableStringBuilder().apply {
                listOf("P", "R", "N", "D").forEachIndexed { i, g ->
                    if (i > 0) append("  ")
                    appendSpan(g, ForegroundColorSpan(if (g == lit) TEXT else GEAR_OFF))
                }
            }
            speed.text = SpannableStringBuilder((CarSignal.speedKmh ?: 0).toString())
                .appendSpan(" km/h", RelativeSizeSpan(0.42f))
        }
        val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean { togglePanel(); return true }
        })
        return LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(9))
            addView(gears)
            addView(speed, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            setOnTouchListener { _, e -> taps.onTouchEvent(e) }
        }
    }

    private fun stepper(temp: Boolean): View {
        val value = label(22f)
        updaters += {
            value.text = if (temp) tempText() else fanText()
            value.setTextColor(if (temp) tempColor() else if (climateOn()) TEXT else OFF)
        }
        val step: (Boolean) -> Unit = if (temp) ::stepTemp else ::stepFan
        return LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(stepButton(R.drawable.ic_climate_plus) { step(true) }, LayoutParams(dp(76), dp(42)))
            if (!temp) value.setCompoundDrawables(icon(R.drawable.ic_climate_fan, OFF, 16), null, null, null)
            value.compoundDrawablePadding = dp(4)
            addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(3), 0, dp(3)) })
            addView(stepButton(R.drawable.ic_climate_minus) { step(false) }, LayoutParams(dp(76), dp(42)))
        }
    }

    private fun switch(name: String, @DrawableRes iconRes: Int, id: Int, req: Int, short: Boolean = false) = tile(name, iconRes, if (short) 40 else 58) {
        send(req, AdayoHvac.switchValue(get(id) != 1))
    }.also { v -> updaters += { mark(v, get(id) == 1, ACCENT) } }

    /** Each tap raises the level by one; after 3 it switches off. */
    private fun seat(name: String, id: Int, req: Int, color: Int) =
        tile(name, if (color == HEAT) R.drawable.ic_climate_seat_heat else R.drawable.ic_climate_seat_cool, 58) {
        val level = get(id) ?: return@tile
        send(req, AdayoHvac.seatValue((level + 1) % 4))
    }.also { v ->
        updaters += {
            val l = get(id) ?: 0
            v.text = if (l in 1..3) "$name\n" + "●".repeat(l) + "○".repeat(3 - l) else name
            mark(v, l in 1..3, color)
        }
    }

    // --- full panel ---

    private fun buildPanel(): View = object : LinearLayout(context) {
        // Any touch keeps the panel open a while longer.
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            main.removeCallbacks(closePanel)
            main.postDelayed(closePanel, PANEL_CLOSE_MS)
            return super.dispatchTouchEvent(ev)
        }
    }.apply {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true // touches here never reach Android Auto underneath
        background = GradientDrawable().apply {
            setColor(PANEL_BG)
            setStroke(1, EDGE)
            val r = dp(18).toFloat()
            cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        }
        setPadding(dp(22), dp(12), dp(22), dp(18))

        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label(18f, bold = true).apply { text = "Climate"; gravity = Gravity.START }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(stepButton(R.drawable.ic_climate_close) { togglePanel() }, LayoutParams(dp(44), dp(40)))
        })
        addView(LinearLayout(context).apply {
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(sliderRow("Temperature", AdayoHvac.TEMP_MAX - AdayoHvac.TEMP_MIN, ::tempText, ::stepTemp,
                    read = { get(AdayoHvac.ID_TEMP_LEFT)?.takeIf { it > 0 }?.let { it - AdayoHvac.TEMP_MIN } },
                    write = { send(AdayoHvac.REQ_TEMP_LEFT, it + AdayoHvac.TEMP_MIN) }), weighted())
                addView(sliderRow("Fan", AdayoHvac.FAN_MAX - 1, ::fanText, ::stepFan,
                    read = { get(AdayoHvac.ID_FAN)?.let(AdayoHvac::fanLevel) },
                    write = { send(AdayoHvac.REQ_FAN, it + 1) }), weighted())
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1.15f).apply { marginEnd = dp(24) })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(subhead("Switches"))
                addView(grid(3, listOf(
                    switch("A/C", R.drawable.ic_climate_ac, AdayoHvac.ID_AC, AdayoHvac.REQ_AC),
                    switch("AUTO", R.drawable.ic_climate_auto, AdayoHvac.ID_AUTO, AdayoHvac.REQ_AUTO),
                    switch("MAX", R.drawable.ic_climate_fan, AdayoHvac.ID_MAX, AdayoHvac.REQ_MAX),
                    switch("Power", R.drawable.ic_climate_power, AdayoHvac.ID_POWER, AdayoHvac.REQ_POWER),
                    switch("Defrost", R.drawable.ic_climate_defrost, AdayoHvac.ID_DEFROST, AdayoHvac.REQ_DEFROST),
                    switch("Ionizer", R.drawable.ic_climate_ion, AdayoHvac.ID_ION, AdayoHvac.REQ_ION),
                )), weighted())
                addView(subhead("Seats"))
                addView(grid(2, listOf(
                    seat("Driver heat", AdayoHvac.ID_SEAT_HEAT_LEFT, AdayoHvac.REQ_SEAT_HEAT_LEFT, HEAT),
                    seat("Driver cool", AdayoHvac.ID_SEAT_COOL_LEFT, AdayoHvac.REQ_SEAT_COOL_LEFT, COLD),
                    seat("Pass. heat", AdayoHvac.ID_SEAT_HEAT_RIGHT, AdayoHvac.REQ_SEAT_HEAT_RIGHT, HEAT),
                    seat("Pass. cool", AdayoHvac.ID_SEAT_COOL_RIGHT, AdayoHvac.REQ_SEAT_COOL_RIGHT, COLD),
                )), weighted())
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }, weighted())
    }

    /** Label and value, then − slider +; the car is told when the finger lifts, not on every move. */
    private fun sliderRow(
        name: String, max: Int, text: () -> CharSequence, step: (Boolean) -> Unit,
        read: () -> Int?, write: (Int) -> Unit,
    ): View {
        val value = label(20f, bold = true)
        var dragging = false
        val bar = SeekBar(context).apply {
            this.max = max
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar) { dragging = false; write(s.progress) }
            })
        }
        updaters += {
            value.text = text()
            if (!dragging) read()?.let { bar.progress = it }
            bar.isEnabled = climateOn()
        }
        return LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(label(13f).apply { this.text = name; setTextColor(OFF); gravity = Gravity.START })
                addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
            })
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(stepButton(R.drawable.ic_climate_minus) { step(false) }, LayoutParams(dp(52), dp(48)))
                addView(bar, LayoutParams(0, dp(48), 1f))
                addView(stepButton(R.drawable.ic_climate_plus) { step(true) }, LayoutParams(dp(52), dp(48)))
            })
        }
    }

    // --- small builders ---

    /** On: tinted fill and edge in [color]; off: the plain tile. */
    private fun mark(view: TextView, on: Boolean, color: Int) {
        val rgb = color and 0x00ffffff
        view.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(if (on) rgb or 0x1f000000 else TILE)
            setStroke(dp(1), if (on) rgb or 0x99000000.toInt() else EDGE)
        }
        view.setTextColor(if (on) color else OFF)
        view.compoundDrawables[1]?.let { DrawableCompat.setTint(it, if (on) color else OFF) }
    }

    /** A strip page: its parts spread evenly down the height, like justify-content: space-around. */
    private fun page(vararg views: View) = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(8), dp(6), dp(8), dp(6))
        addView(View(context), LayoutParams(1, 0, 1f))
        views.forEach { v ->
            addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(View(context), LayoutParams(1, 0, 1f))
        }
    }

    private fun label(size: Float, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(TEXT)
        includeFontPadding = false
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
    }

    /** A tile with a centred icon, like the mock-up's + and − buttons. */
    private fun stepButton(@DrawableRes iconRes: Int, onTap: () -> Unit) = label(20f).apply {
        setCompoundDrawables(icon(iconRes, TEXT, 20), null, null, null)
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(TILE); setStroke(dp(1), EDGE) }
        setOnClickListener { onTap() }
    }

    /** Icon over a label; [mark] colours both when it is on. */
    private fun tile(text: String, @DrawableRes iconRes: Int, minHeight: Int, onTap: () -> Unit) = label(12f, bold = true).apply {
        this.text = text
        minimumHeight = dp(minHeight)
        setCompoundDrawables(null, icon(iconRes, OFF, 20), null, null)
        compoundDrawablePadding = dp(4)
        setPadding(dp(4), dp(6), dp(4), dp(6))
        setOnClickListener { onTap() }
        mark(this, false, ACCENT)
    }

    private fun icon(@DrawableRes res: Int, color: Int, sizeDp: Int) =
        AppCompatResources.getDrawable(context, res)!!.mutate().let { d ->
            DrawableCompat.wrap(d).also { DrawableCompat.setTint(it, color); it.setBounds(0, 0, dp(sizeDp), dp(sizeDp)) }
        }

    private fun subhead(text: String) = label(12f).apply {
        this.text = text
        gravity = Gravity.START
        setTextColor(OFF)
        setPadding(0, dp(8), 0, dp(4))
    }

    /** Equal cells, [columns] per row (GridLayout weights need API 21; the app supports 16). */
    private fun grid(columns: Int, views: List<View>) = LinearLayout(context).apply {
        orientation = VERTICAL
        views.chunked(columns).forEach { cells ->
            addView(LinearLayout(context).apply {
                cells.forEach { addView(it, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
            }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    /** append(text, span, flags) needs API 21; the app supports 16. */
    private fun SpannableStringBuilder.appendSpan(text: CharSequence, span: Any): SpannableStringBuilder {
        val start = length
        append(text)
        setSpan(span, start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return this
    }

    private fun weighted() = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }

    private fun blend(from: Int, to: Int, f: Float): Int = Color.rgb(
        (Color.red(from) + (Color.red(to) - Color.red(from)) * f).toInt(),
        (Color.green(from) + (Color.green(to) - Color.green(from)) * f).toInt(),
        (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f).toInt(),
    )

    private fun dp(v: Int) = (v * density).toInt()

    /** Holds the pages and turns a sideways swipe over them, buttons included, into a page change. */
    private inner class Pager(context: Context) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX
                    if (abs(dx) > slop * 2 && abs(dx) > abs(ev.y - downY)) return true
                }
            }
            return false
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_UP) {
                val dx = ev.x - downX
                if (abs(dx) > slop * 2) showPage(if (dx < 0) page + 1 else page - 1)
            }
            return true
        }
    }

    companion object {
        /** Share of the screen width the strip takes, as in the mock-up. */
        private const val WIDTH_SHARE = 0.115f
        private const val PANEL_SHARE = 0.5f
        private const val REFRESH_MS = 1000L
        private const val PANEL_CLOSE_MS = 8000L
        // Mock-up colours, softened for night driving.
        private val TEXT = Color.parseColor("#e6e9ec")
        private val OFF = Color.parseColor("#868d95")
        private val GEAR_OFF = Color.parseColor("#4d545b")
        private val ACCENT = Color.parseColor("#5b9cf0")
        private val HEAT = Color.parseColor("#ffad33")
        private val COLD = Color.parseColor("#4fd6ff")
        private val COLD_TEMP = Color.parseColor("#49a6ff")
        private val WARM_TEMP = Color.parseColor("#ff6b4a")
        private val TILE = Color.parseColor("#121619")
        private val EDGE = Color.parseColor("#252a30")
        private val LINE = Color.parseColor("#1b1f23")
        private val DOT = Color.parseColor("#3d434a")
        private val PANEL_BG = Color.parseColor("#0b0d10")

        private fun screenWidth() = Resources.getSystem().displayMetrics.widthPixels

        /** Strip width in pixels; the right inset reserves the same width for it. */
        fun width() = (screenWidth() * WIDTH_SHARE).toInt()

        /** Puts the strip on the right edge of [parent], outside the padded projection container, with its panel beside it. */
        fun attach(parent: FrameLayout) {
            val hvac = AdayoHvac.connect() ?: return
            val strip = ClimateStrip(parent.context, hvac)
            strip.panel = strip.buildPanel()
            parent.addView(strip.panel, FrameLayout.LayoutParams(
                (screenWidth() * PANEL_SHARE).toInt(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END,
            ).apply { marginEnd = width() })
            parent.addView(strip, FrameLayout.LayoutParams(width(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END))
        }
    }
}
