package com.andrerinas.openheadunit.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.os.Build
import com.andrerinas.openheadunit.utils.AppLog

/** Turns the head unit's Bluetooth on at every car start, for units whose firmware wakes with it off. */
object BluetoothAutoOn {
    @SuppressLint("MissingPermission")
    fun enable(trigger: String) {
        // From Android 13 an app can no longer switch Bluetooth on itself; enable() just returns false.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
            if (adapter.isEnabled) return
            AppLog.i("Bluetooth auto-on ($trigger): adapter was off, enable() returned ${adapter.enable()}")
        } catch (e: Exception) {
            AppLog.w("Bluetooth auto-on ($trigger): could not turn Bluetooth on: ${e.message}")
        }
    }
}
