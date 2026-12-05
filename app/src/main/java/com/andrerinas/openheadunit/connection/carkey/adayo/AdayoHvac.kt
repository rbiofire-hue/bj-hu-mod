package com.andrerinas.openheadunit.connection.carkey.adayo

import android.os.IBinder
import android.os.Parcel
import com.andrerinas.openheadunit.utils.AppLog

/**
 * Climate control on Adayo units (BAIC BJ30E), through `com.adayo.system`'s CanbusService.
 * The service is registered in ServiceManager without a permission check; its `getBinder(501)` is the
 * IHvac the factory A/C panel itself uses. Codes and values below were read from the car's own log
 * (`CanBus_HvacBAIC_B50X: handleCmd`) while pressing the factory panel.
 */
object AdayoHvac {

    const val SERVICE = "com.adayo.service.CanbusService"
    private const val CANBUS_DESCRIPTOR = "com.adayo.project.aidl.ICanbusService"
    private const val HVAC_DESCRIPTOR = "com.adayo.project.aidl.IHvac"
    private const val TX_GET_BINDER = 1
    private const val TX_SEND_CMD = 3
    private const val TX_GET_INT = 4
    private const val MODE_HVAC = 501
    // ICarset (body: windows, lamps, ...) has the same calls as IHvac.
    private const val CARSET_DESCRIPTOR = "com.adayo.project.aidl.ICarset"
    private const val MODE_CARSET = 502

    /** Carset status (getInt) ids, from CarsetBAIC_B50X: front left/right, rear left/right window, sunshade, sunroof position. */
    val CARSET_STATUS = listOf("Win FL" to 302, "Win FR" to 303, "Win RL" to 304, "Win RR" to 305, "Sunshade" to 306, "Sunroof" to 307)

    // Carset requests (CarsetBAIC_B50X.handleCmd). Value scales are not known yet; the Climate test tries a few.
    const val CARSET_WIN_FRONT_LEFT = 604
    const val CARSET_WIN_FRONT_RIGHT = 605
    const val CARSET_WIN_REAR_LEFT = 606
    const val CARSET_WIN_REAR_RIGHT = 607
    /** Window target position: 1 = closed, 200 = fully open (rr's test 2026-12-05); 0 = no request. */
    const val WIN_CLOSED = 1
    const val WIN_FULL = 200
    /** All windows: value = position | 0xF00 (WinPosition.ALL). */
    const val CARSET_WIN_ALL = 608
    const val CARSET_WIN_ALL_FLAG = 0xF00
    /** Sunshade (rr wants only the shade, not the glass roof, 2026-12-04); 4-bit position. */
    const val CARSET_SUNSHADE = 610
    /** Sunshade position: 1 = closed; rr 2026-12-05: 10 is not quite open and 12 / 15 do nothing, so 11 is taken as fully open. */
    const val SHADE_CLOSED = 1
    const val SHADE_FULL = 11

    // getInt ids (status) and sendCmd requests (commands).
    const val ID_FAN = 1
    const val ID_AC = 2
    const val ID_POWER = 3
    // The service calls 4/112 "right" and 6/113 "left"; on rr's left-hand-drive BJ30E the Climate test confirmed 113/6 = driver (2026-12-04).
    const val ID_TEMP_PASSENGER = 4
    const val ID_AUTO = 5
    const val ID_TEMP_DRIVER = 6
    const val ID_ION = 10
    const val ID_DEFROST = 12
    const val ID_RECIRC = 13
    const val ID_SYNC = 7
    /** Air distribution status, 3 bits: one higher than the command, 2..6 = Face .. Screen (rr's Climate test 2026-12-05: Air 1 reads 2). */
    const val ID_DISTRIBUTION = 14
    const val ID_QUICK_COOL = 31
    const val ID_QUICK_HEAT = 32
    const val ID_MAX = 35
    const val ID_SEAT_HEAT_RIGHT = 71
    const val ID_SEAT_HEAT_LEFT = 72
    const val ID_SEAT_COOL_RIGHT = 74
    const val ID_SEAT_COOL_LEFT = 75
    const val ID_OUTSIDE = 76
    const val ID_INSIDE = 77

    const val REQ_AC = 101
    const val REQ_AUTO = 102
    const val REQ_DEFROST = 103
    const val REQ_POWER = 106
    const val REQ_MAX = 108
    const val REQ_ION = 109
    const val REQ_FAN = 111
    const val REQ_TEMP_DRIVER = 113
    const val REQ_TEMP_PASSENGER = 112
    /** Or'd into a temperature request, it sets both sides in one CAN frame (HvacBAIC_B50X.HumAcRiTSet). */
    const val TEMP_BOTH_SIDES = 0x300
    const val REQ_SYNC = 107
    const val REQ_DISTRIBUTION = 115
    const val REQ_SEAT_HEAT_RIGHT = 131
    const val REQ_SEAT_HEAT_LEFT = 132
    const val REQ_SEAT_COOL_RIGHT = 133
    const val REQ_SEAT_COOL_LEFT = 134
    /** The car reports no rear-defrost state that we know of. */
    const val REQ_REAR_DEFROST = 122

