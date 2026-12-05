package com.andrerinas.openheadunit.voice

import android.content.Context
import android.media.AudioManager
import android.os.IBinder
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.input.AdayoKey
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
            Action.BRIGHTNESS_UP, Action.BRIGHTNESS_DOWN, Action.BRIGHTNESS_SET -> return brightness(cmd)
            Action.AMBIENCE_SET -> return ambience(cmd.value ?: 0)
            Action.TIMER -> return timer(cmd.value ?: 5)
            Action.THEME_SET -> {
                // The strip re-reads this every second (ClimateStrip.state "night"), so no page hook is needed.
                val t = (cmd.value ?: 2).coerceIn(0, 2)
                val settings = com.andrerinas.openheadunit.App.provide(context).settings
                settings.adayoClimateTheme = t
                // Android Auto too; automatic is the BJ30E default, Car Headlight Signal.
                settings.nightMode = listOf(com.andrerinas.openheadunit.utils.Settings.NightMode.CAR_SIGNAL,
                    com.andrerinas.openheadunit.utils.Settings.NightMode.DAY, com.andrerinas.openheadunit.utils.Settings.NightMode.NIGHT)[t]
                context.sendBroadcast(android.content.Intent(CarSignal.ACTION_CHANGED).setPackage(context.packageName)) // NightModeManager re-checks now
                return listOf("Automatic: dark when the headlights are on.", "Light mode.", "Dark mode.")[t]
            }
            Action.SCENE_HOT -> return scene(listOf(Command(Action.POWER_ON), Command(Action.AC_ON), Command(Action.TEMP_SET, 18),
                Command(Action.FAN_SET, 5), Command(Action.MODE_FACE)), "Cooling down: A/C on, 18 degrees, fan 5, air to the face.")
            Action.SCENE_COLD -> return scene(listOf(Command(Action.POWER_ON), Command(Action.AC_OFF), Command(Action.TEMP_SET, 26),
                Command(Action.FAN_SET, 3), Command(Action.MODE_FEET)), "Warming up: 26 degrees, fan 3, air to the feet.")
            Action.SCENE_DEFOG -> return scene(listOf(Command(Action.POWER_ON), Command(Action.AC_ON), Command(Action.FRESH_AIR),
                Command(Action.FAN_SET, 6), Command(Action.MODE_SCREEN)), "Defogging: A/C on, fresh air, fan 6, air to the windscreen.")
            Action.WINDOW_DRIVER_OPEN, Action.WINDOW_CLOSE, Action.SUNSHADE_SET -> return body(cmd)
            Action.TIME -> return "It's ${java.text.SimpleDateFormat("h:mm a, EEEE d MMMM", java.util.Locale.US).format(java.util.Date())}."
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
            Action.TEMP_DRIVER -> setSide(h, AdayoHvac.REQ_TEMP_DRIVER, v ?: 22, "Driver side")
            Action.TEMP_PASSENGER -> setSide(h, AdayoHvac.REQ_TEMP_PASSENGER, v ?: 22, "Passenger side")
            Action.SYNC_ON -> switch(h, AdayoHvac.REQ_SYNC, true, "Sync on: the passenger side follows the driver.")
            Action.SYNC_OFF -> switch(h, AdayoHvac.REQ_SYNC, false, "Sync off: each side has its own temperature.")
            Action.TEMP_UP, Action.TEMP_DOWN -> {
                val step = (v ?: 1).coerceIn(1, 10)
                val now = get(h, AdayoHvac.ID_TEMP_DRIVER).takeIf { it in AdayoHvac.TEMP_MIN..AdayoHvac.TEMP_MAX } ?: 22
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
        // Both sides in one command, as the strip does with sync on.
        AdayoHvac.send(h, AdayoHvac.REQ_TEMP_DRIVER, t or AdayoHvac.TEMP_BOTH_SIDES)
        val note = if (t != c) " That is the car's limit." else ""
        return "Temperature $t degrees.$note"
    }

    /** One side only; sync is turned off first, or the car would copy the driver's side to the passenger's. */
    private fun setSide(h: IBinder, req: Int, c: Int, name: String): String {
        val t = c.coerceIn(AdayoHvac.TEMP_MIN, AdayoHvac.TEMP_MAX)
        if (get(h, AdayoHvac.ID_POWER) != 1) AdayoHvac.send(h, AdayoHvac.REQ_POWER, 1)
        if (get(h, AdayoHvac.ID_SYNC) == 1) AdayoHvac.send(h, AdayoHvac.REQ_SYNC, AdayoHvac.switchValue(false))
        AdayoHvac.send(h, req, t)
        return "$name $t degrees." + if (t != c) " That is the car's limit." else ""
    }

    /** [index] is the climate strip's mode order: Face, Face + Feet, Feet, Feet + Screen, Screen. */
    private fun mode(h: IBinder, index: Int, said: String): String {
        if (get(h, AdayoHvac.ID_POWER) != 1) AdayoHvac.send(h, AdayoHvac.REQ_POWER, 1)
        AdayoHvac.send(h, AdayoHvac.REQ_DISTRIBUTION, index + 1)
        return said
    }

    private fun seat(h: IBinder, req: Int, level: Int?, name: String): String {
        val l = (level ?: 3).coerceIn(0, 3)
        AdayoHvac.send(h, req, AdayoHvac.seatValue(l))
        return if (l == 0) "$name off." else "$name level $l."
    }

    private var carset: IBinder? = null

    /** Windows and sunshade (CarsetBAIC_B50X); rr allows them parked or driving. Voice opens only the driver's window. */
    private fun body(cmd: Command): String {
        val c = carset?.takeIf { it.isBinderAlive } ?: AdayoHvac.connectCarset().also { carset = it }
            ?: return "The car's window service is not answering."
        return when (cmd.action) {
            Action.WINDOW_DRIVER_OPEN -> {
                val pct = (cmd.value ?: 100).coerceIn(1, 100)
                AdayoHvac.sendCarset(c, AdayoHvac.CARSET_WIN_FRONT_LEFT, (pct * AdayoHvac.WIN_FULL / 100).coerceAtLeast(2))
                if (pct >= 100) "Opening your window." else "Opening your window $pct percent."
            }
            Action.WINDOW_CLOSE -> {
                val which = (cmd.value ?: 0).coerceIn(0, 4)
                if (which == 0) AdayoHvac.sendCarset(c, AdayoHvac.CARSET_WIN_ALL, AdayoHvac.CARSET_WIN_ALL_FLAG or AdayoHvac.WIN_CLOSED)
                else AdayoHvac.sendCarset(c, listOf(AdayoHvac.CARSET_WIN_FRONT_LEFT, AdayoHvac.CARSET_WIN_FRONT_RIGHT,
                    AdayoHvac.CARSET_WIN_REAR_LEFT, AdayoHvac.CARSET_WIN_REAR_RIGHT)[which - 1], AdayoHvac.WIN_CLOSED)
                listOf("Closing all windows.", "Closing your window.", "Closing the passenger window.",
                    "Closing the rear left window.", "Closing the rear right window.")[which]
            }
            else -> {
                val pct = (cmd.value ?: 100).coerceIn(0, 100)
                val pos = if (pct == 0) AdayoHvac.SHADE_CLOSED
                    else (AdayoHvac.SHADE_CLOSED + (pct * (AdayoHvac.SHADE_FULL - AdayoHvac.SHADE_CLOSED) + 50) / 100).coerceAtLeast(2)
                AdayoHvac.sendCarset(c, AdayoHvac.CARSET_SUNSHADE, pos)
                when { pct == 0 -> "Closing the sunshade."; pct >= 100 -> "Opening the sunshade."; else -> "Opening the sunshade $pct percent." }
            }
        }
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
    private fun scene(steps: List<Command>, done: String): String {
        if (hvac() == null) return "The car's climate service is not answering."
        steps.forEach { run(it) }
        return done
    }

    // The car's backlight runs 0..100 (carmanager ICarService), the same service the strip's brightness slider uses.
    private var car: IBinder? = null
    private val carConnection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, service: IBinder?) { car = service }
        override fun onServiceDisconnected(name: android.content.ComponentName?) { car = null }
    }
    init {
        runCatching {
            context.applicationContext.bindService(android.content.Intent(AdayoKey.SERVICE_ACTION).setPackage(AdayoKey.CARMANAGER_PACKAGE),
                carConnection, Context.BIND_AUTO_CREATE)
        }
    }

    private fun carCall(code: Int, arg: Int? = null): Int? {
        val binder = car?.takeIf { it.isBinderAlive } ?: return null
        val data = android.os.Parcel.obtain()
        val reply = android.os.Parcel.obtain()
        return try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            arg?.let(data::writeInt)
            binder.transact(code, data, reply, 0)
            reply.readException()
            if (reply.dataAvail() >= 4) reply.readInt() else 0
        } catch (e: Exception) { null } finally { reply.recycle(); data.recycle() }
    }

    private fun brightness(cmd: Command): String {
        val now = carCall(AdayoKey.TX_GET_BACKLIGHT_LEVEL) ?: return "The car's screen brightness is not reachable."
        val target = when (cmd.action) {
            Action.BRIGHTNESS_UP -> now + (cmd.value ?: 20)
            Action.BRIGHTNESS_DOWN -> now - (cmd.value ?: 20)
            else -> cmd.value ?: 50
        }.coerceIn(0, 100)
        carCall(AdayoKey.TX_SET_BACKLIGHT_LEVEL, target) ?: return "The car's screen brightness is not reachable."
        return "Screen brightness $target percent."
    }

    private fun ambience(i: Int): String {
        val index = i.coerceIn(0, VoiceCommands.AMBIENCE.size - 1)
        com.andrerinas.openheadunit.App.provide(context).settings.adayoClimateAmbient = index
        ClimateStrip.applyAmbient(index)
        return "Panel colour ${VoiceCommands.AMBIENCE[index]}."
    }

    private fun timer(minutes: Int): String {
        val m = minutes.coerceIn(1, 180)
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        main.postDelayed({
            Earcons.play(Earcons.Tone.LISTEN)
            main.postDelayed({ Earcons.play(Earcons.Tone.LISTEN) }, 600)
            VoicePill.show(context, "⏰ Your $m minute${if (m == 1) "" else "s"} are up")
            main.postDelayed({ VoicePill.show(context, null) }, 10_000)
        }, m * 60_000L)
        return "Timer set for $m minute${if (m == 1) "" else "s"}."
    }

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
        put("driver_temperature_c", get(h, AdayoHvac.ID_TEMP_DRIVER))
        put("passenger_temperature_c", get(h, AdayoHvac.ID_TEMP_PASSENGER))
        put("sync_on", get(h, AdayoHvac.ID_SYNC) == 1)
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
        CarSignal.speedKmh?.let { put("speed_kmh", it) }
        CarSignal.gear?.let { g -> put("gear", mapOf(8 to "R", 9 to "P", 10 to "N", 11 to "D")[g] ?: "unknown") }
        put("screen_brightness_0_to_100", carCall(AdayoKey.TX_GET_BACKLIGHT_LEVEL) ?: -1)
    }

    private companion object {
        const val REQ_RECIRC = 104
        const val REQ_WHEEL_HEAT = 140
        const val ID_WHEEL_HEAT = 82
        const val GEAR_PARK = 9
    }
}
