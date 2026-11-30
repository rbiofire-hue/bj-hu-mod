package com.andrerinas.openheadunit.utils

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.app.Application
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class BundledDefaultsTest {

    @Test
    fun `only an empty store is a fresh install`() {
        assertTrue(BundledDefaults.shouldImport(emptySet()))
        assertFalse(BundledDefaults.shouldImport(setOf("night-mode")))
    }

    @Test
    fun `the bundled file parses and leaves out the Wi-Fi Direct identity`() {
        val json = File("src/main/assets/${BundledDefaults.ASSET}").readText()
        val settings = JSONObject(json).getJSONObject("settings")
        assertFalse(settings.has("wifi-direct-group-name"))
        assertFalse(settings.has("wifi-direct-group-passphrase"))
        val data = SettingsBackupManager.parseImportJson(json)
        assertEquals(0, data.skippedKeys)
        assertTrue(data.values.size > 100)
    }
}
