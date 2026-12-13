package com.cosmicpickle.citychain.session

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.data.catalog.AndroidCatalogProvider
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.PlayerScoreCalculator
import com.cosmicpickle.citychain.domain.search.CityNameResolver
import com.cosmicpickle.citychain.domain.validation.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GameRealCatalogTest {
    @get:Rule val ui = createEmptyComposeRule()
    private fun waitState(model: GameViewModel, predicate: (AppSessionState) -> Boolean) {
        ui.waitUntil(30000) { predicate(model.state.value) }; ui.waitForIdle()
    }

    @Test fun productionGameShowsVerifiedFuzzyThenAcceptsHumanAndAiFromCurrentAsset() {
        val settings = com.cosmicpickle.citychain.data.settings.SettingsStorage.get(
            InstrumentationRegistry.getInstrumentation().targetContext)
        val previousLanguage = kotlinx.coroutines.runBlocking { settings.read().language }
        kotlinx.coroutines.runBlocking { settings.setLanguage(GameLanguage.Russian) }
        try {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: GameViewModel
            scenario.onActivity { model = it.model }
            waitState(model) { it.canStart }
            val hasSavedParty = model.state.value.savedGameSummary != null
            ui.onNodeWithText("Новая игра").performClick()
            if (hasSavedParty) {
                ui.waitUntil(10_000) { ui.onAllNodesWithTag("replace-yes").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithTag("replace-yes").performClick()
            }
            waitState(model) { it.canSubmit }
            val initial = model.state.value.session!!
            fun country(index: Int) = initial.history.moves.getOrNull(index)?.city?.countryNames?.get("ru")
            assertFalse(country(0).isNullOrBlank())
            ui.onNodeWithTag("move-caption-0", useUnmergedTree = true).assertTextEquals(country(0)!!)
            // A separate read-only test owner; production engine/random/settings remain untouched.
            val bundle = AndroidCatalogProvider(InstrumentationRegistry.getInstrumentation().targetContext).getOrOpen()
            data class Input(val candidate: ValidatedCandidate, val typo: String, val hint: String, val rank: Double)
            val input = try {
                val resolver = CityNameResolver(bundle.playerLookup)
                val validator = PlayerMoveValidator(resolver, bundle.rulesVersion)
                val rules = RussianCityLetterRules()
                val context = ValidationContext(initial, initial.revision)
                buildList<String> {
                    bundle.aiStore.visitCandidates(AICandidateQuery(initial.requiredFirstLetter, 3)) { add(it.canonicalName) }
                }.asSequence()
                    .filter { it.length >= 5 && (rules.firstSymbol(it) as? CitySymbolResult.Found)?.letter == initial.requiredFirstLetter }
                    .mapNotNull { name ->
                        val exact = validator.validate(name, context) as? ValidationResult.AcceptedCandidate ?: return@mapNotNull null
                        var replyAvailable = false
                        bundle.aiStore.visitCandidates(AICandidateQuery(exact.candidate.nextLetter, 1)) {
                            if (it.cityId !in initial.usedCityIds && it.cityId != exact.candidate.cityId) replyAvailable = true
                        }
                        if (!replyAvailable) return@mapNotNull null
                        val typo = name.removeRange(2, 3)
                        val fuzzy = validator.validate(typo, context) as? ValidationResult.Suggestions ?: return@mapNotNull null
                        var leader = fuzzy.candidates.first()
                        var maximum = Double.NEGATIVE_INFINITY
                        for (candidate in fuzzy.candidates) {
                            val rank = bundle.gameplayLookup.find(candidate.cityId)!!.familiarityRank
                            if (rank > maximum) { maximum = rank; leader = candidate }
                        }
                        Input(exact.candidate, typo, leader.playedName, bundle.gameplayLookup.find(exact.candidate.cityId)!!.familiarityRank)
                    }.first()
            } finally { bundle.close() }
            ui.onNodeWithTag("city-input").performTextReplacement(input.typo)
            waitState(model) { it.draft == input.typo && it.canSubmit }
            ui.onNodeWithContentDescription("Подтвердить город").performClick()
            waitState(model) { it.game.hint != null }
            assertEquals(input.hint, model.state.value.game.hint!!.playedName)
            assertEquals(initial.requiredFirstLetter,
                (RussianCityLetterRules().firstSymbol(input.hint) as CitySymbolResult.Found).letter)
            assertEquals(initial.history.moves, model.state.value.session!!.history.moves)
            ui.onNodeWithText("Может, «${input.hint}»?").assertExists()
            ui.onNodeWithTag("city-input").performTextReplacement(input.candidate.playedName)
            waitState(model) { it.draft == input.candidate.playedName && it.canSubmit }
            ui.onNodeWithTag("city-input").performImeAction()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            val snapshot = model.state.value.session!!
            assertEquals(input.candidate.cityId, snapshot.history.moves[1].cityId)
            assertEquals(Player.Human, snapshot.history.moves[1].player); assertEquals(Player.App, snapshot.history.moves[2].player)
            assertEquals(PlayerScoreCalculator.calculatePoints(input.rank), snapshot.humanScore)
            ui.onNodeWithTag("city-input").assertIsFocused()
            ui.onNodeWithTag("game-score").assertContentDescriptionContains(com.cosmicpickle.citychain.ui.game.groupedScore(snapshot.humanScore), substring = true)
            ui.onNodeWithTag("game-message").assertTextEquals(
                com.cosmicpickle.citychain.ui.localization.GameStrings(
                    InstrumentationRegistry.getInstrumentation().targetContext, GameLanguage.Russian
                ).text((model.state.value.game.message as GameMessage.Praise).text))
            val ime = WindowInsetsCompat.Type.ime()
            scenario.onActivity { WindowCompat.getInsetsController(it.window, it.window.decorView).hide(ime) }
            ui.waitUntil(10_000) {
                var hidden = false
                scenario.onActivity {
                    hidden = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(ime) == false
                }
                hidden
            }
            val history = ui.onNodeWithTag("game-history")
            val lastInList = hasTestTag("move-2") and hasAnyAncestor(hasTestTag("game-history") and hasScrollToIndexAction())
            ui.waitUntil(10_000) { ui.onAllNodes(lastInList).fetchSemanticsNodes().size == 1 }
            history.performScrollTo().performScrollToIndex(2)
            ui.onNodeWithTag("move-caption-2", useUnmergedTree = true)
                .assertTextEquals(snapshot.history.moves[2].city.countryNames.getValue("ru")).assertIsDisplayed()
            history.performScrollToIndex(0)
            try {
                ui.onNodeWithTag("move-0").assertIsDisplayed()
                ui.onNodeWithTag("move-caption-0", useUnmergedTree = true).assertTextEquals(country(0)!!).assertIsDisplayed()
            } catch (failure: AssertionError) {
                val scroll = ui.onNodeWithTag("game-body").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                val bounds = listOf("game-viewport", "game-history", "move-0", "move-1", "move-2").associateWith { tag ->
                    ui.onAllNodesWithTag(tag).fetchSemanticsNodes().map { it.boundsInRoot }
                }
                throw AssertionError("History after scrolling to 0: outer=${scroll.value()}/${scroll.maxValue()} bounds=$bounds", failure)
            }
            ui.onNodeWithTag("game-history").performScrollToIndex(1)
            ui.onNodeWithTag("move-caption-1", useUnmergedTree = true)
                .assertTextEquals(snapshot.history.moves[1].city.countryNames.getValue("ru")).assertIsDisplayed()
            ui.onNodeWithTag("game-history").performScrollToIndex(2)
            ui.onNodeWithTag("move-1").assertExists(); ui.onNodeWithTag("move-2").assertExists()
            ui.onNodeWithText("Компьютер:").assertDoesNotExist(); ui.onNodeWithText("Вы:").assertDoesNotExist()
            val scoresBeforeExit = model.state.value.highScores
            val settingsBeforeExit = model.state.value.selectedSettings
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.completion?.kind == CompletionKind.Exit }
            ui.onNodeWithTag("record-name").performTextReplacement("CANCEL")
            waitState(model) { it.completion?.name == "CANCEL" }
            ui.onNodeWithText("Отмена").performClick()
            waitState(model) { it.completion == null && it.canSubmit }
            assertSame(snapshot, model.state.value.session)
            assertEquals(scoresBeforeExit, model.state.value.highScores)
            assertEquals(settingsBeforeExit, model.state.value.selectedSettings)

            ui.onNodeWithTag("pause-toggle").performClick()
            waitState(model) { it.paused }
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.route == SessionRoute.Menu && it.canStart }
            ui.onNodeWithTag("menu-continue").performClick()
            waitState(model) { it.canEdit && it.session?.sessionId == snapshot.sessionId }
            assertEquals(snapshot.history.moves, model.state.value.session!!.history.moves)

            history.performScrollTo().performScrollToIndex(0)
            ui.onNodeWithTag("move-0").assertIsDisplayed()
            ui.onNodeWithTag("move-player-marker-0", useUnmergedTree = true).assertDoesNotExist()
            history.performScrollToIndex(1)
            val marker = ui.onNodeWithTag("move-player-marker-1", useUnmergedTree = true)
            marker.assertIsDisplayed()
            val url = "https://www.geonames.org/${input.candidate.cityId}/"
            for (target in listOf(marker, ui.onNodeWithTag("move-name-1", useUnmergedTree = true))) {
                target.performTouchInput { longClick() }
                ui.waitUntil(10_000) {
                    ui.onAllNodesWithTag("history-link-dialog").fetchSemanticsNodes().isNotEmpty()
                }
                ui.onNodeWithText(url, substring = true).assertIsDisplayed()
                ui.onNodeWithTag("history-link-cancel").performScrollTo().performClick()
                ui.waitUntil(10_000) { model.coordinator.historyLinks.request.value == null }
            }
            println("Stage12 real catalog: ${initial.history.moves.single().playedName} -> ${input.typo} -> ${input.candidate.playedName} -> ${snapshot.history.moves.last().playedName}; score=${snapshot.humanScore}")
        }
        } finally { kotlinx.coroutines.runBlocking { settings.setLanguage(previousLanguage) } }
    }
}
