package com.andrerinas.openheadunit.main

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

/**
 * BJ30E climate test: shows the raw values the car reports and sends the same codes the factory
 * panel sends, so the driver can check both against the car before the climate strip is built on them.
 * Raw numbers are shown on purpose; their meaning in degrees and fan steps is still being confirmed.
 */
object AdayoClimateTestDialog {

    private val ROWS = listOf(
        "Climate power" to AdayoHvac.ID_POWER,
        "A/C" to AdayoHvac.ID_AC,
        "AUTO" to AdayoHvac.ID_AUTO,
        "Fan" to AdayoHvac.ID_FAN,
        "Temp driver" to AdayoHvac.ID_TEMP_DRIVER,
        "Temp passenger" to AdayoHvac.ID_TEMP_PASSENGER,
        "Recirc" to AdayoHvac.ID_RECIRC,
        "Air direction" to AdayoHvac.ID_DISTRIBUTION,
        "Sync" to AdayoHvac.ID_SYNC,
        "MAX" to AdayoHvac.ID_MAX,
        "Driver seat heat" to AdayoHvac.ID_SEAT_HEAT_LEFT,
        "Driver seat cool" to AdayoHvac.ID_SEAT_COOL_LEFT,
        "Pass. seat heat" to AdayoHvac.ID_SEAT_HEAT_RIGHT,
        "Pass. seat cool" to AdayoHvac.ID_SEAT_COOL_RIGHT,
        "Inside" to AdayoHvac.ID_INSIDE,
        "Outside" to AdayoHvac.ID_OUTSIDE,
    )

