package com.andrerinas.openheadunit.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Settings › Voice control: on/off, wake word, Gemini key and voice (with a preview), and the offline pack. */
object VoiceSettingsDialog {

    fun show(context: Context, onSaved: () -> Unit = {}) {
        val prefs = VoicePrefs(context)
        val main = Handler(Looper.getMainLooper())
        val d = context.resources.displayMetrics.density
        val pad = (16 * d).toInt()
        fun label(text: String, size: Float = 15f) = TextView(context).apply { this.text = text; textSize = size; setPadding(0, pad / 2, 0, 0) }

        val enabled = CheckBox(context).apply { text = "Voice control on (★ button and \"Hi BJ\")"; isChecked = prefs.enabled }
        val wake = CheckBox(context).apply { text = "Listen for \"Hi BJ\" / \"Hello BJ\""; isChecked = prefs.wakeWord }
        val welcome = CheckBox(context).apply { text = "Welcome greeting when the car starts"; isChecked = prefs.welcome }
        val callName = EditText(context).apply {
            hint = prefs.driverName
            setSingleLine()
            setText(prefs.callName)
        }
        val key = EditText(context).apply {
            hint = "Paste your Gemini API key here"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setSingleLine()
            setText(prefs.apiKey)
        }
        val voices = GeminiLive.VOICES
        val voice = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, voices.map { "${it.first} (${it.second})" })
            setSelection(voices.indexOfFirst { it.first == prefs.voice }.coerceAtLeast(0))
        }
        val previewStatus = label("", 13f)
        val preview = Button(context).apply { text = "Preview voice" }
        preview.setOnClickListener {
            prefs.apiKey = key.text.toString()
            val name = voices[voice.selectedItemPosition].first
            preview.isEnabled = false
            previewStatus.text = "Playing $name…"
            VoiceAssistant.preview(context, name) { error ->
                main.post { preview.isEnabled = true; previewStatus.text = error ?: "" }
            }
        }
        val model = EditText(context).apply { setSingleLine(); setText(prefs.model); textSize = 14f }

        val packStatus = label("", 14f)
        val download = Button(context).apply { text = "Download offline pack (40 MB)" }
        fun showPack() {
            val ready = OfflineModel.isReady(context)
            packStatus.text = if (ready) "Offline pack installed: \"Hi BJ\" and the fixed commands work without internet."
            else "Offline pack not installed. Needed for \"Hi BJ\" and for commands without internet."
            download.text = if (ready) "Download offline pack again" else "Download offline pack (40 MB)"
        }
        showPack()
        download.setOnClickListener {
            download.isEnabled = false
            Thread {
                val error = try {
                    OfflineModel.download(context) { pct -> main.post { packStatus.text = "Downloading… $pct%" } }
                    null
                } catch (e: Exception) { e.message ?: "download failed" }
                main.post {
                    download.isEnabled = true
                    showPack()
                    if (error != null) packStatus.text = "Download failed: $error. Check the internet and try again."
                }
            }.start()
        }

        val notes = label("", 13f)
        val needsMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        val needsOverlay = Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(context)
        notes.text = listOfNotNull(
            if (needsMic) "Microphone permission is needed: you'll be asked when you press Save." else null,
            if (needsOverlay) "To see the Listening / Thinking pill over Android Auto, allow \"Display over other apps\" (button below)." else null,
        ).joinToString("\n")

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(enabled)
            addView(wake)
            addView(welcome)
            addView(label("What BJ calls you (empty = Agent + your agent name)"))
            addView(callName)
            addView(label("Gemini API key (free from aistudio.google.com/apikey)"))
            addView(key)
            addView(label("Assistant voice"))
            addView(voice)
            addView(preview)
            addView(previewStatus)
            addView(label("Offline pack"))
            addView(packStatus)
            addView(download)
            addView(label("Gemini model (change only if Google renames it)", 13f))
            addView(model)
            addView(notes)
            if (needsOverlay) addView(Button(context).apply {
                text = "Allow display over other apps"
                setOnClickListener {
                    context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            })
        }

        MaterialAlertDialogBuilder(context, R.style.DarkAlertDialog)
            .setTitle("Voice control")
            .setView(ScrollView(context).apply { addView(root) })
            .setPositiveButton("Save") { _, _ ->
                prefs.enabled = enabled.isChecked
                prefs.wakeWord = wake.isChecked
                prefs.welcome = welcome.isChecked
                prefs.callName = callName.text.toString()
                prefs.apiKey = key.text.toString()
                prefs.voice = voices[voice.selectedItemPosition].first
                prefs.model = model.text.toString()
                if (prefs.enabled && needsMic && context is Activity) {
                    ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.RECORD_AUDIO), 7301)
                }
                if (prefs.enabled) VoiceAssistant.restart(context) else VoiceAssistant.stop()
                onSaved()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
