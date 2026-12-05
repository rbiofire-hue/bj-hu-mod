package com.andrerinas.openheadunit.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.andrerinas.openheadunit.decoder.audio.MicRecorder
import com.andrerinas.openheadunit.utils.AppLog
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

/**
 * "Hi BJ" voice control for the climate, built into the app (no Google Play Services).
 *
 * One microphone loop feeds one control thread. While idle, an offline recogniser (Vosk) listens only for
 * the wake words. After "Hi BJ" (or the ★ wheel button) the request goes to Gemini Live when there is
 * internet; the same audio also goes to the offline recogniser with the fixed command list, so a slow or
 * missing connection falls back to it without asking the driver to repeat. While a reply plays, nothing is
 * sent up, so the car's own speakers cannot talk over the driver (no talk-over interrupt yet).
 */
object VoiceAssistant {

    private enum class Phase { WAKE, LISTEN, REPLY }

    private const val RATE = 16_000
    private const val CHUNK_BYTES = 3_200 // 100 ms
    private const val SPEECH_PEAK = 2_500
    private const val FIRST_LISTEN_MS = 7_000L
    private const val FOLLOW_UP_MS = 5_000L
    private const val MAX_FOLLOW_UPS = 3
    private const val MAX_UTTERANCE_MS = 12_000L
    private const val ENERGY_END_MS = 800L
    private const val GEMINI_TIMEOUT_MS = 8_000L
    private const val GUIDANCE_HOLD_MS = 2_000L
    private const val CHIME_SKIP_MS = 400L
    private const val MEMORY_MS = 10 * 60_000L

    private var app: Context? = null
    private lateinit var ctl: Handler
    private var micThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var micWanted = false
    @Volatile private var yielded = false
    @Volatile private var micOpen = false
    @Volatile private var micSource = MediaRecorder.AudioSource.MIC

    // Everything below is touched on the control thread only.
    private var phase = Phase.WAKE
    private var prefs: VoicePrefs? = null
    private var actions: ClimateActions? = null
    private var model: Any? = null // org.vosk.Model, kept untyped so devices below Android 5 never load Vosk
    private var wakeRec: Any? = null
    private var cmdRec: Any? = null
    private var gemini: GeminiLive? = null
    private var player: Player? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var followUp = false
    private var followUps = 0
    private var listenStart = 0L
    private var ignoreUntil = 0L
    private var speechSeen = false
    private var lastLoud = 0L
    private var offlineText: String? = null
    private var heard: String? = null
    private var gotResponse = false
    private var endAfterReply = false
    private var conversation = 0
    private val pending = ArrayList<ByteArray>()
    /** The last thing the driver said, saved as voice-last.wav for troubleshooting (adb pull). */
    private val lastUtterance = java.io.ByteArrayOutputStream()
    private val memory = ArrayList<Pair<Long, String>>()
    private var focus: Any? = null

    // --- Public API (any thread) ---

    fun start(context: Context) {
        val appContext = context.applicationContext
        if (!VoicePrefs(appContext).enabled) return
        synchronized(this) {
            if (running) return
            app = appContext
            if (!::ctl.isInitialized) ctl = Handler(HandlerThread("voice-control").apply { start() }.looper)
            running = true
            // Same input as Android Auto's mic (BJ30E default: MIC); VOICE_RECOGNITION came out unintelligible on the BJ30E.
            micSource = when (com.andrerinas.openheadunit.utils.Settings(appContext).micInputSource) {
                2 -> MediaRecorder.AudioSource.VOICE_RECOGNITION
                3 -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
                else -> MediaRecorder.AudioSource.MIC
            }
        }
        ctl.post { init(appContext) }
        micThread = Thread(::micLoop, "voice-mic").apply { start() }
        AppLog.i("VoiceAssistant: started (mic source $micSource)")
    }

