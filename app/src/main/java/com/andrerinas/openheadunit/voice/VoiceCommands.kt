package com.andrerinas.openheadunit.voice

/**
 * Everything voice control can do in the car, shared by Gemini (online) and the fixed offline phrases.
 * [value] is a level, degrees or a volume step where the action takes one.
 */
enum class Action {
    FAN_SET, FAN_UP, FAN_DOWN,
    AC_ON, AC_OFF, POWER_ON, POWER_OFF, AUTO_ON, AUTO_OFF,
    TEMP_SET, TEMP_UP, TEMP_DOWN, TEMP_DRIVER, TEMP_PASSENGER, SYNC_ON, SYNC_OFF,
    MODE_FACE, MODE_FACE_FEET, MODE_FEET, MODE_FEET_SCREEN, MODE_SCREEN,
    DEFROST_ON, DEFROST_OFF, RECIRCULATE, FRESH_AIR,
    SEAT_HEAT_DRIVER, SEAT_HEAT_PASSENGER, SEAT_COOL_DRIVER, SEAT_COOL_PASSENGER,
    WHEEL_HEAT_ON, WHEEL_HEAT_OFF,
    VOLUME_SET, VOLUME_UP, VOLUME_DOWN,
    MEDIA_PLAY, MEDIA_PAUSE, MEDIA_NEXT, MEDIA_PREVIOUS, TIME,
    BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_SET, AMBIENCE_SET, TIMER,
    SCENE_HOT, SCENE_COLD, SCENE_DEFOG, THEME_SET,
    /** value = percent open (default 100). Only the driver's window opens by voice (rr 2026-12-04). */
    WINDOW_DRIVER_OPEN,
    /** value = which: 0 all (default), 1 driver, 2 passenger, 3 rear left, 4 rear right. */
    WINDOW_CLOSE,
    /** value = percent open, 0 closes (default 100). */
    SUNSHADE_SET,
    SPY_MODE, STATUS, END_CONVERSATION,
    /** "Yes" to the welcome's cooling offer; means nothing otherwise. */
    YES,
}

data class Command(val action: Action, val value: Int? = null)

/**
 * The offline phrase list. To change what can be said without internet, edit [PHRASES] (and
 * [WAKE_PHRASES] for the wake word): each line is the words to say and what they do. Words must be
 * plain lower-case English that the offline speech model knows; numbers are written as words.
 */
object VoiceCommands {

    /** "Hi BJ" / "Hello BJ": the speech model spells the letters as these words. */
    val WAKE_PHRASES = listOf("hi bee jay", "hello bee jay", "hey bee jay", "hi b j", "hello b j", "hey b j")

