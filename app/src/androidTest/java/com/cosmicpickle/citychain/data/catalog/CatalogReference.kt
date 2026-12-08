package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import com.cosmicpickle.citychain.domain.language.GameLanguageProfile
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup

/** Independent eager reference for parity tests ONLY. Never used by startup/latency/memory measurements. */
internal class CatalogReference(val cities: Map<String, City>, val gameplay: Map<String, CityGameplayData>,
    val lookup: InMemoryPlayerCitiesLookup) {
    companion object {
        fun read(db: SQLiteDatabase, metadata: Map<String, String>, profile: GameLanguageProfile): CatalogReference {
            data class Name(val cityId: String, val display: String, val canonical: Boolean, val data: CityGameplayData)
            val language = profile.language
            val names = db.rawQuery("SELECT cityId,displayName,isCanonical,difficulty,familiarityRank FROM city_names WHERE language=? ORDER BY normalizedKey",
                arrayOf(language.code)).use { rows -> buildList {
                while (rows.moveToNext()) {
                    val id = rows.getLong(0).toString()
                    add(Name(id, rows.getString(1), rows.getInt(2) == 1, CityGameplayData(id, language, rows.getInt(3), rows.getDouble(4))))
                }
            } }.groupBy { it.cityId }
            val countries = db.rawQuery("SELECT countryCode,languageCode,name FROM country_names WHERE languageCode IN (?, 'en')",
                arrayOf(language.code)).use { rows -> buildList { while (rows.moveToNext()) add(Triple(rows.getString(0), rows.getString(1), rows.getString(2))) } }
                .groupBy { it.first }.mapValues { (_, values) -> values.associate { it.second to it.third } }
            val cities = LinkedHashMap<String, City>()
            val gameplay = LinkedHashMap<String, CityGameplayData>()
            db.rawQuery("SELECT id,countryCode,latitude,longitude,population,featureCode FROM cities ORDER BY id", null).use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getLong(0).toString(); val all = names[id] ?: continue
                    val canonical = all.single { it.canonical }
                    cities[id] = City(id, mapOf(language to CityNames(canonical.display, all.filterNot { it.canonical }.map { it.display })),
                        countryCode = rows.getString(1), population = rows.getLong(4), location = GeoPoint(rows.getDouble(2), rows.getDouble(3)),
                        countryNames = countries[rows.getString(1)].orEmpty(), featureCode = rows.getString(5))
                    gameplay[id] = canonical.data
                }
            }
            return CatalogReference(cities, gameplay, InMemoryPlayerCitiesLookup(cities.values.toList(), metadata.getValue("catalog_version"), language, profile))
        }
    }
}

internal fun AndroidCatalogBundle.reference(): CatalogReference = read {
    CatalogCompatibility.open(databaseFile).use { CatalogReference.read(it, metadata, profile) }
}
