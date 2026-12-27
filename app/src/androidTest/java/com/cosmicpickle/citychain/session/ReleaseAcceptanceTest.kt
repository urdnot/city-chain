package com.cosmicpickle.citychain.session

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.BuildConfig
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.catalog.AndroidCatalogProvider
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.ui.localization.GameStrings
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Runs against the QA-signed production release APK, not a prototype/fixture backend. */
class ReleaseAcceptanceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun scrollLandscapeBody(toBottom: Boolean) {
        val body = ui.onNodeWithTag("landscape-game-body")
        val range = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        val target = if (toBottom) range.maxValue() else 0f
        val delta = target - range.value()
        if (delta != 0f) {
            body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
            ui.waitForIdle()
        }
    }

    private fun capture(name: String) {
        ui.waitForIdle(); ins.waitForIdleSync(); SystemClock.sleep(1000)
        val dir = File(ins.targetContext.getExternalFilesDir(null), "release-acceptance").apply { mkdirs() }
        ins.uiAutomation.takeScreenshot().let { b -> File(dir,"$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }; b.recycle() }
    }
    @Test fun productionReleaseAllLanguagesBothOrientations() {
        assumeFalse("Install the QA release target for this dedicated run", ins.targetContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: GameViewModel; scenario.onActivity { model=it.model }
            fun ready() { ui.waitUntil(20000) { model.state.value.canStart }; ui.waitForIdle() }
            ready()
            val args=InstrumentationRegistry.getArguments()
            for (lang in listOf(GameLanguage.Russian,GameLanguage.Ukrainian,GameLanguage.English)
                .filter { args.getString("qaLanguage").let { code -> code==null || code==it.code } }) {
                while(model.state.value.selectedSettings!!.language!=lang) {
                    val state=model.state.value
                    model.coordinator.changeLanguage(if(state.availableLanguages.indexOf(lang)>state.availableLanguages.indexOf(state.selectedSettings!!.language)) 1 else -1,state.menuContext)
                    ui.waitUntil(5000) { model.state.value.selectedSettings!!.language!=state.selectedSettings!!.language };ready()
                }
                for (landscape in listOf(false,true)) {
                    if(args.getString("qaOrientation").let { it!=null && it!=(if(landscape) "landscape" else "portrait") }) continue
                    scenario.onActivity { it.requestedOrientation=if(landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                    SystemClock.sleep(700);ready()
                    val target=if(landscape) Difficulty.Hard else Difficulty.Easy
                    val levels=listOf(Difficulty.Easy,Difficulty.Medium,Difficulty.Hard)
                    while(model.state.value.selectedSettings!!.difficulty!=target) {
                        val state=model.state.value
                        model.coordinator.changeDifficulty(if(levels.indexOf(target)>levels.indexOf(state.selectedSettings!!.difficulty)) 1 else -1,state.menuContext)
                        ui.waitUntil(5000) { model.state.value.selectedSettings!!.difficulty!=state.selectedSettings!!.difficulty };ready()
                    }
                    val requestedTheme=args.getString("qaTheme")
                    if(requestedTheme==null) model.toggleTheme()
                    else repeat(3) { if(model.theme.value?.code!=requestedTheme) model.toggleTheme() }
                    ui.waitForIdle()
                    val strings=GameStrings(ins.targetContext,lang)
                    if(args.getString("qaBoundary")=="true") {
                        ui.onNodeWithTag("menu-about").performScrollTo().performClick()
                        ui.waitUntil(10000) { ui.onAllNodesWithTag("about-paragraph-0").fetchSemanticsNodes().isNotEmpty() }
                        capture("boundary-${lang.code}-about")
                        ui.onNodeWithContentDescription(strings.text(R.string.back_menu)).performClick();ready()
                        ui.onNodeWithTag("menu-scores").performScrollTo().performClick()
                        ui.waitUntil(10000) { model.state.value.route==SessionRoute.Scores }
                        capture("boundary-${lang.code}-scores")
                        ui.onNodeWithContentDescription(strings.text(R.string.back_menu)).performClick();ready()
                    }
                    ui.onNodeWithTag("menu-start").performScrollTo().performClick()
                    ui.waitUntil(20000) { model.state.value.canSubmit }
                    val prefix="${lang.code}-${if(landscape) "landscape" else "portrait"}"
                    capture("$prefix-start")
                    val provider=AndroidCatalogProvider(ins.targetContext)
                    provider.getOrOpen(lang).use { owner ->
                        repeat(2) { index ->
                            val state=model.state.value;val before=state.session!!.history.moves.size
                            val letter=state.session!!.requiredFirstLetter!!
                            val candidates=owner.read { owner.query("SELECT displayName,normalizedKey FROM city_names WHERE language=? AND firstLetter=? AND isCanonical=1 ORDER BY familiarityRank DESC LIMIT 100",arrayOf(lang.code,letter.toString())).use { rows -> buildList { while(rows.moveToNext()) add(rows.getString(0) to rows.getString(1)) } } }
                            val resolver=CityNameResolver(owner.playerLookup)
                            val input=candidates.first { (name,key) -> key.length>=6 && resolver.resolve(key.removeRange(2,3),letter) is NameResolution.Fuzzy && state.session!!.history.moves.none { move -> move.playedName==name } }
                            val draft=if(index==0) input.first else input.second.removeRange(2,3)
                            ui.onNodeWithTag("city-input").performScrollTo().performClick().performTextReplacement(draft)
                            ui.onNodeWithTag("city-submit").performClick()
                            if(index==1) {
                                ui.waitUntil(15000) { model.state.value.canSubmit && model.state.value.game.message is GameMessage.Rejected }
                                ui.onNodeWithTag("game-hint").assertDoesNotExist()
                                // Scroll the whole column so the pinned score bar cannot cover the rejection message.
                                if (landscape) scrollLandscapeBody(toBottom = false)
                                ui.onNodeWithTag("game-message").performScrollTo().assertIsDisplayed()
                                capture("$prefix-typo")
                                if (landscape) scrollLandscapeBody(toBottom = true)
                                ui.onNodeWithTag("city-input").performScrollTo().performTextReplacement(input.first)
                                ui.waitUntil(5000) { model.state.value.draft == input.first && model.state.value.canSubmit }
                                ui.onNodeWithTag("city-submit").performScrollTo().assertIsDisplayed().performClick()
                            }
                            ui.waitUntil(20000) { model.state.value.session!!.history.moves.size>=before+2 && model.state.value.canSubmit }
                            assertTrue(model.state.value.session!!.humanScore>0)
                            capture("$prefix-move$index")
                        }
                    }
                    ui.onNodeWithContentDescription(strings.text(R.string.back_menu)).performClick()
                    ui.waitUntil(10000) { model.state.value.completion!=null }
                    ui.waitUntil(10000) { ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().isNotEmpty() }
                    ui.onNodeWithText(strings.text(R.string.exit)).performScrollTo().performClick()
                    ui.waitUntil(20000) { model.state.value.route == SessionRoute.Results }
                    ui.onNodeWithTag("results-exit").performClick()
                    ready();capture("$prefix-menu")
                }
            }
        }
    }
}