    fun stop() {
        synchronized(this) {
            if (!running) return
            running = false
        }
        ctl.post {
            endConversation(quiet = true)
            tts?.shutdown(); tts = null; ttsReady = false
            releaseVosk()
            micWanted = false
        }
        AppLog.i("VoiceAssistant: stopped")
    }

    /** Settings changed: start over with the new ones. */
    fun restart(context: Context) {
        if (!::ctl.isInitialized) { start(context); return }
        stop()
        ctl.postDelayed({ start(context) }, 500)
    }

    /** The welcome found a hot cabin and asked "Shall I cool it down?": listen for the answer. */
    fun offerCooling() {
        if (!running) return
        ctl.post {
            if (phase != Phase.WAKE) return@post
            coolOffer = true
            beginConversation()
            app?.let { VoicePill.show(it, "Cabin is hot. Say \"yes\" to cool it down.") }
        }
    }

    /** The ★ wheel button: start a conversation, or end the one going on. */
    @Volatile private var coolOffer = false


    fun trigger() {
        if (!running) return
        ctl.post { if (phase == Phase.WAKE) beginConversation() else endConversation() }
    }

    /** Android Auto wants the microphone (Google Assistant, calls): let go of it until [resumeMic]. Blocks briefly. */
    fun yieldMic() {
        if (!running) return
        yielded = true
        val until = SystemClock.uptimeMillis() + 500
        while (micOpen && SystemClock.uptimeMillis() < until) Thread.sleep(20)
    }

    fun resumeMic() {
        yielded = false
    }

    // --- Microphone thread ---

