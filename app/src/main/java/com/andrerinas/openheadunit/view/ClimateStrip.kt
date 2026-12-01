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
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.utils.CarSignal
import kotlin.math.abs

/**
 * BJ30E climate strip at the right edge of the Android Auto screen, in the space the right inset leaves free.
 * Gear and speed stay on top; below them four pages (temperature and fan; A/C, AUTO, MAX; power and defrost; seats) change with a
 * swipe or a tap on the dots. A double-tap on the top opens the full panel beside the strip.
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
        setBackgroundColor(BG)
        val pad = dp(6)
        setPadding(pad, pad, pad, pad)

        addView(head(), weighted(1.1f))
        val pager = Pager(context).apply {
            addView(column(stepper(temp = true), stepper(temp = false)))
            // The switches rr uses most on page 2; Power and Defrost next; seats, used least, last.
            addView(column(
                switch("A/C", AdayoHvac.ID_AC, AdayoHvac.REQ_AC),
                switch("AUTO", AdayoHvac.ID_AUTO, AdayoHvac.REQ_AUTO),
                switch("MAX", AdayoHvac.ID_MAX, AdayoHvac.REQ_MAX),
            ))
            addView(column(
                switch("Power", AdayoHvac.ID_POWER, AdayoHvac.REQ_POWER),
                switch("Defrost", AdayoHvac.ID_DEFROST, AdayoHvac.REQ_DEFROST),
            ))
            addView(column(
                seat("Driver heat", AdayoHvac.ID_SEAT_HEAT_LEFT, AdayoHvac.REQ_SEAT_HEAT_LEFT, HEAT),
                seat("Driver cool", AdayoHvac.ID_SEAT_COOL_LEFT, AdayoHvac.REQ_SEAT_COOL_LEFT, COLD),
                seat("Pass. heat", AdayoHvac.ID_SEAT_HEAT_RIGHT, AdayoHvac.REQ_SEAT_HEAT_RIGHT, HEAT),
                seat("Pass. cool", AdayoHvac.ID_SEAT_COOL_RIGHT, AdayoHvac.REQ_SEAT_COOL_RIGHT, COLD),
            ))
        }
        for (i in 0 until pager.childCount) pages += pager.getChildAt(i)
        addView(pager, weighted(7f))
        repeat(pages.size) { i ->
            dots.addView(TextView(context).apply {
                text = "●"
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(6), 0, dp(6), 0)
                setOnClickListener { showPage(i) }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        addView(dots, weighted(0.6f))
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
        for (n in 0 until dots.childCount) (dots.getChildAt(n) as TextView).setTextColor(if (n == page) ACCENT else DIM)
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

    private fun tempText(): String {
        val t = get(AdayoHvac.ID_TEMP_LEFT)
        return if (climateOn() && t != null && t > 0) "$t°" else "--"
    }

    private fun fanText() = get(AdayoHvac.ID_FAN)?.let { AdayoHvac.fanLevel(it).toString() } ?: "--"

    // --- strip parts ---

    private fun head(): View {
        val gear = label(30f, bold = true)
        val speed = label(14f)
        updaters += {
            gear.text = when (CarSignal.gear) { 8 -> "R"; 9 -> "P"; 10 -> "N"; 11 -> "D"; else -> "–" }
            speed.text = CarSignal.speedKmh?.let { "$it km/h" } ?: ""
        }
        val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean { togglePanel(); return true }
        })
        return column(gear, speed).apply { setOnTouchListener { _, e -> taps.onTouchEvent(e) } }
    }

    private fun stepper(temp: Boolean): View {
        val value = label(if (temp) 30f else 26f, bold = true)
        updaters += {
            value.text = if (temp) tempText() else fanText()
            value.setTextColor(if (climateOn()) TEXT else DIM)
        }
        val step: (Boolean) -> Unit = if (temp) ::stepTemp else ::stepFan
        return column(
            button("+", 34f) { step(true) },
            LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                addView(label(11f).apply { text = if (temp) "TEMP" else "FAN"; setTextColor(DIM) })
                addView(value)
            },
            button("−", 34f) { step(false) },
        )
    }

    private fun switch(name: String, id: Int, req: Int) = button(name, 14f) {
        send(req, AdayoHvac.switchValue(get(id) != 1))
    }.also { v -> updaters += { mark(v, get(id) == 1, ACCENT) } }

    /** Each tap raises the level by one; after 3 it switches off. */
    private fun seat(name: String, id: Int, req: Int, color: Int) = button(name, 13f) {
        val level = get(id) ?: return@button
        send(req, AdayoHvac.seatValue((level + 1) % 4))
    }.also { v ->
        updaters += {
            val l = get(id) ?: 0
            v.text = if (l in 1..3) "$name $l" else name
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
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f, dp(16).toFloat(), dp(16).toFloat())
        }
        val pad = dp(14)
        setPadding(pad, pad, pad, pad)

        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label(18f, bold = true).apply { text = "Climate"; gravity = Gravity.START }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(button("✕", 18f) { togglePanel() }, LayoutParams(dp(48), dp(40)))
        })
        addView(sliderRow("Temperature", AdayoHvac.TEMP_MAX - AdayoHvac.TEMP_MIN, ::tempText, ::stepTemp,
            read = { get(AdayoHvac.ID_TEMP_LEFT)?.takeIf { it > 0 }?.let { it - AdayoHvac.TEMP_MIN } },
            write = { send(AdayoHvac.REQ_TEMP_LEFT, it + AdayoHvac.TEMP_MIN) }), panelRow(1.4f))
        addView(sliderRow("Fan", AdayoHvac.FAN_MAX - 1, ::fanText, ::stepFan,
            read = { get(AdayoHvac.ID_FAN)?.let(AdayoHvac::fanLevel) },
            write = { send(AdayoHvac.REQ_FAN, it + 1) }), panelRow(1.4f))
        addView(subhead("Switches"))
        addView(GridLayout(context).apply {
            columnCount = 3
            listOf(
                switch("A/C", AdayoHvac.ID_AC, AdayoHvac.REQ_AC),
                switch("AUTO", AdayoHvac.ID_AUTO, AdayoHvac.REQ_AUTO),
                switch("Power", AdayoHvac.ID_POWER, AdayoHvac.REQ_POWER),
                switch("MAX", AdayoHvac.ID_MAX, AdayoHvac.REQ_MAX),
                switch("Defrost", AdayoHvac.ID_DEFROST, AdayoHvac.REQ_DEFROST),
                switch("Ionizer", AdayoHvac.ID_ION, AdayoHvac.REQ_ION),
            ).forEach { v -> addView(v, gridCell()) }
        }, panelRow(2f))
        addView(subhead("Seats"))
        addView(GridLayout(context).apply {
            columnCount = 2
            listOf(
                seat("Driver heat", AdayoHvac.ID_SEAT_HEAT_LEFT, AdayoHvac.REQ_SEAT_HEAT_LEFT, HEAT),
                seat("Driver cool", AdayoHvac.ID_SEAT_COOL_LEFT, AdayoHvac.REQ_SEAT_COOL_LEFT, COLD),
                seat("Passenger heat", AdayoHvac.ID_SEAT_HEAT_RIGHT, AdayoHvac.REQ_SEAT_HEAT_RIGHT, HEAT),
                seat("Passenger cool", AdayoHvac.ID_SEAT_COOL_RIGHT, AdayoHvac.REQ_SEAT_COOL_RIGHT, COLD),
            ).forEach { v -> addView(v, gridCell()) }
        }, panelRow(2f))
    }

    /** − slider + with the value; the car is told when the finger lifts, not on every move. */
    private fun sliderRow(
        name: String, max: Int, text: () -> String, step: (Boolean) -> Unit,
        read: () -> Int?, write: (Int) -> Unit,
    ): View {
        val value = label(22f, bold = true)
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
            addView(LinearLayout(context).apply {
                addView(label(13f).apply { this.text = name; setTextColor(DIM); gravity = Gravity.START }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(value)
            })
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(button("−", 26f) { step(false) }, LayoutParams(dp(56), dp(48)))
                addView(bar, LayoutParams(0, dp(48), 1f))
                addView(button("+", 26f) { step(true) }, LayoutParams(dp(56), dp(48)))
            })
        }
    }

    // --- small builders ---

    private fun mark(view: TextView, on: Boolean, color: Int) {
        (view.background as GradientDrawable).setColor(if (on) color else BUTTON)
        view.setTextColor(if (on) Color.BLACK else TEXT)
    }

    private fun column(vararg views: View) = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        views.forEach {
            addView(it, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) })
        }
    }

    private fun label(size: Float, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(TEXT)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(text: String, size: Float, onTap: () -> Unit) = label(size, bold = true).apply {
        this.text = text
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(BUTTON) }
        setOnClickListener { onTap() }
    }

    private fun subhead(text: String) = label(13f).apply {
        this.text = text
        gravity = Gravity.START
        setTextColor(DIM)
        setPadding(0, dp(8), 0, dp(2))
    }

    private fun gridCell() = GridLayout.LayoutParams(
        GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f),
    ).apply { width = 0; height = 0; setMargins(dp(3), dp(3), dp(3), dp(3)) }

    private fun panelRow(weight: Float) = LayoutParams(LayoutParams.MATCH_PARENT, 0, weight)

    private fun weighted(weight: Float) = LayoutParams(LayoutParams.MATCH_PARENT, 0, weight)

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
        /** Share of the screen width the strip takes. */
        private const val WIDTH_SHARE = 0.115f
        private const val PANEL_SHARE = 0.36f
        private const val REFRESH_MS = 1000L
        private const val PANEL_CLOSE_MS = 8000L
        private val BG = Color.parseColor("#0d1014")
        private val PANEL_BG = Color.parseColor("#F2161a20")
        private val BUTTON = Color.parseColor("#232830")
        private val TEXT = Color.parseColor("#e6e9ec")
        private val DIM = Color.parseColor("#6b727b")
        private val ACCENT = Color.parseColor("#5b9cf0")
        private val COLD = Color.parseColor("#4fd6ff")
        private val HEAT = Color.parseColor("#ffad33")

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
