package com.andrerinas.openheadunit.voice

import android.content.Context
import android.content.SharedPreferences
import com.andrerinas.openheadunit.utils.AppLog
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Voice control settings. Kept in their own file, apart from the app's settings, so the Gemini key never
 * ends up in a settings backup.
 */
class VoicePrefs(context: Context) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences = app.getSharedPreferences("voice_control", Context.MODE_PRIVATE)

    /** What BJ calls the driver, as typed in Settings; empty means "Agent" + the climate panel's agent name. */
    var callName: String
        get() = prefs.getString("call-name", "")?.trim().orEmpty()
        set(v) = prefs.edit().putString("call-name", v.trim()).apply()

    val driverName: String
        get() = callName.ifEmpty { "Agent " + (app.getSharedPreferences("aegis", Context.MODE_PRIVATE).getString("aegis-name", "")?.trim().orEmpty().ifEmpty { "R" }) }

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) = prefs.edit().putBoolean("enabled", v).apply()

    /** Listen for "Hi BJ" / "Hello BJ" (needs the offline pack). The ★ button works either way. */
    var wakeWord: Boolean
        get() = prefs.getBoolean("wake-word", true)
        set(v) = prefs.edit().putBoolean("wake-word", v).apply()

    /** The welcome card and spoken greeting when the car starts. */
    var welcome: Boolean
        get() = prefs.getBoolean("welcome", true)
        set(v) = prefs.edit().putBoolean("welcome", v).apply()

    var apiKey: String
        get() = prefs.getString("gemini-key", "") ?: ""
        set(v) = prefs.edit().putString("gemini-key", v.trim()).apply()

    var voice: String
        get() = prefs.getString("gemini-voice", "Kore") ?: "Kore"
        set(v) = prefs.edit().putString("gemini-voice", v).apply()

    /** Gemini model id; editable because Google renames Live models now and then. */
    var model: String
        get() = prefs.getString("gemini-model", GeminiLive.DEFAULT_MODEL)?.takeIf { it.isNotBlank() } ?: GeminiLive.DEFAULT_MODEL
        set(v) = prefs.edit().putString("gemini-model", v.trim()).apply()
}

/** The offline English speech model (Vosk small, about 40 MB), downloaded once into the app's own storage. */
object OfflineModel {
    const val URL_ZIP = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"

    fun dir(context: Context) = File(context.filesDir, "vosk-model")

    fun isReady(context: Context) = File(dir(context), "am/final.mdl").exists()

    /** Downloads and unpacks the model; blocking, so call it off the main thread. [progress] gets 0..100. */
    fun download(context: Context, progress: (Int) -> Unit) {
        val target = dir(context)
        val tmp = File(context.filesDir, "vosk-model.tmp")
        tmp.deleteRecursively()
        val conn = URL(URL_ZIP).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            if (conn.responseCode != 200) throw IllegalStateException("download failed: HTTP ${conn.responseCode}")
            val total = conn.contentLength.toLong().coerceAtLeast(1)
            var read = 0L
            val counting = object : java.io.FilterInputStream(conn.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { if (it > 0) { read += it; progress((read * 100 / total).toInt().coerceAtMost(99)) } }
            }
            ZipInputStream(counting.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Drop the zip's top folder (vosk-model-small-en-us-0.15/).
                    val name = entry.name.substringAfter('/', "")
                    if (name.isEmpty()) continue
                    val out = File(tmp, name)
                    if (!out.canonicalPath.startsWith(tmp.canonicalPath)) continue
                    if (entry.isDirectory) { out.mkdirs(); continue }
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zip.copyTo(it) }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!File(tmp, "am/final.mdl").exists()) {
            tmp.deleteRecursively()
            throw IllegalStateException("the download was not a speech model")
        }
        target.deleteRecursively()
        if (!tmp.renameTo(target)) throw IllegalStateException("could not save the model")
        AppLog.i("OfflineModel: offline speech model installed")
        progress(100)
    }
}