    fun show(context: Context) {
        val hvac = AdayoHvac.connect()
        if (hvac == null) {
            MaterialAlertDialogBuilder(context, R.style.DarkAlertDialog)
                .setTitle(R.string.adayo_climate_test)
                .setMessage("The car's climate service did not answer. Please send the app log.")
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val carset = AdayoHvac.connectCarset()
        val pad = (16 * context.resources.displayMetrics.density).toInt()
        val status = TextView(context).apply { typeface = Typeface.MONOSPACE; textSize = 15f }
        val grid = GridLayout(context).apply { columnCount = 4 }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(status)
            addView(grid)
        }
        val main = Handler(Looper.getMainLooper())
        val refresh = object : Runnable {
            override fun run() {
                status.text = ROWS.joinToString("\n") { (name, id) -> String.format(Locale.ROOT, "%-17s %s", name, AdayoHvac.get(hvac, id) ?: "?") } +
                    // Raw body values; open one window at a time to see which number belongs to it.
                    "\n" + AdayoHvac.CARSET_STATUS.joinToString("\n") { (name, id) -> String.format(Locale.ROOT, "%-17s %s", name, carset?.let { AdayoHvac.getCarset(it, id) } ?: "?") }
                main.postDelayed(this, 1000)
            }
        }
        fun button(label: String, action: (IBinder) -> Unit) = grid.addView(Button(context).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action(hvac); main.postDelayed({ refresh.run() }, 300) }
        })
        // Body buttons first, so they are easy to find. Body: the value each request wants is unknown, so a few likely ones (0 is "no request" in the car's frame).
        fun carsetButton(label: String, req: Int, value: Int) = button(label) { carset?.let { c -> AdayoHvac.sendCarset(c, req, value) } }
        // rr 2026-12-04: 50 opened the window about 10-20%, 100 about 50%: a target position, maybe 200 = fully open
        for (v in listOf(1, 50, 100, 150, 200)) carsetButton("Win FL $v", AdayoHvac.CARSET_WIN_FRONT_LEFT, v)
        carsetButton("All win 1", AdayoHvac.CARSET_WIN_ALL, AdayoHvac.CARSET_WIN_ALL_FLAG or 1)
        carsetButton("All win 2", AdayoHvac.CARSET_WIN_ALL, AdayoHvac.CARSET_WIN_ALL_FLAG or 2)
        // rr 2026-12-04: 1 closed it, 2 and 3 opened it a little; is the 4-bit value a position (15 = fully open?)
        for (v in listOf(1, 2, 3, 5, 8, 10, 12, 15)) carsetButton("Sunshade $v", AdayoHvac.CARSET_SUNSHADE, v)

        button("Power on") { AdayoHvac.send(it, AdayoHvac.REQ_POWER, AdayoHvac.switchValue(true)) }
        button("Power off") { AdayoHvac.send(it, AdayoHvac.REQ_POWER, AdayoHvac.switchValue(false)) }
        button("A/C on") { AdayoHvac.send(it, AdayoHvac.REQ_AC, AdayoHvac.switchValue(true)) }
        button("A/C off") { AdayoHvac.send(it, AdayoHvac.REQ_AC, AdayoHvac.switchValue(false)) }
        button("Fan −") { step(it, AdayoHvac.ID_FAN, AdayoHvac.REQ_FAN, up = false) }
        button("Fan +") { step(it, AdayoHvac.ID_FAN, AdayoHvac.REQ_FAN, up = true) }
        button("Driver temp −") { step(it, AdayoHvac.ID_TEMP_DRIVER, AdayoHvac.REQ_TEMP_DRIVER, up = false) }
        button("Driver temp +") { step(it, AdayoHvac.ID_TEMP_DRIVER, AdayoHvac.REQ_TEMP_DRIVER, up = true) }
        button("Pass. temp −") { step(it, AdayoHvac.ID_TEMP_PASSENGER, AdayoHvac.REQ_TEMP_PASSENGER, up = false) }
        button("Pass. temp +") { step(it, AdayoHvac.ID_TEMP_PASSENGER, AdayoHvac.REQ_TEMP_PASSENGER, up = true) }
        button("Sync on") { AdayoHvac.send(it, AdayoHvac.REQ_SYNC, AdayoHvac.switchValue(true)) }
        button("Sync off") { AdayoHvac.send(it, AdayoHvac.REQ_SYNC, AdayoHvac.switchValue(false)) }
        // The car's panel sends 115 with 1..5; which value is which direction is what this checks.
        for (v in 1..5) button("Air $v") { AdayoHvac.send(it, AdayoHvac.REQ_DISTRIBUTION, v) }
        button("Seat heat 1") { AdayoHvac.send(it, AdayoHvac.REQ_SEAT_HEAT_LEFT, AdayoHvac.seatValue(1)) }
        button("Seat heat off") { AdayoHvac.send(it, AdayoHvac.REQ_SEAT_HEAT_LEFT, AdayoHvac.seatValue(0)) }
        button("Seat cool 1") { AdayoHvac.send(it, AdayoHvac.REQ_SEAT_COOL_LEFT, AdayoHvac.seatValue(1)) }
        button("Seat cool off") { AdayoHvac.send(it, AdayoHvac.REQ_SEAT_COOL_LEFT, AdayoHvac.seatValue(0)) }
        button("Pass. cool 1") { AdayoHvac.send(it, AdayoHvac.REQ_SEAT_COOL_RIGHT, AdayoHvac.seatValue(1)) }
        button("Pass. cool off") { AdayoHvac.send(it, AdayoHvac.REQ_SEAT_COOL_RIGHT, AdayoHvac.seatValue(0)) }
        // Second try for the passenger seat: the combined heat + cool request (136), cooling marked by bit 8 (from the car app, untested).
        button("Pass. cool 1 B") { AdayoHvac.send(it, REQ_SEAT_FR_COMBINED, 0x100 or AdayoHvac.seatValue(1)) }
        button("Pass. cool off B") { AdayoHvac.send(it, REQ_SEAT_FR_COMBINED, 0x100 or AdayoHvac.seatValue(0)) }

        refresh.run()
        MaterialAlertDialogBuilder(context, R.style.DarkAlertDialog)
            .setTitle(R.string.adayo_climate_test)
            .setView(android.widget.ScrollView(context).apply { addView(root) })
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener { main.removeCallbacks(refresh) }
            .show()
    }

    private const val REQ_SEAT_FR_COMBINED = 136

    private fun step(hvac: IBinder, id: Int, req: Int, up: Boolean) {
        val raw = AdayoHvac.get(hvac, id) ?: return
        val next = if (req == AdayoHvac.REQ_FAN) AdayoHvac.fanStep(raw, up) else AdayoHvac.tempStep(raw, up)
        AdayoHvac.send(hvac, req, next)
    }
}
