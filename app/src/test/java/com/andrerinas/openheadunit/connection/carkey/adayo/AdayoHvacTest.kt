package com.andrerinas.openheadunit.connection.carkey.adayo

import org.junit.Assert.assertEquals
import org.junit.Test

class AdayoHvacTest {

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
    fun `fan steps stay within the levels the car reports while on`() {
        assertEquals(4, AdayoHvac.fanStep(3, up = true))
        assertEquals(AdayoHvac.FAN_MAX, AdayoHvac.fanStep(AdayoHvac.FAN_MAX, up = true))
        assertEquals(AdayoHvac.FAN_MIN, AdayoHvac.fanStep(AdayoHvac.FAN_MIN, up = false))
        // Climate off reports 1; a step down never sends below the lowest running level.
        assertEquals(AdayoHvac.FAN_MIN, AdayoHvac.fanStep(1, up = false))
    }

    @Test
    fun `temperature steps by one raw unit`() {
        assertEquals(17, AdayoHvac.tempStep(16, up = true))
        assertEquals(15, AdayoHvac.tempStep(16, up = false))
    }
}