    private val NUMBERS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        "twenty", "twenty one", "twenty two", "twenty three", "twenty four", "twenty five", "twenty six",
        "twenty seven", "twenty eight", "twenty nine", "thirty", "thirty one", "thirty two",
    )

    private fun numberWord(n: Int) = NUMBERS[n]

    /** The panel's ambience colours, in the order of the strip's AMB list (assets/climate/strip.html). */
    val AMBIENCE = listOf("champagne", "ivory", "glacier", "amber", "jade", "rose", "sapphire", "claret", "orange")

    val PHRASES: List<Pair<String, Command>> = buildList {
        add("fan up" to Command(Action.FAN_UP))
        add("fan down" to Command(Action.FAN_DOWN))
        add("fan off" to Command(Action.FAN_SET, 0))
        for (n in 1..8) add("fan ${numberWord(n)}" to Command(Action.FAN_SET, n))
        add("a c on" to Command(Action.AC_ON))
        add("a c off" to Command(Action.AC_OFF))
        add("air conditioning on" to Command(Action.AC_ON))
        add("air conditioning off" to Command(Action.AC_OFF))
        add("power on" to Command(Action.POWER_ON))
        add("power off" to Command(Action.POWER_OFF))
        add("climate on" to Command(Action.POWER_ON))
        add("climate off" to Command(Action.POWER_OFF))
        add("temperature up" to Command(Action.TEMP_UP))
        add("temperature down" to Command(Action.TEMP_DOWN))
        add("warmer" to Command(Action.TEMP_UP))
        add("cooler" to Command(Action.TEMP_DOWN))
        add("sync on" to Command(Action.SYNC_ON))
        add("sync off" to Command(Action.SYNC_OFF))
        for (n in 16..32) add("temperature ${numberWord(n)}" to Command(Action.TEMP_SET, n))
        add("face" to Command(Action.MODE_FACE))
        add("feet" to Command(Action.MODE_FEET))
        add("screen" to Command(Action.MODE_SCREEN))
        add("windscreen" to Command(Action.MODE_SCREEN))
        add("feet and screen" to Command(Action.MODE_FEET_SCREEN))
        add("face and feet" to Command(Action.MODE_FACE_FEET))
        add("defrost" to Command(Action.DEFROST_ON))
        add("defrost on" to Command(Action.DEFROST_ON))
        add("defrost off" to Command(Action.DEFROST_OFF))
        add("recirculate" to Command(Action.RECIRCULATE))
        add("fresh air" to Command(Action.FRESH_AIR))
        add("auto" to Command(Action.AUTO_ON))
        add("auto on" to Command(Action.AUTO_ON))
        add("auto off" to Command(Action.AUTO_OFF))
        add("seat heat on" to Command(Action.SEAT_HEAT_DRIVER, 3))
        add("seat heat off" to Command(Action.SEAT_HEAT_DRIVER, 0))
        add("seat cooling on" to Command(Action.SEAT_COOL_DRIVER, 3))
        add("seat cooling off" to Command(Action.SEAT_COOL_DRIVER, 0))
        add("steering wheel heat on" to Command(Action.WHEEL_HEAT_ON))
        add("steering wheel heat off" to Command(Action.WHEEL_HEAT_OFF))
        add("volume up" to Command(Action.VOLUME_UP))
        add("volume down" to Command(Action.VOLUME_DOWN))
        add("activate spy mode" to Command(Action.SPY_MODE))
        add("play music" to Command(Action.MEDIA_PLAY))
        add("pause music" to Command(Action.MEDIA_PAUSE))
        add("stop music" to Command(Action.MEDIA_PAUSE))
        add("next song" to Command(Action.MEDIA_NEXT))
        add("previous song" to Command(Action.MEDIA_PREVIOUS))
        add("what time is it" to Command(Action.TIME))
        add("brighter" to Command(Action.BRIGHTNESS_UP))
        add("dim the screen" to Command(Action.BRIGHTNESS_DOWN))
        add("darker" to Command(Action.BRIGHTNESS_DOWN))
        for ((i, name) in AMBIENCE.withIndex()) add("color $name" to Command(Action.AMBIENCE_SET, i))
        for (n in listOf(1, 2, 3, 5, 10, 15, 20, 30)) add("timer ${numberWord(n)} minute${if (n == 1) "" else "s"}" to Command(Action.TIMER, n))
        add("i am hot" to Command(Action.SCENE_HOT))
        add("i am cold" to Command(Action.SCENE_COLD))
        add("defog" to Command(Action.SCENE_DEFOG))
        add("cool it down" to Command(Action.SCENE_HOT))
        for (p in listOf("yes", "yes please")) add(p to Command(Action.YES))
        add("dark mode" to Command(Action.THEME_SET, 2))
        add("night mode" to Command(Action.THEME_SET, 2))
        add("light mode" to Command(Action.THEME_SET, 1))
        add("day mode" to Command(Action.THEME_SET, 1))
        add("automatic mode" to Command(Action.THEME_SET, 0))
        for (p in listOf("thank you", "thanks", "that is all", "stop", "goodbye", "cancel")) add(p to Command(Action.END_CONVERSATION))
        add("spy mode" to Command(Action.SPY_MODE))
        add("open my window" to Command(Action.WINDOW_DRIVER_OPEN, 100))
        add("open the window" to Command(Action.WINDOW_DRIVER_OPEN, 100))
        add("open window" to Command(Action.WINDOW_DRIVER_OPEN, 100))
        add("open window half" to Command(Action.WINDOW_DRIVER_OPEN, 50))
        add("open window a little" to Command(Action.WINDOW_DRIVER_OPEN, 20))
        // Percent steps, "open window thirty percent" (rr 2026-12-05: windows go to any percentage).
        val tens = listOf("ten", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
        for ((i, w) in tens.withIndex()) {
            add("open window $w percent" to Command(Action.WINDOW_DRIVER_OPEN, (i + 1) * 10))
            add("open sun shade $w percent" to Command(Action.SUNSHADE_SET, (i + 1) * 10))
        }
        add("close my window" to Command(Action.WINDOW_CLOSE, 1))
        add("close window" to Command(Action.WINDOW_CLOSE, 1))
        add("close the window" to Command(Action.WINDOW_CLOSE, 1))
        add("close all windows" to Command(Action.WINDOW_CLOSE, 0))
        add("close the windows" to Command(Action.WINDOW_CLOSE, 0))
        add("close windows" to Command(Action.WINDOW_CLOSE, 0))
        add("close passenger window" to Command(Action.WINDOW_CLOSE, 2))
        add("open sun shade" to Command(Action.SUNSHADE_SET, 100))
        add("open the sun shade" to Command(Action.SUNSHADE_SET, 100))
        add("open sun shade half" to Command(Action.SUNSHADE_SET, 50))
        add("open the sun shade half" to Command(Action.SUNSHADE_SET, 50))
        add("close sun shade" to Command(Action.SUNSHADE_SET, 0))
        add("close the sun shade" to Command(Action.SUNSHADE_SET, 0))
    }

    /** What the offline recogniser may hear while waiting for a command; anything else comes out as [unk]. */
    val commandGrammar: List<String> get() = PHRASES.map { it.first } + "[unk]"

    val wakeGrammar: List<String> get() = WAKE_PHRASES + STOP_PHRASES + "[unk]"

    /** Said while BJ is talking: stop the reply (the wake phrase instead stops it and listens again). */
    val STOP_PHRASES = listOf("stop", "stop it", "be quiet", "quiet")

    /** The command [heard] names, or null; [heard] is the recogniser's text (lower case, words split by spaces). */
    fun parse(heard: String): Command? {
        val text = heard.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return null
        // The longest phrase inside what was heard, so "feet and screen" wins over "feet" and "screen".
        return PHRASES.filter { (phrase, _) -> " $text ".contains(" $phrase ") }
            .maxByOrNull { it.first.length }?.second
    }

    /** The whole of [heard] is a wake phrase, not just part of it. */
    fun isWakeExact(heard: String): Boolean = heard.trim().replace(Regex("\\s+"), " ") in WAKE_PHRASES

    fun isStopExact(heard: String): Boolean = heard.trim().replace(Regex("\\s+"), " ") in STOP_PHRASES
}
