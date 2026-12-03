package com.andrerinas.openheadunit.input

import android.view.KeyEvent
import java.util.Locale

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

    /** Clear of NWD 1000+, Eryanet 2001+, BZ 3001+, BYD 4000+, Dynavin 5000+, Topway 6000+ and QF 7000+. */
    const val VIRTUAL_BASE = 10000
    private val VIRTUAL_RANGE = VIRTUAL_BASE until (VIRTUAL_BASE + 3000)

    /** ICarService.mcu_getLampState(): the headlight state now, as a [lampOn] value. */
    const val TX_GET_LAMP_STATE = 21
    /** ICarService.mcu_getCarSpeed() (km/h) and mcu_getCarGear() (McuDef.CarGear): the value now. */
    const val TX_GET_CAR_SPEED = 207
    const val TX_GET_CAR_GEAR = 209
    // sys_setBackLightLevel(int); carmanager keeps separate levels for headlights on and off.
    const val TX_SET_BACKLIGHT_LEVEL = 27
    /** sys_getBackLightLevel(): the level now. */
    const val TX_GET_BACKLIGHT_LEVEL = 32

    private const val MODE_MCU = 100
    private const val FUNC_KEY = 1
    private const val FUNC_LAMP_STATE = 5
    private const val FUNC_CAR_GEAR = 13
    private const val FUNC_CAR_SPEED = 11
    private const val MODE_SYSTEM = 102
    private const val FUNC_BACKLIGHT_LEVEL = 1

    /** KeyDef UserDefine: the ★ wheel button. */
    const val KEY_STAR = 2036

    /** McuDef.CarGear value for Reverse. */
    const val GEAR_REVERSE = 8

    // KeyDef actions
    private const val DOWN = 1
    private const val UP = 2
    private const val CLICKED = 3
    private const val LONG_DOWN = 4
    private const val LONG_UP = 6

    // KeyDef codes, named as the firmware names them.
    private val NAMES = mapOf(
        1 to "Play", 2 to "Pause", 4 to "Next", 5 to "Prev",
        15 to "SeekDown", 16 to "SeekUp", 17 to "SearchDown", 18 to "SearchUp",
        1000 to "Answer", 1001 to "Hangup", 1002 to "AnswerHangup", 1003 to "BT",
        2004 to "Enter", 2005 to "Return", 2006 to "Menu", 2007 to "Navi", 2008 to "Source",
        2011 to "VolumeUp", 2012 to "VolumeDown", 2014 to "Mute", 2016 to "Voice",
        2017 to "Media", 2019 to "Music", 2025 to "Home", 2026 to "MuteHangup",
        2032 to "BTMusic", 2036 to "UserDefine", 2048 to "VoiceWechat",
    )

    // Media, phone and voice only. The unit already acts on volume, mute, source and the rest.
    private val DEFAULTS = mapOf(
        4 to KeyEvent.KEYCODE_MEDIA_NEXT,
        5 to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        16 to KeyEvent.KEYCODE_MEDIA_NEXT,
        15 to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        18 to KeyEvent.KEYCODE_MEDIA_NEXT,
        17 to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        1 to KeyEvent.KEYCODE_MEDIA_PLAY,
        2 to KeyEvent.KEYCODE_MEDIA_PAUSE,
        2016 to KeyEvent.KEYCODE_SEARCH,
        1000 to KeyEvent.KEYCODE_CALL,
        1002 to KeyEvent.KEYCODE_CALL,
        1001 to KeyEvent.KEYCODE_ENDCALL,
    )

    // Keys the firmware answers by opening a screen of its own (phone: Bluetooth settings or dialer).
    private val OPENS_FACTORY_SCREEN = setOf(1000, 1001, 1002)

    /** A key bound to something else should take the screen back from the firmware's own screen. */
    fun reclaimsScreen(adayoKey: Int, bindings: Map<Int, InputAction>): Boolean =
        adayoKey in OPENS_FACTORY_SCREEN && sendCode(adayoKey, bindings) == toKeyCode(adayoKey)

    enum class Edge { DOWN, UP, CLICK }

    data class Event(val adayoKey: Int, val edge: Edge)

    /** The key report a car manager callback carries, or null for anything else. */
    fun parse(mode: Int, func: Int, data: IntArray?): Event? {
        if (mode != MODE_MCU || func != FUNC_KEY || data == null || data.size < 2) return null
        if (data[1] !in 1 until 3000) return null
        val edge = when (data[0]) {
            DOWN, LONG_DOWN -> Edge.DOWN
            UP, LONG_UP -> Edge.UP
            CLICKED -> Edge.CLICK
            else -> return null
        }
        return Event(data[1], edge)
    }

    /** Headlights from a McuDef.LampState value (1 off, 2 on); null for anything else. */
    fun lampOn(state: Int): Boolean? = when (state) {
        2 -> true
        1 -> false
        else -> null
    }

    /** A headlight report, `onDataChange(100, 5, [state])`, as on/off; null when this is not one. */
    fun parseLamp(mode: Int, func: Int, data: IntArray?): Boolean? =
        if (mode == MODE_MCU && func == FUNC_LAMP_STATE && data != null && data.isNotEmpty()) lampOn(data[0]) else null

    /** A gear report, `onDataChange(100, 13, [McuDef.CarGear])`; null when this is not one. */
    fun parseGear(mode: Int, func: Int, data: IntArray?): Int? =
        if (mode == MODE_MCU && func == FUNC_CAR_GEAR && data != null && data.isNotEmpty()) data[0] else null

    /** A speed report in km/h, `onDataChange(100, 11, [speed])`; null when this is not one. */
    fun parseSpeed(mode: Int, func: Int, data: IntArray?): Int? =
        if (mode == MODE_MCU && func == FUNC_CAR_SPEED && data != null && data.isNotEmpty()) data[0] else null

    /** A screen brightness change, `onDataChange(102, 1, [level])`; null when this is not one. */
    fun parseBacklight(mode: Int, func: Int, data: IntArray?): Int? =
        if (mode == MODE_SYSTEM && func == FUNC_BACKLIGHT_LEVEL && data != null && data.isNotEmpty()) data[0] else null

    fun toKeyCode(adayoKey: Int): Int = VIRTUAL_BASE + adayoKey

    fun adayoKeyOf(keyCode: Int): Int? = if (keyCode in VIRTUAL_RANGE) keyCode - VIRTUAL_BASE else null

    /** A bound key goes on as itself, so its binding matches. Else the default, else the virtual key. */
    fun sendCode(adayoKey: Int, bindings: Map<Int, InputAction>): Int {
        val virtual = toKeyCode(adayoKey)
        if (bindings[virtual].let { it != null && it != InputAction.None }) return virtual
        return DEFAULTS[adayoKey] ?: virtual
    }

    fun label(keyCode: Int): String? {
        val key = adayoKeyOf(keyCode) ?: return null
        return String.format(Locale.US, "Wheel %s (%d)", NAMES[key] ?: "key", key)
    }
}
