package com.andrerinas.openheadunit.voice

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.utils.AppLog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * "Good evening, Agent R": a 3-second card with the time and outside temperature, once each time the car starts.
 * Spoken too: with internet, Gemini greets by the time of day in the chosen voice; without, Edward's recorded "Welcome back, Agent".
 * The name is the agent name saved in the climate panel's Agent profile (Ambience page).
 */
object WelcomeCard {
    private const val SHOW_MS = 3_000L

    fun showOncePerBoot(context: Context) {
        val app = context.applicationContext
        if (!VoicePrefs(app).welcome) return
        val prefs = app.getSharedPreferences("voice_control", Context.MODE_PRIVATE)
        // Boot time to the nearest 10 s: the same boot gives the same value, so an app restart shows nothing.
        val boot = (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 10_000
        if (prefs.getLong("welcome-boot", -1) == boot) return
        prefs.edit().putLong("welcome-boot", boot).apply()
        Thread {
            val outside = runCatching { AdayoHvac.connect()?.let { AdayoHvac.get(it, AdayoHvac.ID_OUTSIDE) } }.getOrNull()
                ?.takeIf { it in 1..254 }?.let { it * 0.5 - 40 }
            Handler(Looper.getMainLooper()).post { show(app, outside) }
        }.start()
    }

    private fun show(app: Context, outsideC: Double?) {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(app)) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when { hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val name = app.getSharedPreferences("aegis", Context.MODE_PRIVATE).getString("aegis-name", "")?.trim().orEmpty().ifEmpty { "R" }
        val d = app.resources.displayMetrics.density
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((40 * d).toInt(), (24 * d).toInt(), (40 * d).toInt(), (24 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 28 * d; setColor(0xF21F2125.toInt()) }
            addView(TextView(app).apply { text = "$greeting, Agent $name"; textSize = 30f; setTextColor(0xFFF2EEE8.toInt()) })
            addView(TextView(app).apply {
                text = time + (outsideC?.let { " · Outside ${Math.round(it)}°" } ?: "")
                textSize = 18f
                setTextColor(0xFFA9A49C.toInt())
                setPadding(0, (8 * d).toInt(), 0, 0)
            })
            alpha = 0f
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try { wm.addView(card, lp) } catch (e: Exception) { AppLog.w("WelcomeCard: ${e.message}"); return }
        speak(app, "$greeting, Agent $name. Welcome back.")
        card.animate().alpha(1f).setDuration(400).start()
        card.postDelayed({
            card.animate().alpha(0f).setDuration(500).withEndAction { runCatching { wm.removeView(card) } }.start()
        }, SHOW_MS)
    }

    private fun speak(app: Context, line: String) {
        val p = VoicePrefs(app)
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        @Suppress("DEPRECATION")
        val online = cm?.activeNetworkInfo?.isConnected == true
        if (p.enabled && p.apiKey.isNotEmpty() && online) {
            VoiceAssistant.preview(app, p.voice, line) { error -> if (error != null) { AppLog.w("WelcomeCard: $error"); playRecorded(app) } }
        } else playRecorded(app)
    }

    /** Edward's "Welcome back, Agent", cut from the spy mode greeting (assets/climate/sounds/voice/v01.mp3). */
    private fun playRecorded(app: Context) {
        try {
            val fd = app.assets.openFd("climate/sounds/voice/welcome-back.mp3")
            android.media.MediaPlayer().apply {
                if (Build.VERSION.SDK_INT >= 21) setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                fd.close()
                setOnCompletionListener { it.release() }
                prepare()
                start()
            }
        } catch (e: Exception) {
            AppLog.w("WelcomeCard: recorded greeting failed: ${e.message}")
            Earcons.play(Earcons.Tone.DONE)
        }
    }
}
