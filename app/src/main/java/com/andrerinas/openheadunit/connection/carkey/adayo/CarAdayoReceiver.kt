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
import com.andrerinas.openheadunit.connection.carkey.CarKeyReceiver
import com.andrerinas.openheadunit.input.AdayoKey
import com.andrerinas.openheadunit.utils.AppLog

/**
 * Wheel keys on Adayo units, from a callback on `com.adayo.carmanager`'s exported car service.
 * Listening takes nothing from the factory apps, which keep acting on the keys as before.
 */
class CarAdayoReceiver : CarKeyReceiver {

    override val isSupported = true
    override val isSUNeeded = false

    private val main = Handler(Looper.getMainLooper())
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
            if (AdayoKey.isKey(mode, func, values)) main.post { onKey(mode, func, values) }
            return true
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder
            val ok = binder != null && call(binder, AdayoKey.TX_REGISTER) { writeStrongBinder(callback) }
            AppLog.i("CarAdayoReceiver: car service connected, key callback registered=$ok")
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

    private fun onKey(mode: Int, func: Int, values: IntArray?) {
        val app = context ?: return
        val event = AdayoKey.parse(mode, func, values)
        val raw = values!!
        AppLog.i("CarAdayoReceiver: key=${raw[1]} action=${raw[0]} -> ${event?.keyCode ?: "not mapped"}")
        if (raw[0] == 1 || event == null) {
            showRawKey(app, ROUTE, event?.keyCode ?: -1, "adayo_key" to raw[1].toString(), "adayo_action" to raw[0].toString())
        }
        if (event == null) return
        when (event.edge) {
            AdayoKey.Edge.DOWN -> handleKey(app, event.keyCode, true, source = ROUTE)
            AdayoKey.Edge.UP -> handleKey(app, event.keyCode, false, source = ROUTE)
            AdayoKey.Edge.CLICK -> handleClick(app, event.keyCode, source = ROUTE)
        }
    }

    private companion object {
        const val ROUTE = "carkey-adayo"
    }
}
