package com.andrerinas.openheadunit.utils

import android.content.Context
import com.andrerinas.openheadunit.BuildConfig
import com.andrerinas.openheadunit.connection.carkey.adayo.CarAdayoReceiver
import com.andrerinas.openheadunit.main.OnboardingActivity

/**
 * Starts a fresh install with the BJ30e's settings, bundled as a settings backup in assets.
 * Runs once: an existing install (any stored setting) only gets the flag, so an update never
 * overwrites what the user changed. The Wi-Fi Direct name and passphrase are left out of the file;
 * the app draws a new pair on first bring-up. Release builds only, so debug builds and their
 * tests keep the app's own defaults.
 */
object BundledDefaults {

    const val ASSET = "bj30e-default-settings.json"
    private const val APPLIED_KEY = "bundled-defaults-applied"

    fun applyOnce(context: Context) {
        if (BuildConfig.DEBUG) return
        try {
            val prefs = context.getSharedPreferences(Settings.PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(APPLIED_KEY, false)) return
            if (shouldImport(prefs.all.keys)) {
                val json = context.assets.open(ASSET).bufferedReader().use { it.readText() }
                val result = SettingsBackupManager.importFromJson(context, json)
                AppLog.i("BundledDefaults: fresh install, applied ${result.importedKeys} bundled settings")
                // Settings backups leave out the wizard flags and the BJ30e keys: the bundled settings already
                // are the setup, so skip the wizard (and its safety step) and turn the climate strip on.
                prefs.edit()
                    .putBoolean("has-accepted-disclaimer", true)
                    .putBoolean("has-completed-setup-wizard", true)
                    .putInt("onboarding-version", OnboardingActivity.CURRENT_ONBOARDING_VERSION)
                    // Only where the car service exists; elsewhere the strip's reserved width would squeeze Android Auto.
                    .putBoolean("adayo-climate-strip", CarAdayoReceiver().isSupportedOn(context))
                    .apply()
            }
            prefs.edit().putBoolean(APPLIED_KEY, true).apply()
        } catch (e: Exception) {
            // Before the first unlock the prefs are unreadable; the next start tries again.
            AppLog.w("BundledDefaults: not applied: ${e.message}")
        }
    }

    /** Only a store with no settings at all is a fresh install. */
    internal fun shouldImport(storedKeys: Set<String>): Boolean = storedKeys.isEmpty()
}
