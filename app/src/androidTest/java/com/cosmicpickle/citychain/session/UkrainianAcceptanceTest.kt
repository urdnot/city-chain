package com.cosmicpickle.citychain.session

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.catalog.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.ui.localization.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Bounded UK acceptance on the existing emulator; never changes phone settings. */
class UkrainianAcceptanceTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private val evidence get()=File(ins.targetContext.getExternalFilesDir(null),"stage_21").apply { mkdirs() }
    private fun capture(name: String) {
        ins.waitForIdleSync(); SystemClock.sleep(800); ui.waitForIdle()
        val bitmap=ins.uiAutomation.takeScreenshot()
        File(evidence,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
    }

    @Test fun ukrainianPresentationGameAndKeyboardInBothOrientations() {
        val paint=Paint().apply { typeface=ResourcesCompat.getFont(ins.targetContext,R.font.russo_one_regular);textSize=32f }
        for(ch in "ҐґЄєІіЇї") assertTrue("Missing Russo One glyph $ch",paint.hasGlyph(ch.toString()))
        val strings=GameStrings(ins.targetContext,GameLanguage.Ukrainian)
        assertEquals("Українська",strings.text(R.string.language_ukrainian))
        assertEquals("Може, «Київ»?",strings.text(R.string.city_hint,"Київ"))
        assertEquals("Рахунок: 9223372036854775807",strings.text(R.string.score_description,Long.MAX_VALUE.toString()))
        val catalog=File(ins.targetContext.cacheDir,"stage21-inspection.sqlite")
        ins.targetContext.assets.open("catalog/cities-ru.sqlite").use { source -> catalog.outputStream().use { source.copyTo(it) } }
        val db=SQLiteDatabase.openDatabase(catalog.path,null,SQLiteDatabase.OPEN_READONLY)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model=it.model; it.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.waitUntil(30000) { model.state.value.canStart }
                val languages=model.state.value.availableLanguages
                assertTrue(GameLanguage.Ukrainian in languages)
                while(model.state.value.displayedSettings!!.language!=GameLanguage.Ukrainian) {
                    val language=model.state.value.displayedSettings!!.language
                    val direction=if(languages.indexOf(language)<languages.indexOf(GameLanguage.Ukrainian)) 1 else -1
                    val label=GameStrings(ins.targetContext,language).text(if(direction>0) R.string.next_language else R.string.previous_language)
                    ui.onNodeWithContentDescription(label).performClick()
                    ui.waitUntil(10000) { model.state.value.displayedSettings!!.language!=language }
                }
                ui.onNodeWithText("Старт").assertIsDisplayed();ui.onNodeWithText("Досягнення").assertIsDisplayed()
                capture("uk-menu")
                ui.onNodeWithTag("menu-start").performClick()
                ui.waitUntil(90000) { model.state.value.canEdit }
                assertEquals(GameLanguage.Ukrainian,model.state.value.session!!.config.language)
                fun nextName(typo: Boolean): String {
                    val session=model.state.value.session!!
                    val used=session.history.moves.map { it.city.id }.toSet()
                    db.rawQuery("SELECT cityId,displayName FROM city_names WHERE language='uk' AND isCanonical=1 AND firstLetter=? ORDER BY familiarityRank DESC, nameId",
                        arrayOf(session.requiredFirstLetter.toString())).use { rows ->
                        while(rows.moveToNext()) {
                            val name=rows.getString(1)
                            if(rows.getString(0) in used || name.length<6) continue
                            if(typo) {
                                val key=com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.ukrainian.normalizer.normalize(name.removeRange(2,3)) as?
                                    com.cosmicpickle.citychain.domain.language.NameNormalizationResult.Success ?: continue
                                val exists=db.rawQuery("SELECT nameId FROM city_names WHERE language='uk' AND normalizedKey=? LIMIT 1",arrayOf(key.key)).use { it.moveToFirst() }
                                if(exists) continue
                            }
                            return name
                        }
                    }
                    error("No playable UK acceptance candidate")
                }
                ui.onNodeWithTag("city-input").performTextReplacement(nextName(false))
                ui.onNodeWithTag("city-submit").performClick()
                ui.waitUntil(60000) { model.state.value.canEdit && model.state.value.session!!.history.moves.size>=3 }
                val before=model.state.value.session!!.history.moves.size
                ui.onNodeWithTag("city-input").performTextReplacement(nextName(true).removeRange(2,3))
                ui.onNodeWithTag("city-submit").performClick()
                ui.waitUntil(60000) { model.state.value.game.hint!=null }
                ui.onNodeWithTag("game-hint").performClick()
                assertEquals(before,model.state.value.session!!.history.moves.size)
                ui.onNodeWithTag("city-submit").performClick()
                ui.waitUntil(60000) { model.state.value.canEdit && model.state.value.session!!.history.moves.size>before }
                fun showIme(tag: String="city-input") {
                    ui.onNodeWithTag(tag).performTouchInput { click() }
                    // Back can leave this already-focused editor's IME session hidden on API 24.
                    // Explicitly request the keyboard as test setup; do not change device settings.
                    scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).show(WindowInsetsCompat.Type.ime()) }
                    ui.waitUntil(15000) {
                        var visible=false
                        scenario.onActivity { visible=ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==true }
                        visible
                    }
                }
                fun hideIme() {
                    var visible=false
                    scenario.onActivity { visible=ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==true }
                    if(visible) androidx.test.espresso.Espresso.pressBack()
                    ui.waitUntil(15000) {
                        scenario.onActivity { visible=ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==true }
                        !visible
                    }
                    assertNull(model.state.value.completion)
                }
                hideIme()
                capture("uk-game-portrait")
                showIme();capture("uk-game-portrait-ime")
                scenario.onActivity { it.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                ui.waitUntil(15000) { var rotated=false; scenario.onActivity { rotated=it.resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE };rotated }
                showIme();capture("uk-game-landscape-ime")
                hideIme();capture("uk-game-landscape")
                showIme()
                ui.runOnIdle { model.coordinator.requestExit() }
                ui.waitUntil(20000) { model.state.value.completion!=null }
                ui.onNodeWithText("Вийти без збереження").assertExists()
                showIme("record-name");ui.onNodeWithTag("record-name").performTextReplacement("UkTest")
                ui.waitUntil(10000) { model.state.value.completion?.name=="UkTest" }
                capture("uk-dialog-landscape-ime")
                scenario.onActivity { it.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.waitUntil(15000) { var rotated=false;scenario.onActivity { rotated=it.resources.configuration.orientation==Configuration.ORIENTATION_PORTRAIT };rotated }
                showIme("record-name");capture("uk-dialog-portrait-ime")
                ui.onNodeWithText("Зберегти й вийти").performScrollTo().performClick()
                ui.waitUntil(30000) { model.state.value.canStart && model.state.value.route==SessionRoute.Menu }
                ui.onNodeWithTag("menu-scores").performClick()
                ui.waitUntil(10000) { model.state.value.route==SessionRoute.Scores };capture("uk-scores")
                ui.runOnIdle { model.coordinator.backToMenu(model.state.value.menuContext) }
                ui.waitUntil(10000) { model.state.value.canStart && model.state.value.settingsChange is SettingsChange.Idle }
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: GameViewModel;scenario.onActivity { model=it.model }
                ui.waitUntil(30000) { model.state.value.canStart }
                assertEquals(GameLanguage.Ukrainian,model.state.value.displayedSettings!!.language)
                assertNull(model.state.value.session)
            }
        } finally { db.close();catalog.delete() }
    }

    @Test fun catalogViewsReleaseAcrossRussianUkrainianEnglishAndRestart() {
        val provider=AndroidCatalogProvider(ins.targetContext)
        val report=org.json.JSONArray()
        for(language in listOf(GameLanguage.Russian,GameLanguage.Ukrainian,GameLanguage.English,GameLanguage.Ukrainian)) {
            assertEquals(0,provider.retainedViewCount)
            val start=SystemClock.elapsedRealtime()
            val bundle=provider.getOrOpen(language)
            assertTrue(bundle.ownsPayload)
            assertTrue(bundle.playerLookup.findExact(when(language) { GameLanguage.Russian->"москва";GameLanguage.English->"london";else->"київ" }).isNotEmpty())
            report.put(org.json.JSONObject().put("language",language.code).put("open_ms",SystemClock.elapsedRealtime()-start))
            bundle.close();assertFalse(bundle.ownsPayload);assertEquals(0,provider.retainedViewCount)
        }
        File(evidence,"catalog-lifetime.json").writeText(report.toString(2))
    }
}
