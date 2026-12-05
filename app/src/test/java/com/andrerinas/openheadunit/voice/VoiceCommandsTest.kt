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

    @Test fun windowsAndSunshade() {
        assertEquals(Command(Action.WINDOW_CLOSE, 0), VoiceCommands.parse("please close all windows"))
        assertEquals(Command(Action.WINDOW_DRIVER_OPEN, 50), VoiceCommands.parse("open window half"))
        assertEquals(Command(Action.SUNSHADE_SET, 0), VoiceCommands.parse("close the sun shade"))
        // Voice never opens a passenger or rear window (rr 2026-12-04).
        assertTrue(VoiceCommands.PHRASES.none { it.second.action == Action.WINDOW_DRIVER_OPEN && "passenger" in it.first })
    }

    @Test fun nothingUseful() {
        assertNull(VoiceCommands.parse("[unk]"))
        assertNull(VoiceCommands.parse(""))
    }

    @Test fun wake() {
        assertTrue(VoiceCommands.isWakeExact("hello bee jay"))
        assertFalse(VoiceCommands.isWakeExact("[unk] hi bee jay")) // part of longer speech: not a wake-up
        assertFalse(VoiceCommands.isWakeExact("bee jay"))
        assertTrue(VoiceCommands.isStopExact("stop"))
        assertFalse(VoiceCommands.isStopExact("hi bee jay"))
    }

    @Test fun everyPhraseParsesToItself() {
        VoiceCommands.PHRASES.forEach { (phrase, cmd) -> assertEquals(phrase, cmd, VoiceCommands.parse(phrase)) }
    }
}
