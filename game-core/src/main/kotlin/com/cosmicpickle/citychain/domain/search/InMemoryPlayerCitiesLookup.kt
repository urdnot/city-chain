package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.City
import com.cosmicpickle.citychain.domain.model.GameLanguage

class InMemoryPlayerCitiesLookup @JvmOverloads constructor(
    cities: List<City>,
    override val catalogVersion: String,
    override val language: GameLanguage = GameLanguage.Russian,
    val profile: GameLanguageProfile = GameLanguageProfiles.production.require(language),
) : PlayerCitiesLookup {
    private val prepared: List<CatalogName>
    private val byFirstLetter: Map<Char, List<CatalogName>>
    private val exact: Map<String, List<CityNameMatch>>
    private val byIdentity: Map<Pair<String, String>, CatalogName>

    init {
        require(catalogVersion.isNotBlank()) { "catalogVersion must not be blank" }
        require(profile.language == language) { "Catalog profile language mismatch" }
        require(cities.map { it.id }.toSet().size == cities.size) { "Duplicate cityId" }
        val normalizer = profile.normalizer
        val rules = profile.letterRules
        fun key(name: String): String = (normalizer.normalize(name) as? NameNormalizationResult.Success)?.key
            ?: throw IllegalArgumentException("Invalid catalog name: $name")
        prepared = immutableList(cities.flatMap { city ->
            val names = city.names[language] ?: return@flatMap emptyList()
            val canonicalKey = key(names.canonicalName)
            (listOf(names.canonicalName) + names.aliases).distinct().map { display ->
                val first = rules.firstSymbol(display) as? CitySymbolResult.Found
                val last = rules.lastSymbol(display) as? CitySymbolResult.Found
                require(first != null && last != null) { "Unplayable catalog name: $display" }
                CatalogName(city, language, display, if (display == names.canonicalName) canonicalKey else key(display), canonicalKey,
                    if (display == names.canonicalName) CityNameKind.Canonical else CityNameKind.Alias, first, last)
            }
        })
        exact = prepared.groupBy { it.normalizedKey }.mapValues { (_, names) -> immutableList(names.map { CityNameMatch(it, 0) }) }
        byFirstLetter = prepared.groupBy { it.firstSymbol.letter }
        byIdentity = prepared.associateBy { it.cityId to it.playedName }
    }

    override fun findExact(normalizedKey: String): List<CityNameMatch> = exact[normalizedKey] ?: emptyList()

    override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> {
        require(maxDistance >= 0)
        val names = if (requiredFirstLetter == null) prepared else byFirstLetter[requiredFirstLetter].orEmpty()
        return immutableList(names.mapNotNull { name ->
            when (val result = BoundedLevenshtein.distance(normalizedKey, name.normalizedKey, maxDistance)) {
                is EditDistance.WithinLimit -> CityNameMatch(name, result.value)
                EditDistance.ExceedsLimit -> null
            }
        })
    }

    override fun findName(cityId: String, playedName: String): CatalogName? = byIdentity[cityId to playedName]
}
