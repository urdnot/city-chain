package com.cosmicpickle.citychain

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ApplicationLabelTest {
    @Test
    fun applicationAndLauncherUseLocalizedLabels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = context.packageManager
        val launcher = checkNotNull(pm.getLaunchIntentForPackage(context.packageName)?.component)
        val activity = pm.getActivityInfo(launcher, 0)
        for ((tag, expected) in mapOf(
            "ru-RU" to "Города",
            "uk-UA" to "Міста",
            "en-US" to "City Chain",
            "pl-PL" to "City Chain",
        )) {
            val config = Configuration().apply { setLocale(Locale.forLanguageTag(tag)) }
            val localized = context.createConfigurationContext(config)
            assertEquals("Application ($tag)", expected, localized.getString(context.applicationInfo.labelRes))
            assertEquals("Launcher ($tag)", expected, localized.getString(activity.labelRes))
        }
    }
}
