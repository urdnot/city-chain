package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*

internal class EngineFixture(val entries: List<AICandidate> = listOf(
    rankedCity("moscow", "Москва", 1, 0.9), rankedCity("athens", "Афины", 2, 0.5), rankedCity("ny", "Нью-Йорк", 1, 0.7),
), cities: List<City> = entries.map { it.testCity() }, targets: com.cosmicpickle.citychain.domain.scoring.ScoreTargets = testScoreTargets,
   actionRewards: ActionRewards? = null) {
    val config = SessionConfig(GameLanguage.Russian, Difficulty.Easy, "engine-rules", "engine-catalog")
    private val originalNames = InMemoryPlayerCitiesLookup(cities, config.catalogVersion)
    val originalData = InMemoryAICitiesStore(entries, config.catalogVersion)
    var namesVersion = config.catalogVersion
    var dataVersion = config.catalogVersion
    var aiVersion = config.catalogVersion
    var exactCalls = 0
    var fuzzyCalls = 0
    var nameReads = 0
    var dataReads = 0
    val levels = mutableListOf<Int>()
    var visits = 0
    var draws = 0
    var sourceFailure: Exception? = null
    var failAfterEmission = false
    var metadataFailure: Exception? = null
    var lookupFailure: Exception? = null
    var randomFailure: Exception? = null
    var randomValue = Math.nextDown(1.0)
    var missingMetadata: Set<String> = emptySet()
    var missingNames: Set<String> = emptySet()
    var alternateNames: PlayerCitiesLookup? = null
    var transformData: (CityGameplayData) -> CityGameplayData = { it }
    var onVisit: (() -> Unit)? = null
    var overrideCandidates: List<AICandidate>? = null

    val names = object : PlayerCitiesLookup by originalNames {
        override val catalogVersion get() = namesVersion
        override fun findExact(normalizedKey: String): List<CityNameMatch> {
            exactCalls++
            lookupFailure?.let { throw it }
            return originalNames.findExact(normalizedKey)
        }
        override fun findName(cityId: String, playedName: String): CatalogName? {
            nameReads++
            lookupFailure?.let { throw it }
            if (cityId in missingNames) return null
            return (alternateNames ?: originalNames).findName(cityId, playedName)
        }
        override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> {
            fuzzyCalls++
            return originalNames.findSimilar(normalizedKey, maxDistance, requiredFirstLetter)
        }
    }
    val data = object : CityGameplayLookup {
        override val language = config.language
        override val catalogVersion get() = dataVersion
        override fun find(cityId: String): CityGameplayData? {
            dataReads++
            metadataFailure?.let { throw it }
            return if (cityId in missingMetadata) null else originalData.find(cityId)?.let(transformData)
        }
    }
    val ai = object : AICitiesStore {
        override val language = config.language
        override val catalogVersion get() = aiVersion
        override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
            visits++
            levels += query.maxCityDifficulty
            onVisit?.invoke()
            if (!failAfterEmission) sourceFailure?.let { throw it }
            val forced = overrideCandidates
            if (forced != null) forced.forEach(consume) else originalData.visitCandidates(query, consume)
            sourceFailure?.let { throw it }
        }
    }
    val engine = GameEngine(targets, names, data, ai, RandomSource {
        draws++
        randomFailure?.let { throw it }
        randomValue
    }, config.rulesVersion, com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = config.rulesVersion),
        actionRewards)
    private var sequence = 0
    fun header(id: String = "command-${++sequence}", revision: Long = engine.snapshot()?.revision ?: 0, sessionId: String = "s") =
        CommandHeader(id, sessionId, revision)
    fun start(settings: SessionConfig = config) = engine.execute(EngineCommand.Start(header("start", 0), settings))
    fun submit(input: String, multiplier: Int = 1) = engine.execute(EngineCommand.Submit(header(), input, multiplier))
    fun aiMove() = engine.execute(EngineCommand.MakeAiMove(header()))
}
