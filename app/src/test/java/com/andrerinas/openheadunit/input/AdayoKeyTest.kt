package com.andrerinas.openheadunit.input

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdayoKeyTest {

    private fun key(action: Int, code: Int) = AdayoKey.parse(100, 1, intArrayOf(action, code))

    @Test
    fun `next press and release, as logged on a BJ30`() {
        assertEquals(AdayoKey.Event(4, KeyEvent.KEYCODE_MEDIA_NEXT, AdayoKey.Edge.DOWN), key(1, 4))
        assertEquals(AdayoKey.Event(4, KeyEvent.KEYCODE_MEDIA_NEXT, AdayoKey.Edge.UP), key(2, 4))
    }

    @Test
    fun `previous, voice and phone keys map`() {
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, key(1, 5)!!.keyCode)
        assertEquals(KeyEvent.KEYCODE_SEARCH, key(1, 2016)!!.keyCode)
        assertEquals(KeyEvent.KEYCODE_ENDCALL, key(1, 1001)!!.keyCode)
    }

    @Test
    fun `long press edges and click`() {
        assertEquals(AdayoKey.Edge.DOWN, key(4, 4)!!.edge)
        assertEquals(AdayoKey.Edge.UP, key(6, 4)!!.edge)
        assertEquals(AdayoKey.Edge.CLICK, key(3, 4)!!.edge)
    }

    @Test
    fun `volume stays with the unit`() {
        assertNull(key(1, 2011))
        assertNull(key(1, 2012))
        assertTrue(AdayoKey.isKey(100, 1, intArrayOf(1, 2011)))
    }

    @Test
    fun `other reports are not keys`() {
        assertNull(AdayoKey.parse(504, 713, intArrayOf(1)))
        assertNull(AdayoKey.parse(100, 2, intArrayOf(1, 4)))
        assertNull(AdayoKey.parse(100, 1, intArrayOf(1)))
        assertNull(AdayoKey.parse(100, 1, null))
        assertFalse(AdayoKey.isKey(100, 1, null))
        assertNull(key(9, 4))
    }

    @Test
    fun `client id is no ModeDef value`() {
        assertTrue(AdayoKey.CLIENT_ID > 124)
    }
}
