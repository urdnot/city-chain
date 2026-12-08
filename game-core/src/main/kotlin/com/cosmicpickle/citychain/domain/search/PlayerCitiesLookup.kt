package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.language.CitySymbolResult
import com.cosmicpickle.citychain.domain.model.City
import com.cosmicpickle.citychain.domain.model.GameLanguage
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

    companion object {
        /** Only for a qualified, immutable catalog; does not normalize or recalculate stored derivatives. */
        fun fromStored(city: City, language: GameLanguage, playedName: String, normalizedKey: String,
            canonicalKey: String, nameKind: CityNameKind, firstSymbol: CitySymbolResult.Found,
            lastSymbol: CitySymbolResult.Found): CatalogName {
            val names = requireNotNull(city.names[language]) { "City has no names in selected language" }
            require(playedName.isNotBlank() && normalizedKey.isNotBlank() && canonicalKey.isNotBlank())
            require(if (nameKind == CityNameKind.Canonical) playedName == names.canonicalName else playedName in names.aliases)
            require(firstSymbol.range.endExclusive <= playedName.length && lastSymbol.range.endExclusive <= playedName.length)
            return CatalogName(city, language, playedName, normalizedKey, canonicalKey, nameKind, firstSymbol, lastSymbol)
        }
    }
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
