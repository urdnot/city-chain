package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.language.CitySymbolResult
import com.cosmicpickle.citychain.domain.language.GameLanguageProfile
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.model.GameLanguage

/** Reference catalog snapshot; indicators are supplied, not derived from geographic data. */
class InMemoryAICitiesStore(
    candidates: List<AICandidate>,
    override val catalogVersion: String,
    override val language: GameLanguage = GameLanguage.Russian,
    val profile: GameLanguageProfile = GameLanguageProfiles.production.require(language),
) : AICitiesStore, CityGameplayLookup {
    private data class Prepared(val candidate: AICandidate, val firstLetter: Char)
    private val prepared: List<Prepared>
    private val byId: Map<String, CityGameplayData>

    init {
        require(catalogVersion.isNotBlank()) { "catalogVersion must not be blank" }
        require(profile.language == language) { "Catalog profile language mismatch" }
        val rules = profile.letterRules
        val ids = HashSet<String>()
        prepared = candidates.map { candidate ->
            require(candidate.data.language == language) { "Candidate language must match catalog" }
            require(ids.add(candidate.cityId)) { "Duplicate cityId: ${candidate.cityId}" }
            val first = rules.firstSymbol(candidate.canonicalName) as? CitySymbolResult.Found
            val last = rules.lastSymbol(candidate.canonicalName) as? CitySymbolResult.Found
            require(first != null && last != null) { "Unplayable canonical name: ${candidate.canonicalName}" }
            val indexed = if (candidate.lastLetter == last.letter) candidate else candidate.copy(lastLetter = last.letter)
            Prepared(indexed, first.letter)
        }
        byId = prepared.associate { it.candidate.cityId to it.candidate.data }
    }

    override fun find(cityId: String): CityGameplayData? = byId[cityId]

    override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
        for (entry in prepared) {
            if (entry.candidate.data.difficulty <= query.maxCityDifficulty &&
                (query.requiredFirstLetter == null || entry.firstLetter == query.requiredFirstLetter)) {
                consume(entry.candidate)
            }
        }
    }
}
