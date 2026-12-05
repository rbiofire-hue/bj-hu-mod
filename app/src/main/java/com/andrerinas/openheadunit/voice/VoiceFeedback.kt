package com.andrerinas.openheadunit.voice

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import com.andrerinas.openheadunit.utils.AppLog
import kotlin.math.PI
import kotlin.math.sin

/** Short tones: up = listening, down = done, low = failed. Synthesised, since ToneGenerator goes silent on some head units. */
object Earcons {
    enum class Tone(vararg val notes: Pair<Double, Int>) {
        LISTEN(659.25 to 110, 987.77 to 190),
        DONE(987.77 to 110, 659.25 to 220),
        ERROR(293.66 to 150, 220.0 to 260),
    }

    private const val RATE = 44_100

    fun play(tone: Tone) {
        Thread {
            try {
                val samples = tone.notes.flatMap { (hz, ms) -> note(hz, ms) }.toShortArray()
                val track = newTrack(RATE, samples.size * 2, AudioTrack.MODE_STATIC)
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(samples.size * 1000L / RATE + 100)
                track.release()
            } catch (e: Exception) {
                AppLog.w("Earcons: tone failed: ${e.message}")
            }
        }.start()
    }

    private fun note(hz: Double, ms: Int): List<Short> {
        val n = RATE * ms / 1000
        val fade = RATE / 200
        return List(n) { i ->
            val env = minOf(1.0, i / fade.toDouble(), (n - i) / fade.toDouble())
            (sin(2 * PI * hz * i / RATE) * env * 0.5 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** A mono 16-bit track on the assistant's path, so the car keeps it apart from (and over) the music. */
    fun newTrack(rate: Int, bytes: Int, mode: Int): AudioTrack {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(bytes, min)
        return if (Build.VERSION.SDK_INT >= 21) {
            val usage = if (Build.VERSION.SDK_INT >= 26) AudioAttributes.USAGE_ASSISTANT else AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
            AudioTrack(
                AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                size, mode, AudioManager.AUDIO_SESSION_ID_GENERATE,
            )
        } else {
            @Suppress("DEPRECATION")
            AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, size, mode)
        }
    }
}

/** A small "Listening / Thinking / Speaking" pill at the top of the screen, over Android Auto. */
object VoicePill {
    private val main = Handler(Looper.getMainLooper())
    private var view: TextView? = null
    /** The words on show now (null = none), for the top strip. */
    @Volatile var text: String? = null
        private set
    /** Set while the top strip is on screen: it shows the words beside its mic instead of this pill (rr 2026-12-05). */
    @Volatile var listener: ((String?) -> Unit)? = null

    fun show(context: Context, text: String?) = main.post {
        val app = context.applicationContext
        this.text = text
        listener?.let { remove(app); it(text); return@post }
        if (text == null) { remove(app); return@post }
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(app)) return@post
        val v = view ?: try { add(app) } catch (e: Exception) { AppLog.w("VoicePill: ${e.message}"); return@post }
        v.text = text
    }

    private fun add(app: Context): TextView {
        val d = app.resources.displayMetrics.density
        val tv = TextView(app).apply {
            textSize = 20f
            setTextColor(0xFFF2EEE8.toInt())
            setPadding((24 * d).toInt(), (10 * d).toInt(), (24 * d).toInt(), (10 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 40 * d; setColor(0xE61F2125.toInt()) }
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (20 * d).toInt() }
        (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(tv, lp)
        view = tv
        return tv
    }

    private fun remove(app: Context) {
        val v = view ?: return
        view = null
        runCatching { (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) }
    }
}
