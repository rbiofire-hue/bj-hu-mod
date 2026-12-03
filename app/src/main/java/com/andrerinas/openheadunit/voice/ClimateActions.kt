package com.andrerinas.openheadunit.voice

import android.content.Context
import android.media.AudioManager
import android.os.IBinder
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.utils.CarSignal
import com.andrerinas.openheadunit.view.ClimateStrip
import org.json.JSONObject

/**
 * Runs a voice [Command] on the car, with the same codes and values the climate strip sends, and
 * says what happened in a short English sentence (Gemini rephrases it in the driver's language).
 */
class ClimateActions(private val context: Context) {

    private var hvac: IBinder? = null

    private fun hvac(): IBinder? = hvac?.takeIf { it.isBinderAlive } ?: AdayoHvac.connect().also { hvac = it }

    private fun get(h: IBinder, id: Int) = AdayoHvac.get(h, id) ?: 0

    private val audio get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun run(cmd: Command): String {
        when (cmd.action) {
            Action.VOLUME_SET, Action.VOLUME_UP, Action.VOLUME_DOWN -> return volume(cmd)
            Action.SPY_MODE -> return spyMode()
            Action.MEDIA_PLAY -> return media(android.view.KeyEvent.KEYCODE_MEDIA_PLAY, "Playing.")
            Action.MEDIA_PAUSE -> return media(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused.")
            Action.MEDIA_NEXT -> return media(android.view.KeyEvent.KEYCODE_MEDIA_NEXT, "Next track.")
            Action.MEDIA_PREVIOUS -> return media(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous track.")
            Action.TIME -> return "It's ${java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date())}."
            else -> Unit
        }
        val h = hvac() ?: return "The car's climate service is not answering."
        val v = cmd.value
        return when (cmd.action) {
            Action.FAN_SET -> {
                val level = (v ?: 3).coerceIn(0, 8)
                if (level > 0 && get(h, AdayoHvac.ID_POWER) != 1) AdayoHvac.send(h, AdayoHvac.REQ_POWER, 1)
                // Same as the strip: raw = panel level + 1, so 1 is fan off.
                AdayoHvac.send(h, AdayoHvac.REQ_FAN, level + 1)
                if (level == 0) "Fan off." else "Fan $level."
            }
            Action.FAN_UP, Action.FAN_DOWN -> {
                val raw = AdayoHvac.fanStep(get(h, AdayoHvac.ID_FAN), cmd.action == Action.FAN_UP)
                AdayoHvac.send(h, AdayoHvac.REQ_FAN, raw)
                "Fan ${AdayoHvac.fanLevel(raw)}."
            }
            Action.AC_ON -> switch(h, AdayoHvac.REQ_AC, true, "A/C on.")
            Action.AC_OFF -> switch(h, AdayoHvac.REQ_AC, false, "A/C off.")
            Action.POWER_ON -> switch(h, AdayoHvac.REQ_POWER, true, "Climate on.")
            Action.POWER_OFF -> switch(h, AdayoHvac.REQ_POWER, false, "Climate off.")
            Action.AUTO_ON -> switch(h, AdayoHvac.REQ_AUTO, true, "Auto on.")
            Action.AUTO_OFF -> switch(h, AdayoHvac.REQ_AUTO, false, "Auto off.")
            Action.TEMP_SET -> setTemp(h, v ?: 22)
            Action.TEMP_UP, Action.TEMP_DOWN -> {
                val step = (v ?: 1).coerceIn(1, 10)
                val now = get(h, AdayoHvac.ID_TEMP_LEFT).takeIf { it in AdayoHvac.TEMP_MIN..AdayoHvac.TEMP_MAX } ?: 22
                setTemp(h, now + if (cmd.action == Action.TEMP_UP) step else -step)
            }
            Action.MODE_FACE -> mode(h, 0, "Air to the face.")
            Action.MODE_FACE_FEET -> mode(h, 1, "Air to face and feet.")
            Action.MODE_FEET -> mode(h, 2, "Air to the feet.")
            Action.MODE_FEET_SCREEN -> mode(h, 3, "Air to feet and windscreen.")
            Action.MODE_SCREEN -> mode(h, 4, "Air to the windscreen.")
            Action.DEFROST_ON -> switch(h, AdayoHvac.REQ_DEFROST, true, "Defrost on.")
            Action.DEFROST_OFF -> switch(h, AdayoHvac.REQ_DEFROST, false, "Defrost off.")
            Action.RECIRCULATE -> switch(h, REQ_RECIRC, true, "Recirculating cabin air.")
            Action.FRESH_AIR -> switch(h, REQ_RECIRC, false, "Fresh air from outside.")
            Action.SEAT_HEAT_DRIVER -> seat(h, AdayoHvac.REQ_SEAT_HEAT_LEFT, v, "Driver seat heat")
            Action.SEAT_HEAT_PASSENGER -> seat(h, AdayoHvac.REQ_SEAT_HEAT_RIGHT, v, "Passenger seat heat")
            Action.SEAT_COOL_DRIVER -> seat(h, AdayoHvac.REQ_SEAT_COOL_LEFT, v, "Driver seat cooling")
            Action.SEAT_COOL_PASSENGER -> seat(h, AdayoHvac.REQ_SEAT_COOL_RIGHT, v, "Passenger seat cooling")
            Action.WHEEL_HEAT_ON -> switch(h, REQ_WHEEL_HEAT, true, "Steering wheel heat on.")
            Action.WHEEL_HEAT_OFF -> switch(h, REQ_WHEEL_HEAT, false, "Steering wheel heat off.")
            Action.STATUS -> status(h).toString()
            else -> "Not supported."
        }
    }

    private fun switch(h: IBinder, req: Int, on: Boolean, said: String): String {
        AdayoHvac.send(h, req, AdayoHvac.switchValue(on))
        return said
    }

    private fun setTemp(h: IBinder, c: Int): String {
        val t = c.coerceIn(AdayoHvac.TEMP_MIN, AdayoHvac.TEMP_MAX)
        if (get(h, AdayoHvac.ID_POWER) != 1) AdayoHvac.send(h, AdayoHvac.REQ_POWER, 1)
        // Both sides, as the strip does with sync on.
        AdayoHvac.send(h, AdayoHvac.REQ_TEMP_LEFT, t)
        AdayoHvac.send(h, REQ_TEMP_RIGHT, t)
        val note = if (t != c) " That is the car's limit." else ""
        return "Temperature $t degrees.$note"
    }

    /** [index] is the climate strip's mode order: Face, Face + Feet, Feet, Feet + Screen, Screen. */
    private fun mode(h: IBinder, index: Int, said: String): String {
        if (get(h, AdayoHvac.ID_POWER) != 1) AdayoHvac.send(h, AdayoHvac.REQ_POWER, 1)
        AdayoHvac.send(h, REQ_DISTRIBUTION, index + 1)
        return said
    }

    private fun seat(h: IBinder, req: Int, level: Int?, name: String): String {
        val l = (level ?: 3).coerceIn(0, 3)
        AdayoHvac.send(h, req, AdayoHvac.seatValue(l))
        return if (l == 0) "$name off." else "$name level $l."
    }

    private fun volume(cmd: Command): String {
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream)
        val now = audio.getStreamVolume(stream)
        val target = when (cmd.action) {
            Action.VOLUME_UP -> now + (cmd.value ?: 2)
            Action.VOLUME_DOWN -> now - (cmd.value ?: 2)
            else -> cmd.value ?: now
        }.coerceIn(0, max)
        audio.setStreamVolume(stream, target, 0)
        return "Volume $target of $max."
    }

    private fun spyMode(): String {
        if (!ClimateStrip.openSpyMode()) return "The climate panel is not on screen, so spy mode cannot open."
        val parked = CarSignal.gear == GEAR_PARK && (CarSignal.speedKmh ?: 0) == 0
        return if (parked) "Spy mode panel open. Good luck, agent." else "Spy mode opens only when the car is parked. It is resting for now."
    }

    /** The climate state now, for Gemini's "status" call and questions like "how hot is it outside". */
    /** Presses a media key in Android Auto, the same way the steering wheel buttons do. */
    private fun media(key: Int, done: String): String {
        val comm = com.andrerinas.openheadunit.App.provide(context).commManager
        if (comm.connectionState.value !is com.andrerinas.openheadunit.connection.CommManager.ConnectionState.TransportStarted)
            return "Android Auto is not connected, so I can't control the music."
        comm.sendKey(key, true, null, "voice")
        comm.sendKey(key, false, null, "voice")
        return done
    }

    fun status(h: IBinder? = hvac()): JSONObject = JSONObject().apply {
        if (h == null) { put("error", "climate service not answering"); return@apply }
        val power = get(h, AdayoHvac.ID_POWER) == 1
        put("climate_on", power)
        put("ac_on", get(h, AdayoHvac.ID_AC) == 1)
        put("auto_on", get(h, AdayoHvac.ID_AUTO) == 1)
        put("fan_level_0_to_8", if (power) AdayoHvac.fanLevel(get(h, AdayoHvac.ID_FAN)) else 0)
        put("set_temperature_c", get(h, AdayoHvac.ID_TEMP_LEFT))
        put("airflow", listOf("face", "face and feet", "feet", "feet and windscreen", "windscreen")
            .getOrElse(get(h, AdayoHvac.ID_DISTRIBUTION) - 1) { "unknown" })
        put("recirculating", get(h, AdayoHvac.ID_RECIRC) == 1)
        put("defrost_on", get(h, AdayoHvac.ID_DEFROST) == 1)
        // Raw x * 0.5 - 40 °C (matches the car's panel so far); 255 / 65535 mean no reading.
        get(h, AdayoHvac.ID_INSIDE).takeIf { it in 1..254 }?.let { put("inside_temperature_c", it * 0.5 - 40) }
        get(h, AdayoHvac.ID_OUTSIDE).takeIf { it in 1..254 }?.let { put("outside_temperature_c", it * 0.5 - 40) }
        put("driver_seat_heat_0_to_3", get(h, AdayoHvac.ID_SEAT_HEAT_LEFT).coerceIn(0, 3))
        put("driver_seat_cooling_0_to_3", get(h, AdayoHvac.ID_SEAT_COOL_LEFT).coerceIn(0, 3))
        put("passenger_seat_heat_0_to_3", get(h, AdayoHvac.ID_SEAT_HEAT_RIGHT).coerceIn(0, 3))
        put("passenger_seat_cooling_0_to_3", get(h, AdayoHvac.ID_SEAT_COOL_RIGHT).coerceIn(0, 3))
        put("steering_wheel_heat_on", get(h, ID_WHEEL_HEAT) == 1)
        put("media_volume", audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        put("media_volume_max", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        put("parked", CarSignal.gear == GEAR_PARK)
    }

    private companion object {
        const val REQ_RECIRC = 104
        const val REQ_TEMP_RIGHT = 112
        const val REQ_DISTRIBUTION = 115
        const val REQ_WHEEL_HEAT = 140
        const val ID_WHEEL_HEAT = 82
        const val GEAR_PARK = 9
    }
}