    @SuppressLint("MissingPermission")
    private fun micLoop() {
        var record: AudioRecord? = null
        var silentChunks = 0
        var wasBusy = false
        val audio = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        while (running) {
            val busy = yielded || inCall(audio)
            if (busy != wasBusy) { wasBusy = busy; AppLog.i("VoiceAssistant: microphone ${if (busy) "handed over (call or Android Auto)" else "back"}") }
            if (busy || !micWanted) {
                record?.let { r -> runCatching { r.stop() }; r.release() }
                record = null
                micOpen = false
                if (busy) ctl.post { if (phase != Phase.WAKE) endConversation(quiet = true) }
                Thread.sleep(250)
                continue
            }
            if (record == null) {
                record = try {
                    val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    AudioRecord(micSource, RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK_BYTES * 4)).also {
                        if (it.state != AudioRecord.STATE_INITIALIZED) { it.release(); throw IllegalStateException("not initialised") }
                        it.startRecording()
                    }
                } catch (e: Exception) {
                    AppLog.w("VoiceAssistant: microphone not available: ${e.message}")
                    Thread.sleep(3_000)
                    continue
                }
                micOpen = true
                silentChunks = 0
            }
            val buf = ByteArray(CHUNK_BYTES)
            val n = record.read(buf, 0, buf.size)
            if (n <= 0) { Thread.sleep(50); continue }
            // Some BAIC units record pure silence from the plain sources; VOICE_COMMUNICATION works there.
            if (micSource != MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                silentChunks = if (peak(buf) < 8) silentChunks + 1 else -1_000_000
                if (silentChunks >= 30) {
                    AppLog.w("VoiceAssistant: microphone gives only silence, switching to the voice call source")
                    micSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION
                    record.release()
                    record = null
                    continue
                }
            }
            ctl.post { onAudio(buf, n) }
        }
        record?.let { r -> runCatching { r.stop() }; r.release() }
        micOpen = false
    }

    private fun inCall(audio: AudioManager?): Boolean {
        val mode = audio?.mode ?: return false
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE ||
            (mode == AudioManager.MODE_IN_COMMUNICATION && !MicRecorder.holdsCommunicationMode)
    }

    // --- Control thread ---

    private fun init(context: Context) {
        prefs = VoicePrefs(context)
        actions = ClimateActions(context)
        tts = TextToSpeech(context) { status ->
            ctl.post {
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) tts?.language = Locale.UK
            }
        }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) { ctl.post { afterReply(id?.toIntOrNull()) } }
                @Deprecated("old API") override fun onError(id: String?) { ctl.post { afterReply(id?.toIntOrNull()) } }
            })
        }
        loadVosk(context)
        updateMicWanted()
    }

    private fun loadVosk(context: Context) {
        if (Build.VERSION.SDK_INT < 21 || !OfflineModel.isReady(context)) {
            AppLog.i("VoiceAssistant: offline speech pack not installed; online only, ★ button to start")
            return
        }
        try {
            val m = org.vosk.Model(OfflineModel.dir(context).absolutePath)
            model = m
            wakeRec = org.vosk.Recognizer(m, RATE.toFloat(), JSONArray(VoiceCommands.wakeGrammar).toString())
            cmdRec = org.vosk.Recognizer(m, RATE.toFloat(), JSONArray(VoiceCommands.commandGrammar).toString())
            AppLog.i("VoiceAssistant: offline speech ready")
        } catch (t: Throwable) {
            AppLog.e("VoiceAssistant: offline speech failed to load", t)
            releaseVosk()
        }
    }

    private fun releaseVosk() {
        (wakeRec as? org.vosk.Recognizer)?.close()
        (cmdRec as? org.vosk.Recognizer)?.close()
        (model as? org.vosk.Model)?.close()
        wakeRec = null; cmdRec = null; model = null
    }

    private fun updateMicWanted() {
        micWanted = running && (phase != Phase.WAKE || (prefs?.wakeWord == true && wakeRec != null))
    }

    private fun onAudio(buf: ByteArray, n: Int) {
        when (phase) {
            Phase.WAKE -> (wakeRec as? org.vosk.Recognizer)?.let { r ->
                // Android Auto's voice (directions, Assistant) is playing, or just was: don't listen to the speakers.
                if (SystemClock.elapsedRealtime() - com.andrerinas.openheadunit.aap.AapAudio.guidanceAt < GUIDANCE_HOLD_MS) { r.reset(); return }
                // Only a finished utterance that is nothing but the wake phrase: partial results guess wildly.
                val text = if (r.acceptWaveForm(buf, n)) json(r.result, "text") else ""
                if (VoiceCommands.isWakeExact(text)) {
                    AppLog.i("VoiceAssistant: wake word heard (\"$text\")")
                    r.reset()
                    beginConversation()
                }
            }
            Phase.LISTEN -> listen(buf, n)
            // The speakers would be heard as the driver, so only a whole "Hi BJ" or "stop" gets through: talking over BJ.
            Phase.REPLY -> (wakeRec as? org.vosk.Recognizer)?.let { r ->
                val text = if (r.acceptWaveForm(buf, n)) json(r.result, "text") else ""
                if (VoiceCommands.isStopExact(text)) {
                    AppLog.i("VoiceAssistant: interrupted with \"$text\"")
                    r.reset()
                    endConversation()
                } else if (VoiceCommands.isWakeExact(text)) {
                    AppLog.i("VoiceAssistant: interrupted with the wake word")
                    r.reset()
                    endConversation(quiet = true)
                    beginConversation()
                }
            }
        }
    }

    private fun beginConversation(isFollowUp: Boolean = false) {
        val context = app ?: return
        val p = prefs ?: return
        // Never an endless loop of follow-ups, whatever the cabin noise does.
        if (isFollowUp) { if (++followUps > MAX_FOLLOW_UPS) { endConversation(); return } } else followUps = 0
        phase = Phase.LISTEN
        followUp = isFollowUp
        listenStart = SystemClock.uptimeMillis()
        speechSeen = false
        offlineText = null
        heard = null
        gotResponse = false
        endAfterReply = false
        pending.clear()
        lastUtterance.reset()
        (cmdRec as? org.vosk.Recognizer)?.reset()
        updateMicWanted()
        VoicePill.show(context, "Listening…")
        if (!isFollowUp) {
            conversation++
            requestFocus(context)
            Earcons.play(Earcons.Tone.LISTEN)
            ignoreUntil = listenStart + CHIME_SKIP_MS
            if (p.apiKey.isNotEmpty() && online(context)) openGemini(p) else gemini = null
        } else {
            ignoreUntil = listenStart
            // The server ended the session between turns: carry on offline, or reconnect.
            if (gemini == null && p.apiKey.isNotEmpty() && online(context)) openGemini(p)
        }
        AppLog.i("VoiceAssistant: listening (follow-up=$isFollowUp, online=${gemini != null})")
    }

    private fun listen(buf: ByteArray, n: Int) {
        val now = SystemClock.uptimeMillis()
        if (now < ignoreUntil) return
        val chunk = if (n == buf.size) buf else buf.copyOf(n)
        if (lastUtterance.size() < RATE * 2 * 15) lastUtterance.write(chunk, 0, n)
        gemini?.let { g -> if (g.isReady) g.sendAudio(chunk) else if (pending.size < 150) pending.add(chunk) }

        // In a follow-up, loudness alone is not speech: music and road noise would keep it listening forever.
        if (peak(chunk) > SPEECH_PEAK) { if (!followUp) speechSeen = true; lastLoud = now }
        var ended = false
        val r = cmdRec as? org.vosk.Recognizer
        if (r != null) {
            if (r.acceptWaveForm(chunk, n)) {
                val text = json(r.result, "text")
                AppLog.i("VoiceAssistant: offline result \"$text\"")
                val words = text.isNotBlank() && (!followUp || text.replace("[unk]", "").isNotBlank())
                if (words) { speechSeen = true; if (text != "[unk]") offlineText = text }
                if (speechSeen) ended = true
            } else json(r.partialResult, "partial").let { if (it.isNotBlank() && (!followUp || it.replace("[unk]", "").isNotBlank())) speechSeen = true }
        } else if (speechSeen && now - lastLoud > ENERGY_END_MS) ended = true

        if (!speechSeen && now - listenStart > if (followUp) FOLLOW_UP_MS else FIRST_LISTEN_MS) {
            AppLog.i("VoiceAssistant: nothing said, going back to sleep")
            endConversation()
            return
        }
        if (ended || now - listenStart > MAX_UTTERANCE_MS) utteranceDone()
    }

    private fun utteranceDone() {
        phase = Phase.REPLY
        saveLastUtterance()
        AppLog.i("VoiceAssistant: driver finished; offline heard \"${offlineText ?: ""}\", gemini ready=${gemini?.isReady}, offline pack=${cmdRec != null}")
        val g = gemini
        if (g == null) { runOffline(); return }
        VoicePill.show(app ?: return, "Thinking…")
        if (g.isReady) sendSilenceTail(g)
        val id = conversation
        val turnStart = listenStart
        fun sameTurn() = id == conversation && listenStart == turnStart && phase == Phase.REPLY
        ctl.postDelayed({
            if (sameTurn() && !gotResponse) {
                AppLog.w("VoiceAssistant: Gemini did not answer in time, using the offline result")
                runOffline()
            }
        }, GEMINI_TIMEOUT_MS)
        // A reply that never completes must not hold the microphone shut.
        ctl.postDelayed({ if (sameTurn()) endConversation() }, 30_000)
    }

    /** 800 ms of digital silence, so the server's own voice detection hears the pause it needs. */
    private fun saveLastUtterance() {
        val pcm = lastUtterance.toByteArray()
        val dir = app?.getExternalFilesDir(null) ?: return
        Thread {
            try {
                java.io.File(dir, "voice-last.wav").outputStream().use { out ->
                    val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    h.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray())
                        .putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
                        .put("data".toByteArray()).putInt(pcm.size)
                    out.write(h.array()); out.write(pcm)
                }
                AppLog.i("VoiceAssistant: saved ${pcm.size / (RATE * 2.0)} s to voice-last.wav, loudest ${peak(pcm)}")
            } catch (e: Exception) { AppLog.w("VoiceAssistant: could not save voice-last.wav: ${e.message}") }
        }.start()
    }

    private fun sendSilenceTail(g: GeminiLive) {
        val silence = ByteArray(1_600)
        repeat(16) { g.sendAudio(silence) }
        g.endAudio()
    }

    private fun runOffline() {
        closeGemini()
        val cmd = offlineText?.let(VoiceCommands::parse).let { if (it?.action == Action.YES) Command(Action.SCENE_HOT).takeIf { coolOffer } else it }
        if (cmd?.action == Action.END_CONVERSATION) { endConversation(); return }
        if (cmd == null) {
            Earcons.play(Earcons.Tone.ERROR)
            say("Sorry, I did not catch that.", chime = false)
            return
        }
        val result = actions?.run(cmd) ?: return
        AppLog.i("VoiceAssistant: offline command ${cmd.action} ${cmd.value ?: ""} -> $result")
        remember(offlineText ?: "", result)
        say(result)
    }

    private fun say(text: String, chime: Boolean = true) {
        val context = app ?: return
        VoicePill.show(context, text)
        val t = tts
        if (t != null && ttsReady) {
            val id = conversation.toString()
            if (Build.VERSION.SDK_INT >= 21) t.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            else @Suppress("DEPRECATION") t.speak(text, TextToSpeech.QUEUE_FLUSH, hashMapOf(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID to id))
        } else {
            // This car has no text-to-speech engine: a chime and the pill text say it was done.
            if (chime) Earcons.play(Earcons.Tone.LISTEN)
            ctl.postDelayed({ afterReply(conversation) }, 1_500)
        }
    }

    /** A reply has been heard: listen for a follow-up, or end. */
    private fun afterReply(id: Int?) {
        if (id != conversation || phase != Phase.REPLY) return
        if (endAfterReply) { endConversation(); return }
        ctl.postDelayed({ if (id == conversation && phase == Phase.REPLY) beginConversation(isFollowUp = true) }, 300)
    }

    private fun endConversation(quiet: Boolean = false) {
        val wasActive = phase != Phase.WAKE
        phase = Phase.WAKE
        coolOffer = false
        conversation++
        closeGemini()
        pending.clear()
        tts?.stop()
        app?.let { abandonFocus(it); VoicePill.show(it, null) }
        (wakeRec as? org.vosk.Recognizer)?.reset()
        if (wasActive && !quiet) Earcons.play(Earcons.Tone.DONE)
        updateMicWanted()
    }

    // --- Gemini ---

    private fun openGemini(p: VoicePrefs) {
        closeGemini()
        val id = conversation
        lateinit var session: GeminiLive
        session = GeminiLive(object : GeminiLive.Listener {
            private fun current(block: () -> Unit) { ctl.post { if (gemini === session && id == conversation) block() } }

            override fun onReady() = current {
                pending.forEach(session::sendAudio)
                pending.clear()
                if (phase == Phase.REPLY && !gotResponse) sendSilenceTail(session)
            }

            override fun onAudio(pcm24k: ByteArray) = current {
                // Gemini is still talking (e.g. after a tool call) while we already listen for a follow-up:
                // close the mic again, or it hears the car speakers and cuts its own reply off.
                if (phase == Phase.LISTEN) { AppLog.i("VoiceAssistant: Gemini kept talking, back to reply"); phase = Phase.REPLY }
                gotResponse = true
                if (player == null) { player = Player(); VoicePill.show(app ?: return@current, heard?.let { "“$it”" } ?: "Speaking…") }
                player?.write(pcm24k)
            }

            override fun onToolCall(id: String, name: String, args: JSONObject) = current {
                gotResponse = true
                val result = toolCall(name, args)
                AppLog.i("VoiceAssistant: Gemini $name $args -> $result")
                session.sendToolResponse(id, name, JSONObject().put("result", result))
            }

            override fun onHeard(text: String) = current {
                heard = (heard ?: "") + text
                AppLog.i("GeminiLive: heard \"$text\"")
                if (phase == Phase.LISTEN) { speechSeen = true; lastLoud = SystemClock.uptimeMillis() }
            }

            override fun onTurnComplete() = current {
                if (phase != Phase.REPLY) return@current
                gotResponse = true
                heard?.let { h -> remember(h, "") }
                val p0 = player
                player = null
                val conv = conversation
                if (p0 == null) afterReply(conv) else p0.finish { ctl.post { afterReply(conv) } }
            }

            override fun onInterrupted() = current { AppLog.i("VoiceAssistant: Gemini says it was interrupted"); player?.stop(); player = null }

            override fun onClosed(error: String?) = current {
                gemini = null
                // Nothing answered yet: the offline result stands in for this turn.
                if (phase == Phase.REPLY && !gotResponse) runOffline()
            }
        })
        gemini = session
        session.connect(p.apiKey, p.model, p.voice, systemText(), TOOLS)
    }

    private fun closeGemini() {
        gemini?.close()
        gemini = null
        player?.stop()
        player = null
    }

    private fun toolCall(name: String, args: JSONObject): String = when (name) {
        "car_control" -> {
            val action = runCatching { Action.valueOf(args.optString("action").uppercase(Locale.US)) }.getOrNull()
            if (action == null) "Unknown action." else {
                val value = if (args.has("value")) args.optInt("value") else null
                actions?.run(Command(action, value)) ?: "Not available."
            }
        }
        "get_car_status" -> actions?.status()?.toString() ?: "{}"
        "end_conversation" -> { endAfterReply = true; "Conversation will end after your reply." }
        else -> "Unknown function."
    }

    private fun remember(said: String, result: String) {
        val now = SystemClock.elapsedRealtime()
        memory.removeAll { now - it.first > MEMORY_MS }
        if (said.isNotBlank()) memory.add(now to (if (result.isEmpty()) said else "$said -> $result"))
        while (memory.size > 8) memory.removeAt(0)
    }

    private fun systemText(): String {
        val now = SystemClock.elapsedRealtime()
        val recent = memory.filter { now - it.first < MEMORY_MS }.joinToString("\n") { "- ${it.second}" }
        // Date only: the exact time comes from the car's clock through action time (rr 2026-12-04: Gemini said a time 1 hour off).
        val date = java.text.SimpleDateFormat("EEEE d MMMM yyyy", java.util.Locale.US).format(java.util.Date())
        return SYSTEM_PROMPT.replace("\"Agent R\"", "\"${prefs?.driverName ?: "Agent R"}\"") + "\n\nToday's date in the car: $date." +
            (if (coolOffer) "\n\nYou have just asked the driver whether to cool down the hot cabin. If they agree, call scene_hot." else "") +
            if (recent.isEmpty()) "" else "\n\nWhat the driver asked in the last few minutes:\n$recent"
    }

    // --- Audio focus: the music is turned down while a conversation lasts ---

    private fun requestFocus(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener { }
                .build()
            am.requestAudioFocus(req)
            focus = req
        } else {
            val l = AudioManager.OnAudioFocusChangeListener { }
            @Suppress("DEPRECATION")
            am.requestAudioFocus(l, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            focus = l
        }
    }

    private fun abandonFocus(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (val f = focus) {
            null -> return
            is AudioManager.OnAudioFocusChangeListener -> @Suppress("DEPRECATION") am.abandonAudioFocus(f)
            else -> if (Build.VERSION.SDK_INT >= 26) am.abandonAudioFocusRequest(f as android.media.AudioFocusRequest)
        }
        focus = null
    }

    // --- Helpers ---

    private fun online(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        return cm.activeNetworkInfo?.isConnected == true
    }

    private fun json(s: String?, key: String): String = try { JSONObject(s ?: "{}").optString(key) } catch (e: Exception) { "" }

    private fun peak(pcm: ByteArray): Int {
        var max = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val v = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
            val a = if (v < 0) -v else v
            if (a > max) max = a
            i += 2
        }
        return max
    }

    /** Plays Gemini's 24 kHz voice as it streams in. */
    class Player {
        private val track: AudioTrack = Earcons.newTrack(24_000, 24_000 * 2, AudioTrack.MODE_STREAM).apply { play() }
        private val writer = Executors.newSingleThreadExecutor()
        @Volatile private var frames = 0L
        @Volatile private var stopped = false

        private fun run(block: () -> Unit) {
            try { writer.execute(block) } catch (e: java.util.concurrent.RejectedExecutionException) { }
        }

        fun write(pcm: ByteArray) = run {
            if (stopped) return@run
            track.write(pcm, 0, pcm.size)
            frames += pcm.size / 2
        }

        /** Calls [done] once everything written has been heard. */
        fun finish(done: () -> Unit) {
            if (writer.isShutdown) { done(); return }
            run {
                val until = SystemClock.uptimeMillis() + 30_000
                while (!stopped && track.playbackHeadPosition < frames && SystemClock.uptimeMillis() < until) Thread.sleep(50)
                // The head position counts what left the mixer; car units still hold ~0.5 s in their own buffers.
                if (!stopped) Thread.sleep(700)
                release()
                done()
            }
        }

        fun stop() {
            stopped = true
            run { release() }
        }

        private fun release() {
            runCatching { track.stop() }
            track.release()
            writer.shutdown()
        }
    }

    /** Plays a short sample of [voice], for the voice picker. [done] gets an error message, or null. */
    fun preview(context: Context, voice: String, prompt: String? = null, search: Boolean = false, done: (String?) -> Unit) {
        val p = VoicePrefs(context)
        if (p.apiKey.isEmpty()) { done("Enter your Gemini API key first."); return }
        var player: Player? = null
        var finished = false
        lateinit var session: GeminiLive
        fun end(error: String?) {
            if (finished) return
            finished = true
            session.close()
            done(error)
        }
        session = GeminiLive(object : GeminiLive.Listener {
            override fun onReady() = session.sendText(prompt ?: "Say exactly this, in a friendly tone: Hello ${p.driverName}, this is BJ, your handler, speaking with the $voice voice. Say Hi BJ when you need me.")
            override fun onAudio(pcm24k: ByteArray) { (player ?: Player().also { player = it }).write(pcm24k) }
            override fun onToolCall(id: String, name: String, args: JSONObject) = Unit
            override fun onHeard(text: String) = Unit
            override fun onTurnComplete() { player?.finish { end(null) } ?: end(null) }
            override fun onInterrupted() = Unit
            override fun onClosed(error: String?) { player?.stop(); end(error?.let { "Gemini said: $it" }) }
        })
        // Without this the Preview button stays greyed out forever when Gemini never answers.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (player == null) end("No answer from Gemini after 15 s. Check the key and the model name.") }, 15_000)
        session.connect(p.apiKey, p.model, voice, "You are a voice preview. Only say what you are asked to say.",
            if (search) JSONArray().put(JSONObject().put("googleSearch", JSONObject())) else JSONArray())
    }

    private const val SYSTEM_PROMPT = """You are BJ, the voice assistant built into a BAIC BJ30E car in Laos, playing the driver's spy handler. Call the driver "Agent R". All temperatures are degrees Celsius (never Fahrenheit); the car is in tropical Laos, where 30 °C is hot and under 20 °C is cool. The car is left-hand drive: the driver sits on the left, the passenger on the right. The driver may speak any language (English with any accent, Lao, Thai, Chinese, Vietnamese, French and so on) and may switch between them.
Always answer in the language the driver used, in one short spoken sentence: they are driving.
Use car_control for every climate, seat, steering wheel heat, window, sunshade, volume, music (play, pause, next, previous track in Android Auto) or spy mode request. You cannot pick a particular song, artist or app: for that, tell the driver to ask Google Assistant with the phone button. You do know the time: for any question about the time or date, call car_control with action time and repeat the time it returns exactly, already in the car's local time (never work out, convert or guess a time yourself, and never say you cannot tell the time). Call it once per change; for combined requests call it several times.
Fan levels are 0 to 8 (0 is off). Temperature is 16 to 32 degrees Celsius, whole degrees only. Airflow modes: face, face and feet, feet, feet and windscreen, windscreen. Power turns the whole climate system on or off; A/C is only the compressor. Seat heat and seat cooling levels are 0 to 3. Volume is the car's media volume.
For "I'm hot", "I'm cold" or "defog", use scene_hot, scene_cold or scene_defog. Screen brightness: brightness_up, brightness_down, brightness_set (0 to 100). Panel colour: ambience_set with value 0 Champagne, 1 Ivory, 2 Glacier (light blue), 3 Amber, 4 Jade (green), 5 Rose, 6 Sapphire (blue), 7 Claret (red), 8 Orange. Timers and reminders: timer with value in minutes (1 to 180). Dark or light mode (climate panel and Android Auto together): theme_set with value 0 automatic (follows the headlights), 1 light, 2 dark. get_car_status also gives the speed and gear. Use get_car_status to answer questions about the climate or the inside or outside temperature, and before relative changes when you need the current value.
"Activate spy mode" means car_control with action spy_mode.
Windows and sunshade: window_driver_open opens ONLY the driver's window (value = percent open, 100 full, 50 half, 20 a little). For safety you must never open any other window by voice: if asked, say the passenger and rear windows can be opened from the screen, not by voice. window_close closes windows (value 0 all, 1 driver, 2 passenger, 3 rear left, 4 rear right). sunshade_set moves the roof sunshade (value = percent open: 100 open, 50 half, 0 closed); there is no opening glass roof.
After acting, confirm in a few words. If the driver says thanks, bye, that's all, or similar, call end_conversation and say a short goodbye.
You can only do what these functions offer; say so politely if asked for anything else."""

    private val TOOLS: JSONArray by lazy {
        val actions = JSONArray()
        Action.values().filter { it != Action.STATUS && it != Action.END_CONVERSATION && it != Action.YES }.forEach { actions.put(it.name.lowercase(Locale.US)) }
        JSONArray().put(JSONObject().put("functionDeclarations", JSONArray()
            .put(JSONObject()
                .put("name", "car_control")
                .put("description", "Changes the car's climate, seats, steering wheel heat or media volume, opens the driver's window, closes windows, moves the sunshade, controls the music in Android Auto (play, pause, next, previous), or opens the spy mode panel.")
                .put("parameters", JSONObject()
                    .put("type", "OBJECT")
                    .put("properties", JSONObject()
                        .put("action", JSONObject().put("type", "STRING").put("enum", actions)
                            .put("description", "fan_set, temp_set (both sides), temp_driver, temp_passenger (one side only), volume_set, brightness_set, ambience_set, theme_set and timer take value. fan_up/down, temp_up/down and volume_up/down may take value as the step. seat_* take value 0 to 3. window_driver_open and sunshade_set take value as percent open; window_close takes value 0 all, 1 driver, 2 passenger, 3 rear left, 4 rear right."))
                        .put("value", JSONObject().put("type", "INTEGER").put("description", "Level, degrees Celsius or step, when the action takes one.")))
                    .put("required", JSONArray().put("action"))))
            .put(JSONObject().put("name", "get_car_status")
                .put("description", "Reads the climate state, inside and outside temperature, seat levels, volume and whether the car is parked."))
            .put(JSONObject().put("name", "end_conversation")
                .put("description", "Ends the conversation after your reply, when the driver is done."))))
    }
}
