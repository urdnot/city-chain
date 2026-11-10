package com.example.citygame.domain.search

import com.example.citygame.domain.language.CitySymbolResult
import com.example.citygame.domain.model.City
import com.example.citygame.domain.model.GameLanguage
import java.util.Collections

internal fun <T> immutableList(items: Collection<T>): List<T> = Collections.unmodifiableList(ArrayList(items))

enum class CityNameKind { Canonical, Alias }
enum class MatchKind { Exact, Fuzzy }

/** A prepared catalog name; its ranges refer to playedName, not canonicalName. */
class CatalogName internal constructor(
    val city: City,
    val language: GameLanguage,
    val playedName: String,
    val normalizedKey: String,
    val canonicalKey: String,
    val nameKind: CityNameKind,
    val firstSymbol: CitySymbolResult.Found,
    val lastSymbol: CitySymbolResult.Found,
) {
    val cityId: String get() = city.id
    val canonicalName: String get() = city.names.getValue(language).canonicalName
}

data class CityNameMatch(val name: CatalogName, val distance: Int) {
    init { require(distance >= 0) }
}

/** All matching names including aliases. Fuzzy may scope by first game letter, but never truncates results. */
interface PlayerCitiesLookup {
    val language: GameLanguage
    val catalogVersion: String
    fun findExact(normalizedKey: String): List<CityNameMatch>
    fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char? = null): List<CityNameMatch>
    fun findName(cityId: String, playedName: String): CatalogName?
}
