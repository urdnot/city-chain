package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal object TestSettings : LastGameSettingsRepository {
    override val settings = flowOf(LastGameSettings(language = GameLanguage.Russian))
    override suspend fun read() = LastGameSettings(language = GameLanguage.Russian)
    override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("No writes")
    override suspend fun setLanguage(language: GameLanguage): Unit = error("No writes")
}
internal object TestScores : HighScoresRepository {
    override val personalTopTen = flowOf(emptyList<HighScore>())
    override val topTen = flowOf(listOf(HighScore("ACE", 21000)))
    override suspend fun readTopTen() = listOf(HighScore("ACE", 21000))
    override suspend fun qualifies(score: Long): Boolean = error("No eligibility")
    override suspend fun save(playerName: String, score: Long): SaveScoreResult = error("No writes")
}
internal class TrackedWorker : GameWorker {
    private val real = SerialGameWorker()
    val closed = CountDownLatch(1)
    val closeCount = AtomicInteger()
    override fun execute(action: () -> Unit) = real.execute(action)
    override fun close() { closeCount.incrementAndGet(); real.close(); closed.countDown() }
    fun awaitClosed() { check(closed.await(20, TimeUnit.SECONDS)); check(closeCount.get() == 1) }
}
internal class TinyRuntimeFactory : GameRuntimeFactory {
    val opens = AtomicInteger()
    val closes = AtomicInteger()
    var entered: CountDownLatch? = null
    var release: CountDownLatch? = null
    override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
        opens.incrementAndGet()
        val city = City("1", mapOf(GameLanguage.Russian to CityNames("Москва")))
        val memory = InMemoryAICitiesStore(listOf(AICandidate(city, CityGameplayData("1", GameLanguage.Russian, 1, 0.8))), "v1")
        val engine = GameEngine(testScoreTargets, InMemoryPlayerCitiesLookup(listOf(city), "v1"), memory, memory, RandomSource { 0.9 }, "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"))
        return object : GameRuntime {
            override val config = SessionConfig(settings.language, settings.difficulty, "rules", "v1")
            override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation) = cityIds.map {
                cancellation.throwIfCancelled(); check(it == "1"); CityGameplayData(it, settings.language, 1, 0.8)
            }
            override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                entered?.countDown()
                release?.let { check(it.await(20, TimeUnit.SECONDS)) }
                cancellation.throwIfCancelled()
                return engine.execute(command)
            }
            override fun close() { closes.incrementAndGet() }
        }
    }
}
