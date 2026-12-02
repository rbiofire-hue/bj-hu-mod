package com.andrerinas.openheadunit.utils

import android.content.Context
import android.provider.Settings as SystemSettings

/** The car's headlight (ILL+) signal for the Car Headlight Signal modes: 0 = off, non-zero = on, -1 = unknown. */
object CarSignal {

    /** Sent inside the app when a car service reports a new headlight state. */
    const val ACTION_CHANGED = "com.andrerinas.openheadunit.CAR_SIGNAL_CHANGED"

    /** Headlights as the Adayo car service reports them; null until it does. */
    @Volatile
    var adayoLamp: Boolean? = null

    /** Gear (Adayo McuDef.CarGear: 8 R, 9 P, 10 N, 11 D) and speed in km/h; null until the car reports them. */
    @Volatile
    var gear: Int? = null

    @Volatile
    var speedKmh: Int? = null

    fun read(context: Context): Int = adayoLamp?.let { if (it) 1 else 0 }
        ?: try {
            SystemSettings.System.getInt(context.contentResolver, "car_mode")
        } catch (_: Exception) { -1 }
}
