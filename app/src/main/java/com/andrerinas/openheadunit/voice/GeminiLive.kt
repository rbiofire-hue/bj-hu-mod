package com.andrerinas.openheadunit.voice

import android.util.Base64
import com.andrerinas.openheadunit.utils.AppLog
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * One Gemini Live session over a plain WebSocket (no Google Play Services, no SDK). The wire format is
 * Google's `BidiGenerateContent`: a setup message, then microphone PCM up and 24 kHz PCM, tool calls and
 * transcripts down. All callbacks run on OkHttp's reader thread.
 */
class GeminiLive(private val listener: Listener) {

    interface Listener {
        fun onReady()
        fun onAudio(pcm24k: ByteArray)
        fun onToolCall(id: String, name: String, args: JSONObject)
        fun onHeard(text: String)
        fun onTurnComplete()
        fun onInterrupted()
        /** The session is over; [error] says why when it did not end normally. */
        fun onClosed(error: String?)
    }

    @Volatile private var socket: WebSocket? = null
    @Volatile var isReady = false
        private set
    @Volatile private var closed = false

    fun connect(apiKey: String, model: String, voice: String, systemText: String, tools: JSONArray) {
        val setup = JSONObject().put("setup", JSONObject().apply {
            put("model", "models/$model")
            put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig",
                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)))))
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText))))
            put("tools", tools)
            put("inputAudioTranscription", JSONObject())
        })
        val request = Request.Builder().url("$URL?key=$apiKey").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                AppLog.i("GeminiLive: connected, sending setup (model=$model, voice=$voice)")
                ws.send(setup.toString())
            }

            override fun onMessage(ws: WebSocket, text: String) = handle(text)

            // The server often sends its JSON as binary frames.
            override fun onMessage(ws: WebSocket, bytes: ByteString) = handle(bytes.utf8())

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
                finish(if (code == 1000) null else "closed $code $reason")
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) = finish(if (code == 1000) null else "closed $code $reason")

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) =
                finish("${response?.code() ?: ""} ${t.message ?: t.javaClass.simpleName}".trim())
        })
    }

    private fun finish(error: String?) {
        if (closed) return
        closed = true
        isReady = false
        AppLog.w("GeminiLive: session ended: ${error ?: "normally"}")
        listener.onClosed(error)
    }

    private fun handle(text: String) {
        if (closed) return
        val msg = try { JSONObject(text) } catch (e: Exception) { return }
        if (!isReady && !msg.has("setupComplete")) AppLog.i("GeminiLive: before setup got ${text.take(300)}")
        if (msg.has("setupComplete")) {
            AppLog.i("GeminiLive: setup complete")
            isReady = true
            listener.onReady()
        }
        msg.optJSONObject("serverContent")?.let { content ->
            content.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    parts.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data")?.takeIf { it.isNotEmpty() }
                        ?.let { listener.onAudio(Base64.decode(it, Base64.DEFAULT)) }
                }
            }
            content.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let(listener::onHeard)
            if (content.optBoolean("interrupted")) listener.onInterrupted()
            if (content.optBoolean("turnComplete")) listener.onTurnComplete()
        }
        msg.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            for (i in 0 until calls.length()) {
                val c = calls.optJSONObject(i) ?: continue
                listener.onToolCall(c.optString("id"), c.optString("name"), c.optJSONObject("args") ?: JSONObject())
            }
        }
        msg.optJSONObject("goAway")?.let { AppLog.i("GeminiLive: server will close soon (${it.optString("timeLeft")})") }
    }

    fun sendAudio(pcm16k: ByteArray, length: Int = pcm16k.size) {
        if (!isReady) return
        val data = Base64.encodeToString(pcm16k, 0, length, Base64.NO_WRAP)
        socket?.send("{\"realtimeInput\":{\"audio\":{\"data\":\"$data\",\"mimeType\":\"audio/pcm;rate=16000\"}}}")
    }

    /** Tells the server the driver stopped talking, so it answers now instead of waiting for its own pause detection. */
    fun endAudio() {
        if (isReady) socket?.send("{\"realtimeInput\":{\"audioStreamEnd\":true}}")
    }

    /** Asks the model to say [text] aloud, e.g. for a voice preview. */
    fun sendText(text: String) {
        socket?.send(JSONObject().put("realtimeInput", JSONObject().put("text", text)).toString())
    }

    fun sendToolResponse(id: String, name: String, result: JSONObject) {
        val response = JSONObject().put("id", id).put("name", name).put("response", result)
        socket?.send(JSONObject().put("toolResponse",
            JSONObject().put("functionResponses", JSONArray().put(response))).toString())
    }

    fun close() {
        closed = true
        isReady = false
        socket?.close(1000, "done")
        socket = null
    }

    companion object {
        private const val URL =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        const val DEFAULT_MODEL = "gemini-3.8-live"

        private val client by lazy { OkHttpClient.Builder().pingInterval(15, TimeUnit.SECONDS).build() }

        /** Gemini's prebuilt voices with Google's one-word description. */
        val VOICES = listOf(
            "Kore" to "Firm", "Puck" to "Upbeat", "Charon" to "Informative", "Zephyr" to "Bright",
            "Fenrir" to "Excitable", "Leda" to "Youthful", "Orus" to "Firm", "Aoede" to "Breezy",
            "Callirrhoe" to "Easy-going", "Autonoe" to "Bright", "Enceladus" to "Breathy", "Iapetus" to "Clear",
            "Umbriel" to "Easy-going", "Algieba" to "Smooth", "Despina" to "Smooth", "Erinome" to "Clear",
            "Algenib" to "Gravelly", "Rasalgethi" to "Informative", "Laomedeia" to "Upbeat", "Achernar" to "Soft",
            "Alnilam" to "Firm", "Schedar" to "Even", "Gacrux" to "Mature", "Pulcherrima" to "Forward",
            "Achird" to "Friendly", "Zubenelgenubi" to "Casual", "Vindemiatrix" to "Gentle", "Sadachbia" to "Lively",
            "Sadaltager" to "Knowledgeable", "Sulafat" to "Warm",
        )
    }
}
