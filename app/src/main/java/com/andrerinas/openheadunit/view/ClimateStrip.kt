package com.andrerinas.openheadunit.view

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import com.andrerinas.openheadunit.connection.carkey.adayo.AdayoHvac
import com.andrerinas.openheadunit.input.AdayoKey
import com.andrerinas.openheadunit.utils.CarSignal
import com.andrerinas.openheadunit.utils.Settings
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/**
 * BJ30E climate strip at the right edge of the Android Auto screen, in the space the right inset leaves free.
 * It draws rr's approved mock-up v9 itself (assets/climate/strip.html: same markup, font and pixel sizes),
 * so the strip looks exactly like the mock-up. This class only feeds it the car's state and carries its taps
 * back to the car. The window is as wide as the strip, and widens to take the full panel while it is open.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class ClimateStrip private constructor(
    context: Context,
    private val hvac: IBinder,
    private val settings: Settings,
    /** True for the bottom bar (assets/climate/bar.html) in the bottom inset, false for the strip at the right edge. */
    private val isBar: Boolean = false,
) : WebView(context) {

    private val main = Handler(Looper.getMainLooper())
    /** The car reports no state for the rear defrost; remember the last command instead. */
    @Volatile private var rearDefrost = false
    /** A.E.G.I.S. spy mode: its agent settings, and the handler's voice (made on first use). */
    private val aegisPrefs = context.getSharedPreferences("aegis", Context.MODE_PRIVATE)
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingLine: Pair<String, Int>? = null
    /** carmanager's car service: the screen backlight is set there, not in Android's brightness setting. */
    @Volatile private var car: IBinder? = null
    private val carConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { car = binder }
        override fun onServiceDisconnected(name: ComponentName?) { car = null }
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        getSettings().javaScriptEnabled = true
        getSettings().allowFileAccess = true
        // spy mode loads its sound clips (climate/sounds) with XHR, and starts music from timers, not only from taps
        @Suppress("DEPRECATION")
        getSettings().allowFileAccessFromFileURLs = true
        if (Build.VERSION.SDK_INT >= 17) getSettings().mediaPlaybackRequiresUserGesture = false
        addJavascriptInterface(Bridge(), "Car")
        if (!context.applicationContext.bindService(Intent(AdayoKey.SERVICE_ACTION).setPackage(AdayoKey.CARMANAGER_PACKAGE), carConnection, Context.BIND_AUTO_CREATE))
            runCatching { context.applicationContext.unbindService(carConnection) }
        // One design pixel = screen width / 1920 (exactly one pixel on rr's 1920 × 1080, density 1 screen).
        val zoom = screenWidth() / DESIGN_WIDTH / resources.displayMetrics.density
        if (isBar) {
            loadUrl("file:///android_asset/climate/bar.html")   // the bar scales itself to the view width
            // A swipe from the top shows Android's bottom buttons too, without touching the bar: black it out then as well (rr 2026-12-05).
            @Suppress("DEPRECATION")
            setOnSystemUiVisibilityChangeListener { vis ->
                if (vis and android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0) {
                    val js = "window.sysShow&&sysShow()"
                    if (Build.VERSION.SDK_INT >= 19) evaluateJavascript(js, null) else loadUrl("javascript:$js")
                }
            }
        }
        else loadUrl("file:///android_asset/climate/strip.html?zoom=$zoom")
    }

    private fun get(id: Int): Int = AdayoHvac.get(hvac, id) ?: 0

    private fun on(id: Int) = get(id) == 1

    /** Everything the page shows, read fresh from the car each second. */
    private fun state(): String {
        val power = on(AdayoHvac.ID_POWER)
        return JSONObject().apply {
            put("on", power)
            put("ac", on(AdayoHvac.ID_AC))
            put("auto", on(AdayoHvac.ID_AUTO))
            put("max", on(AdayoHvac.ID_MAX))
            put("recirc", on(AdayoHvac.ID_RECIRC))
            put("sync", on(AdayoHvac.ID_SYNC))
            put("fan", if (power) AdayoHvac.fanLevel(get(AdayoHvac.ID_FAN)) else 0)
            put("temp", get(AdayoHvac.ID_TEMP_DRIVER))
            put("tempR", get(AdayoHvac.ID_TEMP_PASSENGER))
            put("mode", AdayoHvac.modeIndex(get(AdayoHvac.ID_DISTRIBUTION)))
            put("hmax", on(AdayoHvac.ID_QUICK_HEAT))
            put("cmax", on(AdayoHvac.ID_QUICK_COOL))
            put("defrost", on(AdayoHvac.ID_DEFROST))
            put("rdef", rearDefrost)
            put("ion", on(AdayoHvac.ID_ION))
            put("seatL", get(AdayoHvac.ID_SEAT_HEAT_LEFT).coerceIn(0, 3))
            put("coolL", get(AdayoHvac.ID_SEAT_COOL_LEFT).coerceIn(0, 3))
            put("seatR", get(AdayoHvac.ID_SEAT_HEAT_RIGHT).coerceIn(0, 3))
            put("coolR", get(AdayoHvac.ID_SEAT_COOL_RIGHT).coerceIn(0, 3))
            put("gear", when (CarSignal.gear) { 9 -> "P"; 8 -> "R"; 10 -> "N"; 11 -> "D"; else -> "" })
            put("spd", CarSignal.speedKmh ?: 0)
            put("wifi", wifi()?.isWifiEnabled == true)
            put("bt", bluetooth()?.isEnabled == true)
            put("theme", settings.adayoClimateTheme)
            put("night", when (settings.adayoClimateTheme) {
                1 -> false
                2 -> true
                // Auto: day look while the headlights are off, the same signal the app's Car Headlight night mode uses.
                else -> CarSignal.read(context).let { lamp -> lamp == -1 || settings.resolveCarSignalNight(lamp) }
            })
        }.toString()
    }

    /** British English; 1 = male voice, 2 = female. The engine's own voice is used, with a lower or higher pitch. */
    private fun speakNow(text: String, voice: Int) {
        val t = tts ?: return
        t.setPitch(if (voice == 1) 0.85f else 1.05f)
        t.setSpeechRate(0.97f)
        if (Build.VERSION.SDK_INT >= 21) t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "aegis")
        else @Suppress("DEPRECATION") t.speak(text, TextToSpeech.QUEUE_FLUSH, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isBar) shownBar = java.lang.ref.WeakReference(this) else shownStrip = java.lang.ref.WeakReference(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (shownStrip?.get() === this) shownStrip = null
        if (shownBar?.get() === this) shownBar = null
        tts?.shutdown()
        tts = null
        ttsReady = false
        runCatching { context.applicationContext.unbindService(carConnection) }
        car = null
    }

    /** One call on the car service ([AdayoKey.TX_SET_BACKLIGHT_LEVEL] and friends); null when it fails. */
    private fun carCall(code: Int, arg: Int? = null): Int? {
        val binder = car ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(AdayoKey.SERVICE_DESCRIPTOR)
            arg?.let(data::writeInt)
            binder.transact(code, data, reply, 0)
            reply.readException()
            if (arg == null) reply.readInt() else 0
        } catch (_: Exception) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun wifi() = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private fun bluetooth(): BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()

    /** What the page may call. Runs on a WebView thread; view changes go to the main thread. */
    private inner class Bridge {
        @JavascriptInterface fun state(): String = this@ClimateStrip.state()

        @JavascriptInterface fun send(req: Int, value: Int) {
            if (req == AdayoHvac.REQ_REAR_DEFROST) rearDefrost = value == 1
            AdayoHvac.send(hvac, req, value)
        }

        /** The whole screen while the panel is open, so a tap beside it closes it; only the strip otherwise, so Android Auto keeps its touches. */
        @JavascriptInterface fun open(open: Boolean) {
            if (isBar) return   // the bar never opens a panel
            main.post { layoutParams = layoutParams.apply { width = if (open) FrameLayout.LayoutParams.MATCH_PARENT else width() } }
        }

        // Android 9 still lets an app switch the radios (setWifiEnabled is refused from Android 10 on).
        @Suppress("DEPRECATION")
        @JavascriptInterface fun wifi(on: Boolean) {
            try { wifi()?.isWifiEnabled = on } catch (_: SecurityException) {}
        }

        @SuppressLint("MissingPermission")
        @JavascriptInterface fun bt(on: Boolean) {
            try { bluetooth()?.let { if (on) it.enable() else it.disable() } } catch (_: SecurityException) {}
        }

        /** The list of networks or devices, the screen the car's status bar opens. */
        @JavascriptInterface fun settings(which: String) {
            val action = if (which == "bt") android.provider.Settings.ACTION_BLUETOOTH_SETTINGS else android.provider.Settings.ACTION_WIFI_SETTINGS
            main.post {
                try { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
            }
        }

        // The page's slider runs 0..255; the car's backlight level runs 0..100 (carmanager's own defaults are 40 and 70).
        // shortcut: 0..100 assumed from those defaults; read the car's max (not yet known) if the ends feel wrong.
        @JavascriptInterface fun brightness(): Int =
            carCall(AdayoKey.TX_GET_BACKLIGHT_LEVEL)?.let { (it.coerceIn(0, 100) * 255 / 100.0).roundToInt() } ?: 128

        @JavascriptInterface fun setBrightness(v: Int) {
            carCall(AdayoKey.TX_SET_BACKLIGHT_LEVEL, (v.coerceIn(0, 255) * 100 / 255.0).roundToInt())
        }

        @JavascriptInterface fun ambient(): Int = settings.adayoClimateAmbient

        @JavascriptInterface fun setAmbient(i: Int) { settings.adayoClimateAmbient = i }

        @JavascriptInterface fun setTheme(i: Int) { settings.adayoClimateTheme = i.coerceIn(0, 2) }

        /** Spy mode's agent settings (JSON text), kept by the app so they survive reinstalls of the page. */
        @JavascriptInterface fun getPref(key: String): String = aegisPrefs.getString(key, "") ?: ""

        @JavascriptInterface fun setPref(key: String, value: String) { aegisPrefs.edit().putString(key, value).apply() }

        /** The spy handler speaks through Android's text-to-speech; the first line waits for the engine to start. */
        @JavascriptInterface fun speak(text: String, voice: Int) {
            main.post {
                if (tts == null) tts = TextToSpeech(context) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.language = Locale.UK
                        ttsReady = true
                        pendingLine?.let { speakNow(it.first, it.second) }
                    }
                    pendingLine = null
                }
                if (ttsReady) speakNow(text, voice) else pendingLine = text to voice
            }
        }
    }

    companion object {
        /** The strip attached last (Android Auto's or the home screen's), for voice control. */
        @Volatile private var shownStrip: java.lang.ref.WeakReference<ClimateStrip>? = null
        /** The bottom bar attached last, for ambience colour changes. */
        @Volatile private var shownBar: java.lang.ref.WeakReference<ClimateStrip>? = null

        /** Opens the panel on its spy mode tab; false when no strip is on screen. Any thread. */
        fun openSpyMode(): Boolean {
            val strip = shownStrip?.get() ?: return false
            // openSpy is the only global the page offers (made by build-app.py; the rest lives in a closure).
            val js = "window.openSpy&&openSpy()"
            strip.main.post {
                if (Build.VERSION.SDK_INT >= 19) strip.evaluateJavascript(js, null) else strip.loadUrl("javascript:$js")
            }
            return true
        }

        /** Shows a new ambience colour on the strip on screen at once (others pick it up when they next load). Any thread. */
        fun applyAmbient(index: Int) {
            for (strip in listOfNotNull(shownStrip?.get(), shownBar?.get())) strip.main.post {
                val js = "window.applyAmb&&applyAmb($index)"
                if (Build.VERSION.SDK_INT >= 19) strip.evaluateJavascript(js, null) else strip.loadUrl("javascript:$js")
            }
        }

        /** The mock-up is drawn for a 1920 px wide screen; the strip takes 11.5% of it. */
        private const val DESIGN_WIDTH = 1920f
        private const val WIDTH_SHARE = 0.115f
        private const val BAR_SHARE = 60f / 1920f

        private fun screenWidth() = Resources.getSystem().displayMetrics.widthPixels

        /** Strip width in pixels (221 on a 1920 px screen); the right inset reserves the same width for it. */
        fun width() = (screenWidth() * WIDTH_SHARE).roundToInt()

        /** Bar height in pixels: 60 on a 1920 px wide screen, the bottom gap Android Auto already leaves free. */
        fun barHeight() = (screenWidth() * BAR_SHARE).roundToInt()

        /** Shows the strip or the bar in [parent], whichever the settings ask for (never both), and removes the other. */
        fun sync(parent: FrameLayout) {
            val settings = Settings(parent.context)
            val want: Boolean? = when { settings.adayoClimateBar -> true; settings.adayoClimateStrip -> false; else -> null }
            val shown = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<ClimateStrip>()
            shown.filter { it.isBar != want }.forEach { parent.removeView(it) }
            if (want != null && shown.none { it.isBar == want }) attach(parent)
        }

        /** Puts the strip on the right edge of [parent] between the top and bottom insets like Android Auto,
         *  or the bar along the bottom edge, as the settings ask. */
        fun attach(parent: FrameLayout) {
            val settings = Settings(parent.context)
            if (!settings.adayoClimateBar && !settings.adayoClimateStrip) return
            val hvac = AdayoHvac.connect() ?: return
            if (settings.adayoClimateBar) {
                parent.addView(ClimateStrip(parent.context, hvac, settings, isBar = true), FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, barHeight(), Gravity.BOTTOM,
                ))
                return
            }
            parent.addView(ClimateStrip(parent.context, hvac, settings), FrameLayout.LayoutParams(
                width(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END,
            ).apply {
                topMargin = settings.insetTop
                bottomMargin = settings.insetBottom
            })
        }
    }
}
