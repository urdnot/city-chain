package com.example.citygame.data.catalog

import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import com.example.citygame.domain.catalog.CityGameplayData
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.InMemoryPlayerCitiesLookup
import java.util.Collections
import com.example.citygame.domain.language.*
import com.example.citygame.domain.catalog.CatalogLanguages

internal class CatalogSnapshot private constructor(
    val cities: Map<String, City>,
    val gameplay: Map<String, CityGameplayData>,
    val lookup: InMemoryPlayerCitiesLookup,
    val metadata: Map<String, String>,
) {
    companion object {
        fun prepare(db: SQLiteDatabase, manifest: CatalogManifest, signal: CancellationSignal?,
            profile: GameLanguageProfile = GameLanguageProfiles.russian): CatalogSnapshot {
            checkWorker()
            val language = profile.language
            val descriptor = requireNotNull(manifest.descriptors.find { it.language == language }) { "Language not in catalog" }
            require(profile.rulesVersion == descriptor.rulesVersion && profile.normalizationVersion == descriptor.normalizationVersion)
            return cancelling(signal) {
                // Prepare once, not once per city/name or during history rendering.
                val countries = LinkedHashMap<String, MutableMap<String, String>>()
                CatalogCompatibility.query(db, "SELECT countryCode,languageCode,name FROM country_names WHERE languageCode IN (?, 'en') ORDER BY countryCode,languageCode", signal, arrayOf(language.code)).use { rows ->
                    while (rows.moveToNext()) {
                        checkCancellation(signal)
                        countries.getOrPut(rows.getString(0)) { LinkedHashMap() }[rows.getString(1)] = rows.getString(2)
                    }
                }
                data class Name(val display: String, val key: String, val first: String, val last: String,
                    val start: Int, val end: Int, val canonical: Boolean, val difficulty: Int, val rank: Double)
                val names = LinkedHashMap<String, MutableList<Name>>()
                CatalogCompatibility.query(db, "SELECT * FROM city_names WHERE language=? ORDER BY nameId", signal, arrayOf(language.code)).use { rows ->
                    fun text(name: String) = rows.getString(rows.getColumnIndexOrThrow(name))
                    fun int(name: String) = rows.getInt(rows.getColumnIndexOrThrow(name))
                    while (rows.moveToNext()) {
                        checkCancellation(signal)
                        require(rows.getLong(rows.getColumnIndexOrThrow("nameId")) > 0 && text("language") == language.code)
                        val cityId = rows.getLong(rows.getColumnIndexOrThrow("cityId"))
                        require(cityId > 0 && int("isCanonical") in 0..1)
                        val rankIndex = rows.getColumnIndexOrThrow("familiarityRank")
                        require(!rows.isNull(rankIndex))
                        val rank = rows.getDouble(rankIndex)
                        require(rank.isFinite() && rank in 0.0..1.0 && int("difficulty") in 1..4)
                        names.getOrPut(cityId.toString()) { ArrayList() }.add(Name(text("displayName"), text("normalizedKey"),
                            text("firstLetter"), text("lastLetter"), int("lastStart"), int("lastEnd"), int("isCanonical") == 1, int("difficulty"), rank))
                    }
                }
                val cities = LinkedHashMap<String, City>()
                val data = LinkedHashMap<String, CityGameplayData>()
                CatalogCompatibility.query(db, "SELECT * FROM cities WHERE id IN (SELECT cityId FROM city_names WHERE language=?) ORDER BY id", signal, arrayOf(language.code)).use { rows ->
                    while (rows.moveToNext()) {
                        checkCancellation(signal)
                        val numericId = rows.getLong(rows.getColumnIndexOrThrow("id"))
                        require(numericId > 0)
                        val id = numericId.toString()
                        val cityNames = requireNotNull(names[id]) { "No names for $id" }
                        val canonical = cityNames.single { it.canonical }
                        require(cityNames.all { it.rank == canonical.rank && it.difficulty == canonical.difficulty })
                        require(cityNames.map { it.key }.toSet().size == cityNames.size)
                        val country = rows.getString(rows.getColumnIndexOrThrow("countryCode"))
                        val population = rows.getLong(rows.getColumnIndexOrThrow("population"))
                        require(country.matches(Regex("[A-Z]{2}")) && population > 0)
                        require(rows.getString(rows.getColumnIndexOrThrow("featureCode")).isNotBlank())
                        cities[id] = City(id, mapOf(language to CityNames(canonical.display, cityNames.filterNot { it.canonical }.map { it.display })),
                            countryCode = country, population = population, location = GeoPoint(rows.getDouble(rows.getColumnIndexOrThrow("latitude")),
                                rows.getDouble(rows.getColumnIndexOrThrow("longitude"))), countryNames = countries[country].orEmpty())
                        data[id] = CityGameplayData(id, language, canonical.difficulty, canonical.rank)
                    }
                }
                val expectedCities = if (manifest.format2) CatalogLanguages.counts(manifest.metadata,language).cities else manifest.cities.toLong()
                require(cities.size.toLong() == expectedCities && names.keys == cities.keys)
                checkCancellation(signal)
                val lookup = InMemoryPlayerCitiesLookup(cities.values.toList(), manifest.metadata.getValue("catalog_version"), language, profile)
                checkCancellation(signal)
                names.forEach { (id, entries) -> entries.forEach { stored ->
                    checkCancellation(signal)
                    val name = requireNotNull(lookup.findName(id, stored.display))
                    require(name.normalizedKey == stored.key && name.firstSymbol.letter.toString() == stored.first &&
                        name.lastSymbol.letter.toString() == stored.last && name.lastSymbol.range.startInclusive == stored.start &&
                        name.lastSymbol.range.endExclusive == stored.end) { "Invalid stored name/letters/range for $id" }
                } }
                CatalogSnapshot(Collections.unmodifiableMap(cities), Collections.unmodifiableMap(data), lookup,
                    Collections.unmodifiableMap(LinkedHashMap(manifest.metadata)))
            }
        }
    }
}
