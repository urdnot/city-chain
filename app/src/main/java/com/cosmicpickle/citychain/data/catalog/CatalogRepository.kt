package com.cosmicpickle.citychain.data.catalog

import android.database.Cursor
import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import com.cosmicpickle.citychain.domain.language.CitySymbolResult
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** Constant-size diagnostics, never a cache of catalog records. */
internal class CatalogReadStats {
    val nameRows = AtomicLong()
    val fuzzyRows = AtomicLong()
    val cityModels = AtomicLong()
    val aiCandidates = AtomicLong()
    fun json() = JSONObject().put("name_rows", nameRows.get()).put("fuzzy_rows", fuzzyRows.get())
        .put("city_models", cityModels.get()).put("ai_candidates", aiCandidates.get()).toString()
}

/** All row collections belong to one call. Only the owner shell and scalar counters are retained. */
internal class CatalogRepository(private val owner: AndroidCatalogBundle) {
    val stats = CatalogReadStats()
    private val language get() = owner.language
    internal data class StoredName(val cityId: String, val display: String, val key: String,
        val first: Char, val last: Char, val start: Int, val end: Int, val canonical: Boolean,
        val data: CityGameplayData)
    internal data class LoadedCity(val city: City, val canonicalKey: String, val data: CityGameplayData)

    private fun readName(row: Cursor): StoredName {
        owner.poll()
        stats.nameRows.incrementAndGet()
        require(row.getLong(0) > 0 && row.getLong(1) > 0 && row.getString(2) == language.code)
        val id = row.getLong(1).toString()
        val canonical = row.getInt(9)
        require(canonical in 0..1 && !row.isNull(11))
        val display = row.getString(3)
        val key = row.getString(4)
        require(display.isNotBlank() && key.isNotBlank())
        val start = row.getInt(7); val end = row.getInt(8)
        require(start >= 0 && end > start && end <= display.length)
        return StoredName(id, display, key, row.getString(5).single(), row.getString(6).single(), start, end,
            canonical == 1, CityGameplayData(id, language, row.getInt(10), row.getDouble(11)))
    }

    /** Complete models for this operation only; chunks stay below API24's bind-parameter limit. */
    fun loadCities(ids: Collection<String>): Map<String, LoadedCity> {
        val result = LinkedHashMap<String, LoadedCity>()
        for (chunk in ids.distinct().filter { numericId(it) != null }.chunked(400)) {
            owner.poll()
            val placeholders = chunk.joinToString(",") { "?" }
            val names = LinkedHashMap<String, MutableList<StoredName>>()
            owner.query("SELECT $NAME_COLUMNS FROM city_names WHERE language=? AND cityId IN ($placeholders) ORDER BY cityId,normalizedKey",
                (listOf(language.code) + chunk).toTypedArray()).use { rows ->
                while (rows.moveToNext()) {
                    val name = readName(rows)
                    names.getOrPut(name.cityId) { ArrayList() }.add(name)
                }
            }
            owner.query("""SELECT c.id,c.countryCode,c.featureCode,c.latitude,c.longitude,c.population,
                local.name,english.name FROM cities c
                LEFT JOIN country_names local ON local.countryCode=c.countryCode AND local.languageCode=?
                LEFT JOIN country_names english ON english.countryCode=c.countryCode AND english.languageCode='en'
                WHERE c.id IN ($placeholders)""", (listOf(language.code) + chunk).toTypedArray()).use { rows ->
                while (rows.moveToNext()) {
                    owner.poll()
                    val id = rows.getLong(0).toString()
                    val all = names[id] ?: continue // City exists, but not in this language's catalog.
                    val canonical = all.single { it.canonical }
                    require(all.all { it.data == canonical.data } && all.map { it.key }.toSet().size == all.size)
                    val country = rows.getString(1); val population = rows.getLong(5)
                    val featureCode = rows.getString(2)
                    require(rows.getLong(0) > 0 && country.matches(COUNTRY_CODE) && featureCode.isNotBlank() && population > 0)
                    val translations = linkedMapOf<String, String>()
                    if (!rows.isNull(6)) translations[language.code] = rows.getString(6)
                    if (!rows.isNull(7)) translations["en"] = rows.getString(7)
                    val city = City(id, mapOf(language to CityNames(canonical.display, all.filterNot { it.canonical }.map { it.display })),
                        countryCode = country, population = population, location = GeoPoint(rows.getDouble(3), rows.getDouble(4)),
                        countryNames = translations, featureCode = featureCode)
                    stats.cityModels.incrementAndGet()
                    check(result.put(id, LoadedCity(city, canonical.key, canonical.data)) == null)
                }
            }
        }
        return result
    }

