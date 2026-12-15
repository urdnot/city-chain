package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.language.*

sealed interface InputIssue {
    data class TooLong(val maximum: Int) : InputIssue
    data class InvalidName(val issue: NameIssue) : InputIssue
}

sealed interface NameResolution {
    data class Invalid(val reason: InputIssue) : NameResolution
    data object NoMatch : NameResolution
    class Exact internal constructor(candidates: List<CityNameMatch>) : NameResolution {
        val matchKind = MatchKind.Exact
        val candidates = immutableList(candidates)
    }
    class Fuzzy internal constructor(candidates: List<CityNameMatch>) : NameResolution {
        val matchKind = MatchKind.Fuzzy
        val candidates = immutableList(candidates)
    }
}

class CityNameResolver(
    val lookup: PlayerCitiesLookup,
    val profile: GameLanguageProfile = GameLanguageProfiles.production.require(lookup.language),
) {
    init { require(profile.language == lookup.language) { "Resolver profile language mismatch" } }
    private val normalizer = profile.normalizer

    fun resolve(input: String, requiredFirstLetter: Char? = null, exactOnly: Boolean = false): NameResolution =
        resolve(input, requiredFirstLetter, exact = true, similar = !exactOnly)

    internal fun suggest(input: String, requiredFirstLetter: Char?): NameResolution =
        resolve(input, requiredFirstLetter, exact = false, similar = true)

    private fun resolve(input: String, requiredFirstLetter: Char?, exact: Boolean, similar: Boolean): NameResolution {
        if (input.length > MAX_INPUT_LENGTH) return NameResolution.Invalid(InputIssue.TooLong(MAX_INPUT_LENGTH))
        val normalized = normalizer.normalize(input)
        if (normalized is NameNormalizationResult.InvalidName) return NameResolution.Invalid(InputIssue.InvalidName(normalized.issue))
        val key = (normalized as NameNormalizationResult.Success).key
        if (exact) {
            val matches = lookup.findExact(key)
            if (matches.isNotEmpty()) return NameResolution.Exact(collapse(matches, input, MatchKind.Exact))
        }
        if (!similar) return NameResolution.NoMatch
        val limit = when (key.length) { in 0..3 -> return NameResolution.NoMatch; in 4..7 -> 1; else -> 2 }
        val matches = collapse(lookup.findSimilar(key, limit, requiredFirstLetter), input, MatchKind.Fuzzy).take(MAX_SUGGESTIONS)
        return if (matches.isEmpty()) NameResolution.NoMatch else NameResolution.Fuzzy(matches)
    }

    private fun collapse(matches: List<CityNameMatch>, input: String, kind: MatchKind): List<CityNameMatch> {
        val representative = compareBy<CityNameMatch> { it.distance }
            .thenBy { if (kind == MatchKind.Exact && it.name.playedName == input) 0 else 1 }
            .thenBy { if (it.name.nameKind == CityNameKind.Canonical) 0 else 1 }
            .thenBy { it.name.normalizedKey }.thenBy { it.name.playedName }
        return matches.groupBy { it.name.cityId }.values.map { it.minWith(representative) }
            .sortedWith(compareBy<CityNameMatch> { it.distance }.thenBy { it.name.canonicalKey }.thenBy { it.name.cityId })
    }

    companion object {
        const val MAX_INPUT_LENGTH = 100
        const val MAX_SUGGESTIONS = 5
    }
}
