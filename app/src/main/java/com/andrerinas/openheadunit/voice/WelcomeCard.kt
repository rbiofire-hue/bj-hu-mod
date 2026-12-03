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

/** "Good evening, Agent R": a quiet 3-second card with the time and outside temperature, once each time the car starts. */
object WelcomeCard {
    private const val SHOW_MS = 3_000L

    fun showOncePerBoot(context: Context) {
        val app = context.applicationContext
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
        val d = app.resources.displayMetrics.density
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((40 * d).toInt(), (24 * d).toInt(), (40 * d).toInt(), (24 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 28 * d; setColor(0xF21F2125.toInt()) }
            addView(TextView(app).apply { text = "$greeting, Agent R"; textSize = 30f; setTextColor(0xFFF2EEE8.toInt()) })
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
        Earcons.play(Earcons.Tone.DONE)
        card.animate().alpha(1f).setDuration(400).start()
        card.postDelayed({
            card.animate().alpha(0f).setDuration(500).withEndAction { runCatching { wm.removeView(card) } }.start()
        }, SHOW_MS)
    }
}