    private fun matches(found: List<Pair<StoredName, Int>>): List<CityNameMatch> {
        if (found.isEmpty()) return emptyList()
        val cities = loadCities(found.map { it.first.cityId })
        return java.util.Collections.unmodifiableList(found.map { (row, distance) ->
            owner.poll()
            val loaded = requireNotNull(cities[row.cityId]) { "Missing city ${row.cityId}" }
            require(row.data == loaded.data)
            val first = owner.profile.letterRules.firstSymbol(row.display) as? CitySymbolResult.Found
            require(first != null && first.letter == row.first) { "Invalid first letter for ${row.cityId}" }
            val name = CatalogName.fromStored(loaded.city, language, row.display, row.key, loaded.canonicalKey,
                if (row.canonical) CityNameKind.Canonical else CityNameKind.Alias, first,
                CitySymbolResult.Found(row.last, LetterRange(row.start, row.end)))
            CityNameMatch(name, distance)
        })
    }

    fun findExact(key: String): List<CityNameMatch> {
        val found = ArrayList<Pair<StoredName, Int>>()
        owner.query("SELECT $NAME_COLUMNS FROM city_names WHERE language=? AND normalizedKey=?", arrayOf(language.code, key)).use { rows ->
            while (rows.moveToNext()) found.add(readName(rows) to 0)
        }
        return matches(found)
    }

    fun findName(id: String, display: String): CatalogName? {
        if (numericId(id) == null) return null
        val found = ArrayList<Pair<StoredName, Int>>()
        owner.query("SELECT $NAME_COLUMNS FROM city_names WHERE cityId=? AND language=? AND displayName=? COLLATE BINARY",
            arrayOf(id, language.code, display)).use { rows ->
            while (rows.moveToNext()) found.add(readName(rows) to 0)
        }
        return if (found.isEmpty()) null else matches(found).single().name
    }

    fun findSimilar(key: String, maxDistance: Int, letter: Char?): List<CityNameMatch> {
        require(maxDistance >= 0)
        val (sql, args) = fuzzyStatement(language, key.length, maxDistance, letter)
        val found = ArrayList<Pair<StoredName, Int>>()
        owner.query(sql, args).use { rows ->
            while (rows.moveToNext()) {
                owner.poll()
                stats.fuzzyRows.incrementAndGet()
                when (val distance = BoundedLevenshtein.distance(key, rows.getString(4), maxDistance)) {
                    is EditDistance.WithinLimit -> found.add(readName(rows) to distance.value)
                    EditDistance.ExceedsLimit -> Unit
                }
            }
        }
        return matches(found)
    }

    fun gameplay(id: String): CityGameplayData? {
        if (numericId(id) == null) return null
        return owner.query("SELECT difficulty,familiarityRank FROM city_names WHERE cityId=? AND language=? AND isCanonical=1",
            arrayOf(id, language.code)).use { rows ->
            owner.poll()
            if (!rows.moveToFirst()) null else {
                require(!rows.isNull(1))
                CityGameplayData(id, language, rows.getInt(0), rows.getDouble(1)).also { check(!rows.moveToNext()) }
            }
        }
    }

    companion object {
        private val COUNTRY_CODE = Regex("[A-Z]{2}")
        private const val NAME_COLUMNS = "nameId,cityId,language,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd,isCanonical,difficulty,familiarityRank"
        private fun numericId(id: String): Long? = id.toLongOrNull()?.takeIf { it > 0 && it.toString() == id }
        fun fuzzyStatement(language: GameLanguage, length: Int, distance: Int, letter: Char?): Pair<String, Array<String>> {
            require(distance >= 0)
            val args = arrayListOf(language.code)
            val prefix = if (letter == null) "" else {
                args.add(letter.toString()); args.add(String(Character.toChars(letter.code + 1))); args.add(letter.toString())
                " AND normalizedKey>=? AND normalizedKey<? AND firstLetter=?"
            }
            args.add(maxOf(0L, length.toLong() - distance).toString())
            args.add((length.toLong() + distance).toString())
            // rawQuery binds strings; length() has no column affinity, so numeric bounds need explicit casts.
            return "SELECT $NAME_COLUMNS FROM city_names WHERE language=?$prefix AND length(normalizedKey) BETWEEN CAST(? AS INTEGER) AND CAST(? AS INTEGER)" to args.toTypedArray()
        }
    }
}
