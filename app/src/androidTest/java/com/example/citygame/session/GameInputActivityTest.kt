package com.example.citygame.session

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.*
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger

internal class InputRuntimeFactory : GameRuntimeFactory {
    val commands = CopyOnWriteArrayList<EngineCommand>()
    val closes = AtomicInteger()
    val opens = AtomicInteger()
    val reads = AtomicInteger()
    var before: (EngineCommand) -> Unit = {}
    var beforeRank: () -> Unit = {}
    override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
        opens.incrementAndGet()
        fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases)))
        val cities = listOf(city("s", "Москва"), city("one", "Анапа"), city("two", "Анапа"), city("a", "Астрахань", listOf("Астрахан")),
            city("af", "Афины"), city("n", "Нью-Йорк"), city("k", "Казань"))
        val data = cities.map { AICandidate(it, CityGameplayData(it.id, settings.language, 1, if (it.id == "two") 0.9 else 0.7)) }
        val memory = InMemoryAICitiesStore(data, "fixture")
        val ai = object : AICitiesStore by memory {
            override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                memory.visitCandidates(query) { if (query.requiredFirstLetter != null || it.cityId == "s") consume(it) }
            }
        }
        val engine = GameEngine(InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai, RandomSource { 0.99 }, "rules")
        return object : GameRuntime {
            override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture")
            override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                commands.add(command); before(command); cancellation.throwIfCancelled(); return engine.execute(command)
            }
            override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData> {
                reads.incrementAndGet(); beforeRank(); cancellation.throwIfCancelled()
                return cityIds.map { id -> data.single { it.cityId == id }.data }
            }
            override fun close() { closes.incrementAndGet() }
        }
    }
}

