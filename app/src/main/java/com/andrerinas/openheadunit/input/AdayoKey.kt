package com.andrerinas.openheadunit.input

import android.view.KeyEvent

/**
 * Wheel keys on Adayo units (Autochips AC8x, e.g. BAIC BJ30). The MCU's keys reach only
 * `com.adayo.carmanager`, which hands them to callbacks registered on its exported car service as
 * `onDataChange(mode = 100, func = 1, data = [action, key])`. `com.adayo.system` then passes them
 * to the factory sources only, never as Android key events, so the callback is how an app hears them.
 */
object AdayoKey {

    const val CARMANAGER_PACKAGE = "com.adayo.carmanager"
    const val SERVICE_ACTION = "action.adayo.CARSERVICE"
    const val SERVICE_DESCRIPTOR = "com.adayo.aidl.ICarService"
    const val CALLBACK_DESCRIPTOR = "com.adayo.aidl.ICarCallBack"
    const val TX_REGISTER = 1
    const val TX_UNREGISTER = 3
    const val TX_ON_DATA_CHANGE = 1

    /** Our client id. A registration replaces any client with the same id, so it must not be a ModeDef value (0..124). */
    const val CLIENT_ID = 7001

    private const val MODE_MCU = 100
    private const val FUNC_KEY = 1

    // KeyDef actions
    private const val DOWN = 1
    private const val UP = 2
    private const val CLICKED = 3
    private const val LONG_DOWN = 4
    private const val LONG_UP = 6

    // KeyDef codes. Volume and mute stay with the unit, which already acts on them.
    private val KEYS = mapOf(
        4 to KeyEvent.KEYCODE_MEDIA_NEXT,
        5 to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        16 to KeyEvent.KEYCODE_MEDIA_NEXT, // seek up
        15 to KeyEvent.KEYCODE_MEDIA_PREVIOUS, // seek down
        18 to KeyEvent.KEYCODE_MEDIA_NEXT, // search up
        17 to KeyEvent.KEYCODE_MEDIA_PREVIOUS, // search down
        1 to KeyEvent.KEYCODE_MEDIA_PLAY,
        2 to KeyEvent.KEYCODE_MEDIA_PAUSE,
        2016 to KeyEvent.KEYCODE_SEARCH, // voice
        1000 to KeyEvent.KEYCODE_CALL, // answer
        1002 to KeyEvent.KEYCODE_CALL, // answer / hang up
        1001 to KeyEvent.KEYCODE_ENDCALL, // hang up
    )

    enum class Edge { DOWN, UP, CLICK }

    data class Event(val adayoKey: Int, val keyCode: Int, val edge: Edge)

    /** True for a wheel or panel key report, whether or not the key is mapped. */
    fun isKey(mode: Int, func: Int, data: IntArray?): Boolean =
        mode == MODE_MCU && func == FUNC_KEY && data != null && data.size >= 2

    /** The key event a car manager callback carries, or null for anything else or an unmapped key. */
    fun parse(mode: Int, func: Int, data: IntArray?): Event? {
        if (!isKey(mode, func, data)) return null
        val key = data!![1]
        val keyCode = KEYS[key] ?: return null
        val edge = when (data[0]) {
            DOWN, LONG_DOWN -> Edge.DOWN
            UP, LONG_UP -> Edge.UP
            CLICKED -> Edge.CLICK
            else -> return null
        }
        return Event(key, keyCode, edge)
    }
}
