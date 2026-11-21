package com.example.citygame.session

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Paint
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.MainActivity
import com.example.citygame.R
import com.example.citygame.data.catalog.*
import com.example.citygame.domain.model.*
import com.example.citygame.ui.localization.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.text.Normalizer

/** One real catalog/selector/game pass, on the existing API24 AVD only. */
class EnglishAcceptanceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val evidence get() = File(ins.targetContext.getExternalFilesDir(null), "stage_22").apply { mkdirs() }
    private fun capture(name: String) {
        ins.waitForIdleSync()
        // Configuration/insets can settle before the emulator's surface rotation animation ends.
        android.os.SystemClock.sleep(800)
        ui.waitForIdle()
        val bitmap = ins.uiAutomation.takeScreenshot()
        File(evidence, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun productionEnglishCatalogPresentationPersistenceAndGame() {
        val catalogFile = File(ins.targetContext.cacheDir, "stage22-inspection.sqlite")
        ins.targetContext.assets.open("catalog/cities-ru.sqlite").use { source -> catalogFile.outputStream().use { source.copyTo(it) } }
        val db = SQLiteDatabase.openDatabase(catalogFile.path, null, SQLiteDatabase.OPEN_READONLY)
        fun count(sql: String) = db.rawQuery(sql, null).use { it.moveToFirst(); it.getInt(0) }
        try {
            assertEquals(31717, count("SELECT COUNT(*) FROM city_names WHERE language='en' AND isCanonical=1"))
            assertEquals(34831, count("SELECT COUNT(*) FROM city_names WHERE language='ru' AND isCanonical=1"))
            assertTrue(count("SELECT COUNT(*) FROM city_names WHERE language='en' AND normalizedKey='london'") > 0)
            assertEquals(0, count("SELECT COUNT(*) FROM city_names WHERE language='ru' AND normalizedKey='london'"))
            assertTrue(count("SELECT COUNT(*) FROM city_names WHERE language='ru' AND normalizedKey='москва'") > 0)
            val strings = GameStrings(ins.targetContext, GameLanguage.English)
            assertEquals("Perhaps 'London'?", strings.text(R.string.city_hint, "London"))
            assertEquals("Score: 9223372036854775807", strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
            assertEquals("Retry", strings.text(R.string.retry))
            val paint = Paint().apply { typeface = ResourcesCompat.getFont(ins.targetContext, R.font.russo_one_regular); textSize = 32f }
            val characters = mutableSetOf<Char>()
            db.rawQuery("SELECT displayName FROM city_names WHERE language='en'", null).use { rows ->
                while (rows.moveToNext()) Normalizer.normalize(rows.getString(0), Normalizer.Form.NFC).filter { it.isLetter() }.forEach(characters::add)
            }
            val missing = characters.filterNot { paint.hasGlyph(it.toString()) }
            File(evidence, "glyph-audit.txt").writeText("English display letters=${characters.size}\nMissing with platform fallback=$missing\n")
            assertTrue("Missing English display glyphs: $missing", missing.isEmpty())
            var originalLanguage = GameLanguage.Russian
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model; it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.waitUntil(60000) { model.state.value.canStart }
                originalLanguage = model.state.value.displayedSettings!!.language
                if (originalLanguage != GameLanguage.English) {
                    val languages = model.state.value.availableLanguages
                    val direction = if (languages.indexOf(originalLanguage) > languages.indexOf(GameLanguage.English))
                        R.string.previous_language else R.string.next_language
                    ui.onNodeWithContentDescription(GameStrings(ins.targetContext, originalLanguage).text(direction)).performClick()
                }
                ui.waitUntil(10000) { model.state.value.displayedSettings?.language == GameLanguage.English }
                ui.onNodeWithText("Start").assertIsDisplayed()
                ui.onNodeWithText("Scores").assertIsDisplayed()
                capture("english-menu")
                // Start immediately after selection; persistence is not a gate.
                ui.onNodeWithTag("menu-start").performClick()
                ui.waitUntil(90000) { model.state.value.canEdit }
                assertEquals(GameLanguage.English, model.state.value.session!!.config.language)
                fun nextName(typo: Boolean): String {
                    val session = model.state.value.session!!
                    val used = session.history.moves.map { it.city.id }.toSet()
                    return db.rawQuery("SELECT cityId,displayName FROM city_names WHERE language='en' AND isCanonical=1 AND firstLetter=? ORDER BY familiarityRank DESC", arrayOf(session.requiredFirstLetter.toString())).use { rows ->
                        var selected: String? = null
                        while (rows.moveToNext()) {
                            val name = rows.getString(1)
                            if (rows.getString(0) in used || name.length !in 7..18 || name.any { it !in 'A'..'Z' && it !in 'a'..'z' }) continue
                            if (typo) {
                                val exists = db.rawQuery("SELECT nameId FROM city_names WHERE language='en' AND normalizedKey=? LIMIT 1", arrayOf(name.removeRange(2, 3).lowercase(java.util.Locale.ROOT))).use { it.moveToFirst() }
                                if (exists) continue
                            }
                            selected = name; break
                        }
                        requireNotNull(selected) { "No acceptance candidate for ${session.requiredFirstLetter}" }
                    }
                }
                ui.onNodeWithTag("city-input").performTextReplacement(nextName(false))
                ui.onNodeWithTag("city-submit").performClick()
                ui.waitUntil(60000) { model.state.value.canEdit && model.state.value.session!!.history.moves.size >= 3 }
                val before = model.state.value.session!!.history.moves.size
                val typo = nextName(true).removeRange(2, 3)
                ui.onNodeWithTag("city-input").performTextReplacement(typo)
                ui.onNodeWithTag("city-submit").performClick()
                ui.waitUntil(60000) { model.state.value.game.hint != null }
                ui.onNodeWithTag("game-hint").performClick()
                assertEquals(before, model.state.value.session!!.history.moves.size)
                ui.onNodeWithTag("city-submit").performClick()
                ui.waitUntil(60000) { model.state.value.canEdit && model.state.value.session!!.history.moves.size > before }
                fun showIme(tag: String = "city-input") {
                    ui.onNodeWithTag(tag).performClick()
                    ui.waitUntil(15000) {
                        var visible = false
                        scenario.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                        visible
                    }
                }
                showIme(); capture("english-game-portrait-ime")
                scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                ui.waitUntil(15000) { var landscape = false; scenario.onActivity { landscape = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }; landscape }
                showIme(); capture("english-game-landscape-ime")
                ui.runOnIdle { model.coordinator.requestExit(ExitTarget.Menu) }
                ui.waitUntil(20000) { model.state.value.completion != null }
                ui.waitUntil(20000) { ui.onAllNodesWithText("Save and exit").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("Save and exit").assertExists()
                showIme("record-name"); ui.onNodeWithTag("record-name").performTextReplacement("EnglishTest")
                ui.waitUntil(10000) { model.state.value.completion?.name == "EnglishTest" }
                capture("english-dialog-landscape-ime")
                ui.onNodeWithText("Save and exit").performScrollTo().assertIsDisplayed()
                capture("english-dialog-landscape-ime-actions")
                scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.waitUntil(15000) { var portrait = false; scenario.onActivity { portrait = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT }; portrait }
                showIme("record-name"); capture("english-dialog-portrait-ime")
                ui.onNodeWithText("Save and exit").performScrollTo().performClick()
                ui.waitUntil(30000) { model.state.value.route == SessionRoute.Menu && model.state.value.canStart }
                ui.onNodeWithTag("menu-scores").performClick()
                ui.waitUntil(10000) { model.state.value.route == SessionRoute.Scores }
                capture("english-scores")
                ui.runOnIdle { model.coordinator.backToMenu(model.state.value.menuContext) }
                ui.waitUntil(10000) { model.state.value.canStart && model.state.value.settingsChange is SettingsChange.Idle }
            }
            // A fresh Activity/ViewModel reads the same persisted selection, without a restored game.
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(30000) { model.state.value.canStart }
                assertEquals(GameLanguage.English, model.state.value.displayedSettings!!.language)
                assertNull(model.state.value.session)
                ui.onNodeWithContentDescription("Previous language").performClick()
                ui.waitUntil(10000) { model.state.value.displayedSettings!!.language == GameLanguage.Russian }
                ui.onNodeWithText("Старт").assertExists()
                ui.onNodeWithTag("menu-start").performClick()
                ui.waitUntil(60000) { model.state.value.canEdit }
                assertEquals(GameLanguage.Russian, model.state.value.session!!.config.language)
                ui.runOnIdle { model.coordinator.requestExit(ExitTarget.Menu) }
                ui.waitUntil(20000) { model.state.value.completion != null }
                ui.runOnIdle { model.coordinator.confirmCompletion(model.state.value.completion!!.id) }
                ui.waitUntil(10000) { model.state.value.canStart }
                repeat(model.state.value.availableLanguages.indexOf(originalLanguage)) {
                    val current = model.state.value.displayedSettings!!.language
                    ui.onNodeWithContentDescription(GameStrings(ins.targetContext, current).text(R.string.next_language)).performClick()
                    ui.waitUntil(10000) {
                        model.state.value.displayedSettings!!.language != current && model.state.value.settingsChange is SettingsChange.Idle
                    }
                }
                ui.waitUntil(10000) { model.state.value.settingsChange is SettingsChange.Idle }
            }
        } finally { db.close(); catalogFile.delete() }
    }
}