class GameInputActivityTest {
    @get:Rule val ui = createEmptyComposeRule()
    private class Factory(val runtime: InputRuntimeFactory) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel { GameCoordinator(it, TestSettings, TestScores, runtime, worker) } as T
        }
    }
    private fun waitState(model: GameViewModel, predicate: (AppSessionState) -> Boolean) {
        ui.waitUntil(20000) { predicate(model.state.value) }; ui.waitForIdle()
    }
    private fun withGame(runtime: InputRuntimeFactory = InputRuntimeFactory(), action: (ActivityScenario<MenuTestHost>, GameViewModel) -> Unit) {
        val factory = Factory(runtime); MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                waitState(model) { it.canStart }; ui.onNodeWithText("Start").performClick()
                waitState(model) { it.canSubmit }
                action(scenario, model)
            }
        } finally { MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
    }
    private fun enter(model: GameViewModel, text: String) {
        ui.onNodeWithTag("city-input").performTextReplacement(text)
        waitState(model) { it.draft == text && it.canSubmit }
    }
    private fun send() = ui.onNodeWithContentDescription("Подтвердить город").performClick()

    @Test fun hintTapRecreationAndImeSubmissionRequireSeparateAcceptance() {
        val runtime = InputRuntimeFactory()
        withGame(runtime) { scenario, model ->
            enter(model, "Анапо"); send(); waitState(model) { it.game.hint != null }
            ui.onNodeWithText("Может это 'Анапа'?").assertExists()
            assertEquals(1, model.state.value.session!!.history.moves.size)
            val hint = model.state.value.game.hint
            scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
            assertEquals(hint, model.state.value.game.hint)
            ui.onNodeWithTag("game-hint").performClick()
            waitState(model) { it.draft == "Анапа" && it.canSubmit }
            assertEquals(0, runtime.commands.count { it is EngineCommand.Confirm })
            ui.onNodeWithTag("city-input").performImeAction()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            assertEquals("two", model.state.value.session!!.history.moves[1].cityId)
            ui.onNodeWithText("Молодец!").assertExists()
            ui.onNodeWithTag("city-input").assertTextContains("")
            assertEquals(1, runtime.commands.count { it is EngineCommand.MakeAiMove })
        }
    }

    @Test fun editAndClearCancelHintAndAliasHistoryKeepsOriginalName() {
        withGame { _, model ->
            enter(model, "Анапо"); send(); waitState(model) { it.game.hint != null }
            ui.onNodeWithContentDescription("Очистить город").performClick()
            waitState(model) { it.canSubmit && it.draft.isEmpty() }
            assertNull(model.state.value.game.hint); assertEquals(0L, model.state.value.session!!.humanScore)
            enter(model, "Астрахан"); send()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            ui.onNodeWithTag("game-history").performScrollToIndex(1)
            ui.onNodeWithText("Астрахан").assertExists()
            assertEquals("Астрахан", model.state.value.session!!.history.moves[1].playedName)
        }
    }

    @Test fun rankCancelAndAiWorkSurviveRecreationWithoutDuplicateSideEffects() {
        for (phase in listOf("rank", "cancel", "ai")) {
            val runtime = InputRuntimeFactory()
            val entered = CountDownLatch(1); val release = CountDownLatch(1)
            fun block() { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) }
            try {
                withGame(runtime) { scenario, model ->
                    if (phase == "rank") runtime.beforeRank = { block() }
                    if (phase == "cancel") runtime.before = { if (it is EngineCommand.CancelChoice) block() }
                    if (phase == "ai") runtime.before = { if (it is EngineCommand.MakeAiMove) block() }
                    enter(model, if (phase == "ai") "Астрахан" else "Анапо"); send()
                    if (phase == "cancel") {
                        waitState(model) { it.game.hint != null }
                        ui.onNodeWithContentDescription("Очистить город").performClick()
                    }
                    assertTrue(entered.await(10, TimeUnit.SECONDS))
                    val snapshot = model.state.value.session
                    scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
                    assertSame(snapshot, model.state.value.session)
                    ui.onNodeWithContentDescription("Подтвердить город").assertIsNotEnabled()
                    release.countDown()
                    waitState(model) { it.operation == OperationPhase.Idle }
                    assertEquals(1, runtime.commands.count { it is EngineCommand.Submit })
                    assertEquals(1, runtime.opens.get())
                }
            } finally { release.countDown() }
            assertEquals(1, runtime.closes.get())
        }
    }

    @Test fun keyboardBackKeepsInputAvailableAndDoesNotExitGame() {
        withGame { scenario, model ->
            ui.onNodeWithTag("city-input").performClick()
            ui.onNodeWithTag("city-input").performTextInput("Анапо")
            waitState(model) { it.draft == "Анапо" }
            ui.onNodeWithContentDescription("Подтвердить город").assertIsDisplayed()
            Espresso.pressBack(); ui.waitForIdle()
            assertEquals(SessionRoute.Game, model.state.value.route)
            Espresso.pressBack(); ui.waitForIdle()
            assertEquals(SessionRoute.Game, model.state.value.route)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            assertEquals(1, model.state.value.session!!.history.moves.size)
            ui.onNodeWithContentDescription("Закрыть приложение").assertDoesNotExist()
        }
    }

    @Test fun clearDuringRankIgnoresLateHintAndFreshOwnerHasNoGame() {
        val runtime = InputRuntimeFactory()
        val factory = Factory(runtime)
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var original: GameViewModel
                scenario.onActivity { original = it.model }
                waitState(original) { it.canStart }; ui.onNodeWithText("Start").performClick()
                waitState(original) { it.canSubmit }
                runtime.beforeRank = { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) }
                enter(original, "Анапо"); send(); assertTrue(entered.await(10, TimeUnit.SECONDS))
                val old = original.state.value
                scenario.close(); assertEquals(0, runtime.closes.get())
                release.countDown(); factory.workers.first().awaitClosed()
                assertSame(old, original.state.value); assertNull(original.state.value.game.hint)
                ActivityScenario.launch(MenuTestHost::class.java).use { freshScenario ->
                    lateinit var fresh: GameViewModel
                    freshScenario.onActivity { fresh = it.model }
                    waitState(fresh) { it.canStart }
                    assertNotSame(original, fresh); assertNull(fresh.state.value.session)
                    assertEquals("", fresh.state.value.draft); assertEquals(GamePresentation(), fresh.state.value.game)
                    assertEquals(1, runtime.opens.get())
                }
            }
        } finally { release.countDown(); MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
    }
}
