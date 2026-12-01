package com.andrerinas.openheadunit.view

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.utils.CarSignal

/**
 * BJ30E climate strip at the right edge of the Android Auto screen, in the space the right inset leaves free.
 * Gear and speed on top, then temperature and fan steppers, then A/C, power and the driver seat.
 * It reads the car once a second while attached; the car's own panel stays in charge of everything else.
 */
class ClimateStrip(context: Context) : LinearLayout(context) {

    private val hvac: IBinder? = AdayoHvac.connect()
    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density

    private val gear = label(30f, bold = true)
    private val speed = label(14f)
    private val temp = label(30f, bold = true)
    private val fan = label(26f, bold = true)
    private val ac = toggle("A/C") { send(AdayoHvac.REQ_AC, AdayoHvac.switchValue(get(AdayoHvac.ID_AC) != 1)) }
    private val power = toggle("Power") { send(AdayoHvac.REQ_POWER, AdayoHvac.switchValue(get(AdayoHvac.ID_POWER) != 1)) }
    private val seatHeat = toggle("Heat") { cycleSeat(AdayoHvac.ID_SEAT_HEAT_LEFT, AdayoHvac.REQ_SEAT_HEAT_LEFT) }
    private val seatCool = toggle("Cool") { cycleSeat(AdayoHvac.ID_SEAT_COOL_LEFT, AdayoHvac.REQ_SEAT_COOL_LEFT) }

    private val refresh = object : Runnable {
        override fun run() {
            update()
            main.postDelayed(this, REFRESH_MS)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(BG)
        val pad = dp(6)
        setPadding(pad, pad, pad, pad)

        addView(column(gear, speed), weighted(1.1f))
        addView(stepper("+", "−", temp, ::stepTemp), weighted(3f))
        addView(stepper("+", "−", fan, ::stepFan), weighted(3f))
        addView(row(ac, power), weighted(1f))
        addView(row(seatHeat, seatCool), weighted(1f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh.run()
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }

    private fun update() {
        gear.text = when (CarSignal.gear) { 8 -> "R"; 9 -> "P"; 10 -> "N"; 11 -> "D"; else -> "–" }
        speed.text = CarSignal.speedKmh?.let { "$it km/h" } ?: ""
        val on = get(AdayoHvac.ID_POWER) == 1
        val t = get(AdayoHvac.ID_TEMP_LEFT)
        temp.text = if (on && t != null && t > 0) "$t°" else "--"
        fan.text = get(AdayoHvac.ID_FAN)?.let { AdayoHvac.fanLevel(it).toString() } ?: "--"
        fan.setTextColor(if (on) TEXT else DIM)
        temp.setTextColor(if (on) TEXT else DIM)
        mark(ac, get(AdayoHvac.ID_AC) == 1, ACCENT)
        mark(power, on, ACCENT)
        seatLevel(seatHeat, "Heat", get(AdayoHvac.ID_SEAT_HEAT_LEFT), HEAT)
        seatLevel(seatCool, "Cool", get(AdayoHvac.ID_SEAT_COOL_LEFT), COLD)
    }

    private fun stepTemp(up: Boolean) {
        val raw = get(AdayoHvac.ID_TEMP_LEFT) ?: return
        if (raw <= 0) return // climate off: no temperature to step from
        send(AdayoHvac.REQ_TEMP_LEFT, AdayoHvac.tempStep(raw, up))
    }

    private fun stepFan(up: Boolean) {
        val raw = get(AdayoHvac.ID_FAN) ?: return
        send(AdayoHvac.REQ_FAN, AdayoHvac.fanStep(raw, up))
    }

    private fun cycleSeat(id: Int, req: Int) {
        val level = get(id) ?: return
        send(req, AdayoHvac.seatValue((level + 1) % 4))
    }

    private fun get(id: Int): Int? = hvac?.let { AdayoHvac.get(it, id) }

    private fun send(req: Int, value: Int) {
        hvac?.let { AdayoHvac.send(it, req, value) }
        main.postDelayed(::update, 300)
    }

    private fun seatLevel(view: TextView, name: String, level: Int?, color: Int) {
        val l = level ?: 0
        view.text = if (l in 1..3) "$name $l" else name
        mark(view, l in 1..3, color)
    }

    private fun mark(view: TextView, on: Boolean, color: Int) {
        (view.background as GradientDrawable).setColor(if (on) color else BUTTON)
        view.setTextColor(if (on) Color.BLACK else TEXT)
    }

    private fun stepper(plus: String, minus: String, value: TextView, step: (Boolean) -> Unit) = column(
        button(plus) { step(true) }, value, button(minus) { step(false) },
    )

    private fun column(vararg views: TextView) = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        views.forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)) }
    }

    private fun row(a: TextView, b: TextView) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        addView(a, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        addView(b, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
    }

    private fun label(size: Float, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(TEXT)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(text: String, onTap: () -> Unit) = label(34f, bold = true).apply {
        this.text = text
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(BUTTON) }
        setOnClickListener { onTap() }
    }

    private fun toggle(text: String, onTap: () -> Unit) = label(13f, bold = true).apply {
        this.text = text
        background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(BUTTON) }
        setOnClickListener { onTap() }
    }

    private fun weighted(weight: Float) = LayoutParams(LayoutParams.MATCH_PARENT, 0, weight).apply {
        setMargins(0, dp(3), 0, dp(3))
    }

    private fun dp(v: Int) = (v * density).toInt()

    companion object {
        /** Share of the screen width the strip takes. */
        const val WIDTH_SHARE = 0.115f
        private const val REFRESH_MS = 1000L
        private val BG = Color.parseColor("#0d1014")
        private val BUTTON = Color.parseColor("#232830")
        private val TEXT = Color.parseColor("#e6e9ec")
        private val DIM = Color.parseColor("#6b727b")
        private val ACCENT = Color.parseColor("#5b9cf0")
        private val COLD = Color.parseColor("#4fd6ff")
        private val HEAT = Color.parseColor("#ffad33")

        /** Strip width in pixels; the right inset reserves the same width for it. */
        fun width() = (android.content.res.Resources.getSystem().displayMetrics.widthPixels * WIDTH_SHARE).toInt()

        /** Puts a strip on the right edge of [parent], outside the padded projection container. */
        fun attach(parent: FrameLayout) {
            val strip = ClimateStrip(parent.context)
            if (strip.hvac == null) return
            parent.addView(strip, FrameLayout.LayoutParams(
                width(),
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END,
            ))
        }
    }
}
