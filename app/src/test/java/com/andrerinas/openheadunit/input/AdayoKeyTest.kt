package com.andrerinas.openheadunit.input

import android.view.KeyEvent
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdayoKeyTest {

    private fun key(action: Int, code: Int) = AdayoKey.parse(100, 1, intArrayOf(action, code))

    @Test
    fun `next press and release, as logged on a BJ30`() {
        assertEquals(AdayoKey.Event(4, AdayoKey.Edge.DOWN), key(1, 4))
        assertEquals(AdayoKey.Event(4, AdayoKey.Edge.UP), key(2, 4))
    }

    @Test
    fun `long press edges and click`() {
        assertEquals(AdayoKey.Edge.DOWN, key(4, 4)!!.edge)
        assertEquals(AdayoKey.Edge.UP, key(6, 4)!!.edge)
        assertEquals(AdayoKey.Edge.CLICK, key(3, 4)!!.edge)
    }

    @Test
    fun `other reports are not keys`() {
        assertNull(AdayoKey.parse(504, 713, intArrayOf(1)))
        assertNull(AdayoKey.parse(100, 2, intArrayOf(1, 4)))
        assertNull(AdayoKey.parse(100, 1, intArrayOf(1)))
        assertNull(AdayoKey.parse(100, 1, null))
        assertNull(key(9, 4))
        assertNull(key(1, 0))
    }

    @Test
    fun `defaults send media, voice and phone keys`() {
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, AdayoKey.sendCode(4, emptyMap()))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, AdayoKey.sendCode(5, emptyMap()))
        assertEquals(KeyEvent.KEYCODE_SEARCH, AdayoKey.sendCode(2016, emptyMap()))
        assertEquals(KeyEvent.KEYCODE_ENDCALL, AdayoKey.sendCode(1001, emptyMap()))
    }

    @Test
    fun `an unmapped key goes on as its virtual code so it can be bound`() {
        assertEquals(12036, AdayoKey.sendCode(2036, emptyMap()))
        assertEquals(2036, AdayoKey.adayoKeyOf(12036))
        assertNull(AdayoKey.adayoKeyOf(KeyEvent.KEYCODE_MEDIA_NEXT))
    }

    @Test
    fun `a bound key goes on as itself so its binding matches`() {
        val bindings = mapOf(12036 to InputAction.AaKey(KeyEvent.KEYCODE_SEARCH))
        assertEquals(12036, AdayoKey.sendCode(2036, bindings))
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, AdayoKey.sendCode(4, mapOf(10004 to InputAction.None)))
    }

    @Test
    fun `only a rebound phone key takes the screen back`() {
        val bound = mapOf(11001 to InputAction.AaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertTrue(AdayoKey.reclaimsScreen(1001, bound))
        assertFalse(AdayoKey.reclaimsScreen(1001, emptyMap()))
        assertFalse(AdayoKey.reclaimsScreen(1001, mapOf(11001 to InputAction.None)))
        assertFalse(AdayoKey.reclaimsScreen(4, mapOf(10004 to InputAction.AaKey(KeyEvent.KEYCODE_SEARCH))))
    }

    @Test
    fun `labels name the wheel key`() {
        assertEquals("Wheel UserDefine (2036)", AdayoKey.label(12036))
        assertEquals("Wheel key (2999)", AdayoKey.label(12999))
        assertNull(AdayoKey.label(KeyEvent.KEYCODE_MEDIA_NEXT))
    }

    @Test
    fun `client id is no ModeDef value`() {
        assertTrue(AdayoKey.CLIENT_ID > 124)
    }

    @Test
    fun `headlight reports read as on and off`() {
        assertEquals(true, AdayoKey.parseLamp(100, 5, intArrayOf(2)))
        assertEquals(false, AdayoKey.parseLamp(100, 5, intArrayOf(1)))
        assertNull(AdayoKey.parseLamp(100, 5, intArrayOf(0)))
        assertNull(AdayoKey.parseLamp(100, 1, intArrayOf(2)))
        assertNull(AdayoKey.parseLamp(100, 5, intArrayOf()))
    }

    @Test
    fun `brightness reports read the level`() {
        assertEquals(35, AdayoKey.parseBacklight(102, 1, intArrayOf(35)))
        assertNull(AdayoKey.parseBacklight(100, 1, intArrayOf(35)))
        assertNull(AdayoKey.parseBacklight(102, 2, intArrayOf(35)))
        assertNull(AdayoKey.parseBacklight(102, 1, intArrayOf()))
    }

    @Test
    fun `gear reports read the gear`() {
        assertEquals(AdayoKey.GEAR_REVERSE, AdayoKey.parseGear(100, 13, intArrayOf(8)))
        assertNull(AdayoKey.parseGear(100, 5, intArrayOf(8)))
        assertNull(AdayoKey.parseGear(100, 13, null))
    }

    // Climate codes (AdayoHvac); kept in this class so the two test JVMs keep their class split.

    @Test
    fun `switches send 1 for on and 2 for off, like the factory panel`() {
        assertEquals(1, AdayoHvac.switchValue(true))
        assertEquals(2, AdayoHvac.switchValue(false))
    }

    @Test
    fun `seat levels send 1 to 3, and off sends 4`() {
        assertEquals(1, AdayoHvac.seatValue(1))
        assertEquals(3, AdayoHvac.seatValue(3))
        assertEquals(4, AdayoHvac.seatValue(0))
    }

    @Test
    fun `fan steps stay within the car's 0 to 8 levels`() {
        assertEquals(4, AdayoHvac.fanStep(3, up = true))
        assertEquals(AdayoHvac.FAN_MAX, AdayoHvac.fanStep(AdayoHvac.FAN_MAX, up = true))
        assertEquals(AdayoHvac.FAN_MIN, AdayoHvac.fanStep(AdayoHvac.FAN_MIN, up = false))
        // Panel fan 3 reads 4 (checked on the car); 1 is fan off.
        assertEquals(3, AdayoHvac.fanLevel(4))
        assertEquals(0, AdayoHvac.fanLevel(1))
        assertEquals(8, AdayoHvac.fanLevel(9))
    }

    @Test
    fun `temperature steps by one degree within the panel's range`() {
        assertEquals(23, AdayoHvac.tempStep(22, up = true))
        assertEquals(AdayoHvac.TEMP_MIN, AdayoHvac.tempStep(AdayoHvac.TEMP_MIN, up = false))
        assertEquals(AdayoHvac.TEMP_MAX, AdayoHvac.tempStep(AdayoHvac.TEMP_MAX, up = true))
    }
}