    /** Switches take (and report) 1 for on, 2 for off. */
    /** Strip mode index 0..4 (Face, Face + Feet, Feet, Feet + Screen, Screen) from the [ID_DISTRIBUTION] status. */
    fun modeIndex(status: Int) = (status - 2).coerceIn(0, 4)

    fun switchValue(on: Boolean) = if (on) 1 else 2

    /** Seat heat and cooling report 0 for off; the command takes 4 for off and 1..3 for a level. */
    fun seatValue(level: Int) = if (level in 1..3) level else 4

    /** One fan step from [raw]; raw is the panel's level plus one (1 = fan off, 9 = level 8). */
    fun fanStep(raw: Int, up: Boolean) = (raw + if (up) 1 else -1).coerceIn(FAN_MIN, FAN_MAX)

    /** The fan level the car's panel shows, 0 (off) to 8. */
    fun fanLevel(raw: Int) = (raw - 1).coerceIn(0, FAN_MAX - 1)

    /** One temperature step from [raw]; raw is whole degrees C, as the panel shows. */
    // shortcut: 16..32 °C assumed; widen if the car's panel goes further.
    fun tempStep(raw: Int, up: Boolean) = (raw + if (up) 1 else -1).coerceIn(TEMP_MIN, TEMP_MAX)

    const val FAN_MIN = 1
    const val FAN_MAX = 9
    const val TEMP_MIN = 16
    const val TEMP_MAX = 32

    /** The IHvac binder, or null when this unit has no CanbusService. */
    fun connect(): IBinder? = connect(MODE_HVAC)

    /** The ICarset binder, or null when this unit has no CanbusService. */
    fun connectCarset(): IBinder? = connect(MODE_CARSET)

    fun sendCarset(carset: IBinder, req: Int, value: Int): Boolean = synchronized(sendLock) {
        AppLog.i("AdayoHvac: carset sendCmd $req = $value")
        transact(carset, CARSET_DESCRIPTOR, TX_SEND_CMD, { writeInt(req); writeInt(value) }) { true } ?: false
    }

    fun getCarset(carset: IBinder, id: Int): Int? = transact(carset, CARSET_DESCRIPTOR, TX_GET_INT, { writeInt(id) }) { readInt() }

    private fun connect(mode: Int): IBinder? = try {
        // ServiceManager is hidden API; on Android 9 getService is on the allowed (light grey) list.
        val canbus = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, SERVICE) as IBinder?
        canbus?.let { transact(it, CANBUS_DESCRIPTOR, TX_GET_BINDER, { writeInt(mode) }) { readStrongBinder() } }
    } catch (e: Exception) {
        AppLog.e("AdayoHvac: CanbusService not reachable", e)
        null
    }

    fun get(hvac: IBinder, id: Int): Int? = transact(hvac, HVAC_DESCRIPTOR, TX_GET_INT, { writeInt(id) }) { readInt() }

    private val sendLock = Object()
    private var lastSend = 0L

    /** Commands go out at least [SEND_GAP_MS] apart: the car dropped the second of two sent 1 ms apart (rr's log 2026-12-04). */
    fun send(hvac: IBinder, req: Int, value: Int): Boolean = synchronized(sendLock) {
        val wait = lastSend + SEND_GAP_MS - android.os.SystemClock.elapsedRealtime()
        if (wait > 0) Thread.sleep(wait)
        AppLog.i("AdayoHvac: sendCmd $req = $value")
        val ok = transact(hvac, HVAC_DESCRIPTOR, TX_SEND_CMD, { writeInt(req); writeInt(value) }) { true } ?: false
        lastSend = android.os.SystemClock.elapsedRealtime()
        ok
    }

    // shortcut: 200 ms guessed (the car's own panel never sends faster than about 2 a second); shorten if voice scenes feel slow.
    private const val SEND_GAP_MS = 200L

    private fun <T> transact(binder: IBinder, descriptor: String, code: Int, args: Parcel.() -> Unit, read: Parcel.() -> T): T? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            data.args()
            binder.transact(code, data, reply, 0)
            reply.readException()
            reply.read()
        } catch (e: Exception) {
            AppLog.e("AdayoHvac: call $code on $descriptor failed", e)
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
