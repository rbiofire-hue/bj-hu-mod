package com.andrerinas.openheadunit.connection.carkey.adayo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.connection.carkey.CarKeyReceiver
import com.andrerinas.openheadunit.input.AdayoKey
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.CarSignal
import com.andrerinas.openheadunit.voice.VoiceAssistant
import com.andrerinas.openheadunit.voice.VoicePrefs

/**
 * Wheel keys on Adayo units, from a callback on `com.adayo.carmanager`'s exported car service.
 * Listening takes nothing from the factory apps, which keep acting on the keys as before.
 */
class CarAdayoReceiver : CarKeyReceiver {

    override val isSupported = true
    override val isSUNeeded = false

    private val main = Handler(Looper.getMainLooper())
    private var inReverse = false
    private var reclaimAfterReverse = false
    private var context: Context? = null
    private var service: IBinder? = null
    private var ignoreBacklightUntil = 0L

    override fun isSupportedOn(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(AdayoKey.CARMANAGER_PACKAGE, 0)
    }.isSuccess

    private val callback = object : Binder() {
        init {
            attachInterface(null, AdayoKey.CALLBACK_DESCRIPTOR)
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != AdayoKey.TX_ON_DATA_CHANGE) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(AdayoKey.CALLBACK_DESCRIPTOR)
            val mode = data.readInt()
            val func = data.readInt()
            val values = data.createIntArray()
            reply?.writeNoException()
            AdayoKey.parse(mode, func, values)?.let { event -> main.post { onKey(event) } }
            AdayoKey.parseLamp(mode, func, values)?.let { on -> main.post { onLamp(on) } }
            AdayoKey.parseGear(mode, func, values)?.let { gear -> CarSignal.gear = gear; main.post { onGear(gear) } }
            AdayoKey.parseSpeed(mode, func, values)?.let { CarSignal.speedKmh = it }
            AdayoKey.parseBacklight(mode, func, values)?.let { level -> main.post { onBacklight(level) } }
            return true
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder
            val ok = binder != null && call(binder, AdayoKey.TX_REGISTER) { writeStrongBinder(callback) }
            AppLog.i("CarAdayoReceiver: car service connected, key callback registered=$ok")
            binder?.let(::readLamp)?.let(::onLamp)
            // Gear and speed callbacks only report changes; start from the values now.
            binder?.let { readInt(it, AdayoKey.TX_GET_CAR_GEAR) }?.let { CarSignal.gear = it }
            binder?.let { readInt(it, AdayoKey.TX_GET_CAR_SPEED) }?.let { CarSignal.speedKmh = it }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // The car service restarted; the bind stays, and onServiceConnected registers again.
            service = null
            AppLog.w("CarAdayoReceiver: car service disconnected")
        }
    }

    override fun register(context: Context) {
        if (this.context != null) return
        val app = context.applicationContext
        val intent = Intent(AdayoKey.SERVICE_ACTION).setPackage(AdayoKey.CARMANAGER_PACKAGE)
        if (app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
            this.context = app
            AppLog.i("CarAdayoReceiver: binding to the Adayo car service for wheel keys")
            VoiceAssistant.start(app)
            com.andrerinas.openheadunit.voice.WelcomeCard.showOncePerBoot(app)
        } else {
            runCatching { app.unbindService(connection) }
            AppLog.w("CarAdayoReceiver: Adayo car service not found")
        }
    }

    override fun unregister() {
        val app = context ?: return
        context = null
        VoiceAssistant.stop()
        service?.let { call(it, AdayoKey.TX_UNREGISTER) {} }
        service = null
        app.unbindService(connection)
    }

    /** Writes the token and client id, then [args]. A call that throws is logged and reported false. */
    private fun call(binder: IBinder, code: Int, args: Parcel.() -> Unit): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            data.writeInt(AdayoKey.CLIENT_ID)
            data.args()
            binder.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (e: Exception) {
            AppLog.e("CarAdayoReceiver: car service call $code failed", e)
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    /** The headlight state now; the callback only reports changes. */
    private fun readLamp(binder: IBinder): Boolean? = readInt(binder, AdayoKey.TX_GET_LAMP_STATE)?.let(AdayoKey::lampOn)

    /** A no-argument int getter of the car service; null when the call fails. */
    private fun readInt(binder: IBinder, code: Int): Int? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            binder.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (e: Exception) {
            AppLog.e("CarAdayoReceiver: car service call $code failed", e)
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun backlightPrefs(app: Context) = app.getSharedPreferences("adayo_backlight", Context.MODE_PRIVATE)

    private fun backlightKey(lampOn: Boolean) = if (lampOn) "night" else "day"

    /** The driver changed the brightness: remember it for the current light state. */
    private fun onBacklight(level: Int) {
        val app = context ?: return
        val lampOn = CarSignal.adayoLamp ?: return
        if (!App.provide(app).settings.adayoRememberBrightness) return
        // Reversing forces full brightness; that is not the driver's choice.
        if (inReverse || SystemClock.uptimeMillis() < ignoreBacklightUntil) return
        AppLog.i("CarAdayoReceiver: brightness $level saved for ${backlightKey(lampOn)}")
        backlightPrefs(app).edit().putInt(backlightKey(lampOn), level).apply()
    }

    private fun restoreBacklight(lampOn: Boolean) {
        val app = context ?: return
        val binder = service ?: return
        if (CarSignal.adayoLamp != lampOn) return
        // Nothing saved yet: lowest at night (carmanager clamps 0 to its minimum), the car's own level by day.
        val level = backlightPrefs(app).getInt(backlightKey(lampOn), if (lampOn) 0 else -1)
        if (level < 0) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            data.writeInt(level)
            binder.transact(AdayoKey.TX_SET_BACKLIGHT_LEVEL, data, reply, 0)
            reply.readException()
            AppLog.i("CarAdayoReceiver: brightness restored to $level for ${backlightKey(lampOn)}")
        } catch (e: Exception) {
            AppLog.e("CarAdayoReceiver: setting the brightness failed", e)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun onLamp(on: Boolean) {
        val app = context ?: return
        if (CarSignal.adayoLamp == on) return
        CarSignal.adayoLamp = on
        AppLog.i("CarAdayoReceiver: headlights ${if (on) "on" else "off"}")
        // carmanager resets brightness on every start and lamp change (night 40, day 70) and saves neither.
        // Wait for its own reset, then put back the level last chosen for this light state.
        if (App.provide(app).settings.adayoRememberBrightness) {
            ignoreBacklightUntil = SystemClock.uptimeMillis() + BACKLIGHT_SETTLE_MS
            main.postDelayed({ restoreBacklight(on) }, BACKLIGHT_RESTORE_MS)
        }
        app.sendBroadcast(Intent(CarSignal.ACTION_CHANGED).setPackage(app.packageName))
    }

    /**
     * The factory reverse camera covers Android Auto, and the unit does not always hand the screen back.
     * When Android Auto was on screen as Reverse started, bring it back once Reverse ends.
     */
    private fun onGear(gear: Int) {
        if (context == null) return
        val reverse = gear == AdayoKey.GEAR_REVERSE
        if (reverse == inReverse) return
        inReverse = reverse
        if (reverse) {
            main.removeCallbacks(raiseAfterReverse)
            reclaimAfterReverse = AapProjectionActivity.isForeground
            AppLog.i("CarAdayoReceiver: reverse on, Android Auto on screen=$reclaimAfterReverse")
        } else if (reclaimAfterReverse) {
            reclaimAfterReverse = false
            AppLog.i("CarAdayoReceiver: reverse off, bringing Android Auto back")
            main.postDelayed(raiseAfterReverse, REVERSE_RECLAIM_DELAY_MS)
        }
    }

    private val raiseAfterReverse = Runnable {
        val app = context ?: return@Runnable
        if (!inReverse && App.provide(app).commManager.isConnected) {
            app.sendBroadcast(Intent(AapService.ACTION_RAISE_PROJECTION).setPackage(app.packageName))
        }
    }

    private fun onKey(event: AdayoKey.Event) {
        val app = context ?: return
        // ★ (UserDefine) starts or ends a voice conversation while voice control is on.
        if (event.adayoKey == AdayoKey.KEY_STAR && VoicePrefs(app).enabled) {
            if (event.edge != AdayoKey.Edge.DOWN) VoiceAssistant.trigger()
            return
        }
        val virtual = AdayoKey.toKeyCode(event.adayoKey)
        val bindings = App.provide(app).settings.keyBindings
        val send = AdayoKey.sendCode(event.adayoKey, bindings)
        AppLog.i("CarAdayoReceiver: key ${event.adayoKey} ${event.edge} -> keycode $virtual, sends $send")
        if (event.edge != AdayoKey.Edge.UP) {
            showRawKey(app, "Adayo.CarManager", virtual, "adayo_key" to event.adayoKey.toString())
        }
        when (event.edge) {
            AdayoKey.Edge.DOWN -> handleKey(app, virtual, true, send, ROUTE)
            AdayoKey.Edge.UP -> handleKey(app, virtual, false, send, ROUTE)
            AdayoKey.Edge.CLICK -> handleClick(app, virtual, send, ROUTE)
        }
        // The firmware opens its own phone screen on this key; once it has, bring Android Auto back.
        if (event.edge != AdayoKey.Edge.DOWN && AdayoKey.reclaimsScreen(event.adayoKey, bindings) &&
            App.provide(app).commManager.isConnected
        ) {
            main.postDelayed({
                app.sendBroadcast(Intent(AapService.ACTION_RAISE_PROJECTION).setPackage(app.packageName))
            }, RECLAIM_DELAY_MS)
        }
    }

    private companion object {
        const val ROUTE = "carkey-adayo"
        // The firmware's screen opens a few hundred ms after the key; raise after it, not before.
        const val RECLAIM_DELAY_MS = 700L
        // shortcut: fixed delays around carmanager's own brightness reset; tune if a restore gets overridden.
        const val BACKLIGHT_RESTORE_MS = 1500L
        const val BACKLIGHT_SETTLE_MS = 2500L
        // The camera screen closes a moment after the gear leaves Reverse.
        const val REVERSE_RECLAIM_DELAY_MS = 1000L
    }
}
