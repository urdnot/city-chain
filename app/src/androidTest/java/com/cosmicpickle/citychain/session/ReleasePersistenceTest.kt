package com.cosmicpickle.citychain.session

import android.os.Build
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.domain.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Explicit seed/check phases for a disposable emulator update; never run on a phone. */
class ReleasePersistenceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private fun isolated() { check(Build.HARDWARE in listOf("ranchu", "goldfish")) { "Disposable emulator only" } }
    @Test fun seedPreviousRelease() {
        isolated()
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val settings=SettingsStorage.get(context)
        runBlocking { settings.setLanguage(GameLanguage.Ukrainian);settings.setDifficulty(Difficulty.Hard) }
        val appearance=settings as AppearanceSettingsPort
        runBlocking { withTimeout(5000) { appearance.theme.first { it!=null } } }
        while(appearance.theme.value!=AppThemeMode.Notebook) appearance.toggleTheme()
        // Allow queued writes; the separate post-install process verifies durable values.
        Thread.sleep(500)
        runBlocking { assertEquals(SaveScoreResult.Saved,HighScoresStorage.get(context).save("QAOLD",9999)) }
    }
    @Test fun verifyUpdateAndNoSessionResume() {
        isolated()
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val settings=SettingsStorage.get(context)
        val value=runBlocking { settings.read() }
        assertEquals(GameLanguage.Ukrainian,value.language);assertEquals(Difficulty.Hard,value.difficulty)
        val appearance=settings as AppearanceSettingsPort
        assertEquals(AppThemeMode.Notebook,runBlocking { withTimeout(5000) { appearance.theme.first { it!=null } } })
        assertTrue(runBlocking { HighScoresStorage.get(context).readTopTen() }.any { it.playerName=="QAOLD" && it.score==9999L })
        assertTrue(runBlocking { HighScoresStorage.get(context).readPersonalTopTen() }.any { it.playerName=="QAOLD" && it.score==9999L })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model:GameViewModel;scenario.onActivity { model=it.model }
            ui.waitUntil(15000) { model.state.value.canStart }
            assertEquals(SessionRoute.Menu,model.state.value.route);assertNull(model.state.value.session)
        }
    }
}
