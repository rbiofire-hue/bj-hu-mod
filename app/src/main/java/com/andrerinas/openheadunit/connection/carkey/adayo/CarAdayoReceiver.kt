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
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.andrerinas.openheadunit.aap.AapService
import com.andrerinas.openheadunit.connection.carkey.CarKeyReceiver
import com.andrerinas.openheadunit.input.AdayoKey
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.CarSignal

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
            AdayoKey.parseGear(mode, func, values)?.let { gear -> main.post { onGear(gear) } }
            return true
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder
            val ok = binder != null && call(binder, AdayoKey.TX_REGISTER) { writeStrongBinder(callback) }
            AppLog.i("CarAdayoReceiver: car service connected, key callback registered=$ok")
            binder?.let(::readLamp)?.let(::onLamp)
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
        } else {
            runCatching { app.unbindService(connection) }
            AppLog.w("CarAdayoReceiver: Adayo car service not found")
        }
    }

    override fun unregister() {
        val app = context ?: return
        context = null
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
    private fun readLamp(binder: IBinder): Boolean? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            binder.transact(AdayoKey.TX_GET_LAMP_STATE, data, reply, 0)
            reply.readException()
            AdayoKey.lampOn(reply.readInt())
        } catch (e: Exception) {
            AppLog.e("CarAdayoReceiver: reading the headlight state failed", e)
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun dimBacklight(binder: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            data.writeInt(0)
            binder.transact(AdayoKey.TX_SET_BACKLIGHT_LEVEL, data, reply, 0)
            reply.readException()
        } catch (e: Exception) {
            AppLog.e("CarAdayoReceiver: dimming the screen failed", e)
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
        // Dim to the lowest; carmanager clamps 0 to its minimum and restores the day level when the lights go off.
        if (on) service?.let(::dimBacklight)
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
        // The camera screen closes a moment after the gear leaves Reverse.
        const val REVERSE_RECLAIM_DELAY_MS = 1000L
    }
}
