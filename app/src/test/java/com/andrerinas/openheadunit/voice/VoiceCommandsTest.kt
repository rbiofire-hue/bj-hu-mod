package com.andrerinas.openheadunit.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandsTest {

    @Test fun longestPhraseWins() {
        assertEquals(Command(Action.MODE_FEET_SCREEN), VoiceCommands.parse("feet and screen"))
        assertEquals(Command(Action.MODE_FEET), VoiceCommands.parse("feet"))
    }

    @Test fun numbers() {
        assertEquals(Command(Action.FAN_SET, 3), VoiceCommands.parse("fan three"))
        assertEquals(Command(Action.TEMP_SET, 22), VoiceCommands.parse("temperature twenty two"))
        assertEquals(Command(Action.TEMP_SET, 20), VoiceCommands.parse("temperature twenty"))
    }

    @Test fun spyMode() {
        assertEquals(Action.SPY_MODE, VoiceCommands.parse("activate spy mode")?.action)
    }

    @Test fun nothingUseful() {
        assertNull(VoiceCommands.parse("[unk]"))
        assertNull(VoiceCommands.parse(""))
    }

    @Test fun wake() {
        assertTrue(VoiceCommands.isWake("hello bee jay"))
        assertTrue(VoiceCommands.isWake("[unk] hi bee jay"))
        assertFalse(VoiceCommands.isWake("bee jay"))
        assertTrue(VoiceCommands.isWake("hey agent are"))
        assertFalse(VoiceCommands.isWake("agent"))
    }

    @Test fun everyPhraseParsesToItself() {
        VoiceCommands.PHRASES.forEach { (phrase, cmd) -> assertEquals(phrase, cmd, VoiceCommands.parse(phrase)) }
    }
}
