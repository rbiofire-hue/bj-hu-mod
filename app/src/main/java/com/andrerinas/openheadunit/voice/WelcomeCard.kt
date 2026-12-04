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
 * "Good evening, Agent R": a 3-second card with the time and temperatures, once each time the car starts.
 * Spoken too: with internet, Gemini makes up a short handler greeting in the chosen voice; without, Edward's recorded "Welcome back, Agent".
 * A hot cabin gets "Shall I cool it down?" and BJ listens for a yes. A restart after a short stop stays quiet.
 * The name is Settings › Voice control › "What BJ calls you", or Agent + the climate panel's agent name.
 */
object WelcomeCard {
    private const val SHOW_MS = 3_000L

    private const val SHORT_STOP_MS = 15 * 60_000L
    private const val HOT_C = 32.0
    private var beating = false

    fun showOncePerBoot(context: Context) {
        val app = context.applicationContext
        if (!VoicePrefs(app).welcome) return
        val prefs = app.getSharedPreferences("voice_control", Context.MODE_PRIVATE)
        val main = Handler(Looper.getMainLooper())
        // How long the car was off: the app notes the time every minute while it runs.
        val lastAlive = prefs.getLong("alive-at", 0)
        if (!beating) {
            beating = true
            main.post(object : Runnable {
                override fun run() { prefs.edit().putLong("alive-at", System.currentTimeMillis()).apply(); main.postDelayed(this, 60_000) }
            })
        }
        // Boot time to the nearest 10 s: the same boot gives the same value, so an app restart shows nothing.
        val boot = (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 10_000
        if (prefs.getLong("welcome-boot", -1) == boot) return
        prefs.edit().putLong("welcome-boot", boot).apply()
        if (System.currentTimeMillis() - lastAlive in 0 until SHORT_STOP_MS) { AppLog.i("WelcomeCard: short stop, no greeting"); return }
        Thread {
            val h = runCatching { AdayoHvac.connect() }.getOrNull()
            fun temp(id: Int) = h?.let { runCatching { AdayoHvac.get(it, id) }.getOrNull() }?.takeIf { it in 1..254 }?.let { it * 0.5 - 40 }
            val outside = temp(AdayoHvac.ID_OUTSIDE)
            val inside = temp(AdayoHvac.ID_INSIDE)
            val cooling = h != null && runCatching { AdayoHvac.get(h, AdayoHvac.ID_POWER) == 1 && AdayoHvac.get(h, AdayoHvac.ID_AC) == 1 }.getOrDefault(false)
            val hot = inside != null && inside > HOT_C && !cooling && VoicePrefs(app).enabled
            main.post { show(app, outside, inside, hot) }
        }.start()
    }

    private fun show(app: Context, outsideC: Double?, insideC: Double?, hot: Boolean) {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(app)) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when { hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val name = VoicePrefs(app).driverName
        val d = app.resources.displayMetrics.density
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((40 * d).toInt(), (24 * d).toInt(), (40 * d).toInt(), (24 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 28 * d; setColor(0xF21F2125.toInt()) }
            addView(TextView(app).apply { text = "$greeting, $name"; textSize = 30f; setTextColor(0xFFF2EEE8.toInt()) })
            addView(TextView(app).apply {
                text = time + (outsideC?.let { " · Outside ${Math.round(it)}°" } ?: "") + (insideC?.let { " · Cabin ${Math.round(it)}°" } ?: "")
                textSize = 18f
                setTextColor(0xFFA9A49C.toInt())
                setPadding(0, (8 * d).toInt(), 0, 0)
            })
            if (hot) addView(TextView(app).apply {
                text = "Say \"yes\" to cool it down"
                textSize = 18f
                setTextColor(0xFFF2EEE8.toInt())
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
        val facts = listOfNotNull("it is $time", outsideC?.let { "${Math.round(it)} °C outside" }, insideC?.let { "${Math.round(it)} °C in the cabin" })
        val prompt = "You are BJ, a calm spy handler. The driver, $name, has just started the car. Greet them in one or two short sentences, " +
            "starting with \"$greeting, $name\". Weave in some of these facts naturally: ${facts.joinToString(", ")}. " +
            (if (hot) "End by asking exactly: \"Shall I cool it down?\"" else "End with \"Welcome back.\"") +
            weatherAsk(app) +
            " All temperatures are Celsius, in tropical Laos: under 20 is cool, 25 is pleasant, 30 and above is hot. Never call 25 or more cold or chilly. Say temperatures as \"degrees\", never Fahrenheit. You cannot change anything in the car, so never say you set or changed something. Vary the wording each time. Say only the greeting."
        speak(app, prompt) { if (hot) VoiceAssistant.offerCooling() }
        card.animate().alpha(1f).setDuration(400).start()
        card.postDelayed({
            card.animate().alpha(0f).setDuration(500).withEndAction { runCatching { wm.removeView(card) } }.start()
        }, SHOW_MS)
    }

    /** Asks Gemini to look up today's weather for where the car is (Google Search), or for Vientiane without a location fix. */
    private fun weatherAsk(app: Context): String {
        val fix = com.andrerinas.openheadunit.location.LocationHolder.bestEffortDeviceFix(app)
        val place = fix?.let { String.format(Locale.US, "the place at latitude %.3f, longitude %.3f (Laos)", it.latitude, it.longitude) } ?: "Vientiane, Laos"
        return " Search for today's weather forecast for $place and add one short phrase about it, such as rain on the way, without naming the coordinates."
    }

    /** Speaks the greeting, then runs [then] (on the main thread). */
    private fun speak(app: Context, prompt: String, then: () -> Unit) {
        val p = VoicePrefs(app)
        val main = Handler(Looper.getMainLooper())
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        @Suppress("DEPRECATION")
        val online = cm?.activeNetworkInfo?.isConnected == true
        if (p.enabled && p.apiKey.isNotEmpty() && online) {
            VoiceAssistant.preview(app, p.voice, prompt, search = true) { error ->
                main.post { if (error != null) { AppLog.w("WelcomeCard: $error"); playRecorded(app, then) } else then() }
            }
        } else playRecorded(app, then)
    }

    /** Edward's "Welcome back, Agent", cut from the spy mode greeting (assets/climate/sounds/voice/v01.mp3). */
    private fun playRecorded(app: Context, then: () -> Unit) {
        try {
            val fd = app.assets.openFd("climate/sounds/voice/welcome-back.mp3")
            android.media.MediaPlayer().apply {
                if (Build.VERSION.SDK_INT >= 21) setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                fd.close()
                setOnCompletionListener { it.release(); then() }
                prepare()
                start()
            }
        } catch (e: Exception) {
            AppLog.w("WelcomeCard: recorded greeting failed: ${e.message}")
            Earcons.play(Earcons.Tone.DONE)
            then()
        }
    }
}
