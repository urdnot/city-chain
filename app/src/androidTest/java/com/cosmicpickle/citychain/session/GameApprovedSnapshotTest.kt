package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.scores.configuredStarters
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Production MainActivity/AppRoot/coordinator wiring, with isolated fixture ports and no user-data writes. */
class GameApprovedSnapshotTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    @Test fun approvedPositionThroughProductionWiring() {
        val workers = mutableListOf<TrackedWorker>()
        val scores = object : com.cosmicpickle.citychain.data.scores.HighScoresRepository by TestScores {
            override val topTen = flowOf(configuredStarters)
            override suspend fun readTopTen() = configuredStarters
        }
        var starts = 0
        val runtime = GameRuntimeFactory { settings, _ -> object : GameRuntime {
            override val config = SessionConfig(settings.language, settings.difficulty, "snapshot-rules", "snapshot-catalog")
            override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData> = error("Snapshot must not query catalog")
            override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                check(command is EngineCommand.Start)
                starts++
                fun move(id: String, name: String, player: Player, letter: Char, points: Long = 0) = Move(player,
                    City(id, mapOf(GameLanguage.Russian to CityNames(name)), countryNames = mapOf("ru" to if (name == "Волгоград") "Россия" else "Украина")), GameLanguage.Russian, letter,
                    LetterRange(name.lastIndex, name.length), points)
                val accepted = listOf(move("k", "Киев", Player.App, 'в'), move("v", "Волгоград", Player.Human, 'д', 1000), move("d", "Днепр", Player.App, 'р'))
                return EngineResult.AlreadyApplied(GameSession.newGame(command.header.sessionId, config).withAcceptedHistory(accepted))
            }
            override fun close() = Unit
        } }
        MenuTestHost.factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val worker = TrackedWorker().also(workers::add)
                @Suppress("UNCHECKED_CAST")
                return GameViewModel { GameCoordinator(it, TestSettings, scores, runtime, worker) } as T
            }
        }
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(20000) { model.state.value.canStart }
                fun capture(name: String) {
                    ui.waitForIdle(); instrumentation.waitForIdleSync(); SystemClock.sleep(if (name == "menu-ready") 1000 else 500)
                    val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "country-caption-integrated").apply { mkdirs() }
                    val file = File(dir, "$name.png")
                    file.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
                    // UTP uninstalls the test app afterwards; preserve only these generated captures.
                    shell("mkdir -p /data/local/tmp/country-caption-integrated")
                    shell("cp ${file.absolutePath} /data/local/tmp/country-caption-integrated/$name.png")
                    if (name == "game-ime-open") {
                        // Native, unedited samples while the editor remains focused.
                        for (frame in 0..3) {
                            SystemClock.sleep(350)
                            val candidate = File(dir, "$name-frame-$frame.png")
                            candidate.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
                            shell("cp ${candidate.absolutePath} /data/local/tmp/country-caption-integrated/${candidate.name}")
                        }
                    }
                    val details = JSONObject().put("file", "$name.png").put("source", "MainActivity/AppRoot/GameScreen with isolated ports")
                    if (name.startsWith("game-")) {
                        val bounds = JSONObject()
                        for (tag in listOf("game-viewport", "game-history", "city-input", "city-submit")) {
                            val rect = ui.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
                            bounds.put(tag, JSONArray(listOf(rect.left, rect.top, rect.right, rect.bottom)))
                        }
                        details.put("boundsPx", bounds).put("mode", ui.onNodeWithTag("game-body").fetchSemanticsNode()
                            .config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription])
                        details.put("history", JSONArray(model.state.value.session!!.history.moves.map { it.playedName }))
                            .put("score", model.state.value.session!!.humanScore)
                        val cache = model.imeLayoutCache.imeCache.value.heights
                        details.put("imeAvailableHeightPx", cache.imeAvailableHeightPx ?: JSONObject.NULL)
                            .put("baseAvailableHeightPx", cache.baseAvailableHeightPx ?: JSONObject.NULL)
                        val ime = File(dir, "$name-ime.txt").apply { writeText(shell("dumpsys input_method")) }
                        shell("cp ${ime.absolutePath} /data/local/tmp/country-caption-integrated/${ime.name}")
                    }
                    val metadata = File(dir, "$name.json").apply { writeText(details.toString(2)) }
                    shell("cp ${metadata.absolutePath} /data/local/tmp/country-caption-integrated/${metadata.name}")
                }
                capture("menu-ready")
                ui.onNodeWithText("Достижения").performClick()
                ui.onNodeWithTag("scores-page-2").performClick()
                ui.onNodeWithTag("scores-list").assertExists()
                capture("scores-ready")
                ui.onNodeWithContentDescription("В главное меню").performClick()
                ui.onNodeWithText("Новая игра").performClick()
                ui.waitUntil(20000) { model.state.value.canSubmit }
                ui.onNodeWithTag("move-name-2", useUnmergedTree = true).assertTextEquals("Днепр")
                ui.onNodeWithTag("game-score").assertContentDescriptionContains(com.cosmicpickle.citychain.ui.game.groupedScore(1000), substring = true)
                ui.onNodeWithTag("move-caption-2", useUnmergedTree = true).assertTextEquals("Украина")
                capture("game-ime-closed")
                val closedViewportHeight = ui.onNodeWithTag("game-viewport").fetchSemanticsNode().boundsInWindow.height
                ui.onNodeWithTag("city-input").performClick()
                // A retained fitting base may now stay in A; require real IME resize, not a historic fixture mode.
                ui.waitUntil(10000) { ui.onNodeWithTag("game-viewport").fetchSemanticsNode().boundsInWindow.height < closedViewportHeight }
                ui.onNodeWithTag("city-input").assertIsFocused()
                capture("game-ime-open")
                val openViewport = ui.onNodeWithTag("game-viewport").fetchSemanticsNode().boundsInWindow
                val openInput = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInWindow
                assertTrue(openInput.top >= openViewport.top && openInput.bottom <= openViewport.bottom)
                assertEquals(1, starts)
                assertEquals(3, model.state.value.session!!.history.moves.size)
                assertEquals(1000L, model.state.value.session!!.humanScore)
            }
        } finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
            MenuTestHost.factory = null
            workers.forEach { it.awaitClosed() }
        }
    }
}
