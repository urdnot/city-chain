package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class CityNameResolverTest {
    private val ru = GameLanguage.Russian
    private fun city(id: String, name: String, vararg aliases: String) = City(id, mapOf(ru to CityNames(name, aliases.toList())))
    private fun lookup(vararg cities: City) = InMemoryPlayerCitiesLookup(cities.toList(), "catalog-4")

    @Test fun preparesImmutableSnapshotAndRejectsBadCatalogs() {
        val aliases = mutableListOf("Питер")
        val source = mutableListOf(City("1", mapOf(ru to CityNames("Санкт-Петербург", aliases))))
        val prepared = InMemoryPlayerCitiesLookup(source, "v1")
        source.clear(); aliases.clear()
        assertEquals("Питер", prepared.findExact("питер").single().name.playedName)
        assertEquals("Санкт-Петербург", prepared.findName("1", "Питер")!!.canonicalName)
        assertThrows(UnsupportedOperationException::class.java) { (prepared.findExact("питер") as MutableList).clear() }
        assertThrows(IllegalArgumentException::class.java) { lookup(city("1", "Москва"), city("1", "Тула")) }
        assertThrows(IllegalArgumentException::class.java) { lookup(city("1", "Moscow")) }
        assertThrows(IllegalArgumentException::class.java) { lookup(city("1", "Москва", "ьъый")) }
        assertThrows(IllegalArgumentException::class.java) { InMemoryPlayerCitiesLookup(emptyList(), " ") }
        assertNull(prepared.findName("1", "Несуществующее"))
    }

    @Test fun exactFirstAndInputRejectionsDoNotInvokeFuzzy() {
        val original = lookup(city("1", "Москва", "Алиас"))
        var exactCalls = 0
        val spy = object : PlayerCitiesLookup by original {
            override fun findExact(normalizedKey: String): List<CityNameMatch> { exactCalls++; return original.findExact(normalizedKey) }
            override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> = error("Fuzzy must not run")
        }
        val resolver = CityNameResolver(spy)
        assertTrue(resolver.resolve("МОСКВА") is NameResolution.Exact)
        assertTrue(resolver.resolve("Алиас") is NameResolution.Exact)
        listOf("", "  ", "Moscow", "а!", "а".repeat(101)).forEach { assertTrue(resolver.resolve(it) is NameResolution.Invalid) }
        assertEquals(2, exactCalls)
        assertEquals(NameIssue.EmptyInput, ((resolver.resolve("") as NameResolution.Invalid).reason as InputIssue.InvalidName).issue)
    }

    @Test fun normalizationKeepsSeparatorsAndRawAliasWhenEqualKeys() {
        val resolver = CityNameResolver(lookup(city("1", "Орёл", "Орел"), city("2", "Ростов-на-Дону")))
        val found = (resolver.resolve("Орел") as NameResolution.Exact).candidates.single().name
        assertEquals("Орел", found.playedName); assertEquals(CityNameKind.Alias, found.nameKind)
        listOf("ОРЁЛ", "Оре\u0308л").forEach { assertTrue(resolver.resolve(it) is NameResolution.Exact) }
        assertTrue(resolver.resolve(" Ростов ‑ на ‐ Дону ") is NameResolution.Exact)
        assertTrue(resolver.resolve("РостовнаДону") is NameResolution.Fuzzy)
        assertTrue(CityNameResolver(lookup(city("3", "А".repeat(100)))).resolve("а".repeat(100)) is NameResolution.Exact)
    }

    @Test fun allExactHomonymsAreReturnedOnceAndOrderIsStable() {
        val cities = (1..8).map { city("$it", "Москва", "МОСКВА", "Москва") }
        fun result(values: List<City>) = (CityNameResolver(InMemoryPlayerCitiesLookup(values, "v1")).resolve("москва") as NameResolution.Exact).candidates
        val matches = result(cities)
        assertEquals((1..8).map { "$it" }, matches.map { it.name.cityId })
        assertEquals(matches.map { it.name.cityId }, result(cities.reversed()).map { it.name.cityId })
        assertNull(matches.first().name.city.countryCode); assertNull(matches.first().name.city.location)
        assertThrows(UnsupportedOperationException::class.java) { (matches as MutableList).clear() }
    }

    @Test fun lengthThresholdsAndFirstLetterTypo() {
        val base = lookup(city("1", "Москва"), city("2", "Томск"), city("3", "Абвгдежа"), city("4", "Абвгдеж"), city("5", "Абвг"))
        val resolver = CityNameResolver(base)
        assertTrue(resolver.resolve("Том") is NameResolution.NoMatch)
        assertEquals(1, (resolver.resolve("Носква") as NameResolution.Fuzzy).candidates.single().distance)
        assertTrue(resolver.resolve("Мосвка") is NameResolution.NoMatch)
        assertTrue(resolver.resolve("Ябвг") is NameResolution.Fuzzy) // length 4: one replacement
        assertTrue(resolver.resolve("Ябвгдез") is NameResolution.NoMatch) // length 7: two replacements
        assertTrue(resolver.resolve("Ябвгдежз") is NameResolution.Fuzzy) // length 8: two replacements
    }

    @Test fun deduplicatesBeforeLimitAndUsesMinimumDistanceThenStableTies() {
        val cities = listOf(city("0", "Абакан", "Москра", "Москуа", "Москав", "Моская", "Москан", "Москаа")) +
            (1..6).map { city("$it", "Москва") }
        fun result(values: List<City>) = (CityNameResolver(InMemoryPlayerCitiesLookup(values, "v1")).resolve("Моска") as NameResolution.Fuzzy).candidates
        val matches = result(cities)
        assertEquals(5, matches.size)
        assertEquals(5, matches.map { it.name.cityId }.toSet().size)
        assertEquals(listOf("0", "1", "2", "3", "4"), matches.map { it.name.cityId })
        assertEquals(matches.map { it.name.cityId to it.name.playedName }, result(cities.reversed()).map { it.name.cityId to it.name.playedName })
        val tied = (CityNameResolver(lookup(city("a", "Москва", "Масква"))).resolve("Месква") as NameResolution.Fuzzy).candidates.single()
        assertEquals("Москва", tied.name.playedName)
        val nearerAlias = (CityNameResolver(lookup(city("n", "Новосибирск", "Новосиберск"))).resolve("Новосиберс") as NameResolution.Fuzzy).candidates.single()
        assertEquals("Новосиберск", nearerAlias.name.playedName)
        assertEquals(1, nearerAlias.distance)
    }

    @Test fun realNameTypoCorpus() {
        val cities = listOf(city("moscow", "Москва"), city("petersburg", "Санкт-Петербург", "Питер"),
            city("novosibirsk", "Новосибирск"), city("ekaterinburg", "Екатеринбург"), city("rostov", "Ростов-на-Дону"),
            city("orel", "Орёл"), city("tver", "Тверь"), city("tomsk", "Томск"))
        val resolver = CityNameResolver(InMemoryPlayerCitiesLookup(cities, "corpus-4"))
        val resource = requireNotNull(javaClass.getResourceAsStream("/stage4/typo-corpus.tsv"))
        resource.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.drop(1).forEach { row ->
            val (input, id, distance, kind) = row.split('\t')
            val result = resolver.resolve(input)
            when (kind) {
                "None" -> assertEquals(input, NameResolution.NoMatch, result)
                "Invalid" -> assertTrue(input, result is NameResolution.Invalid)
                else -> {
                    val matches = when (result) {
                        is NameResolution.Exact -> { assertEquals(input, "Exact", kind); result.candidates }
                        is NameResolution.Fuzzy -> { assertEquals(input, "Fuzzy", kind); result.candidates }
                        else -> error("$input unexpectedly yielded $result")
                    }
                    assertEquals(input, distance.toInt(), matches.single { it.name.cityId == id }.distance)
                }
            }
        } }
    }
}
