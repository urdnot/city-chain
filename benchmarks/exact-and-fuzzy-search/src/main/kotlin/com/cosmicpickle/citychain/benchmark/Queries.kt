package com.cosmicpickle.citychain.benchmark

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.search.*
import kotlin.random.Random

enum class Phase { Exact, Typo }
data class Query(val target: BenchmarkCity, val phase: Phase, val input: String, val edits: Int) {
    val cityId: String get() = target.city.id
    val canonicalName: String get() = target.city.names.values.single().canonicalName
}

fun selectCities(cities: List<BenchmarkCity>,seed: Long): List<BenchmarkCity> {
    require(cities.map { it.city.id }.distinct().size == cities.size) { "Duplicate city IDs" }
    val random = Random(seed)
    return (1..3).flatMap { difficulty ->
        val group = cities.filter { it.difficulty == difficulty }.sortedBy { it.city.id.toLong() }
        require(group.size >= 20) { "Difficulty $difficulty: requires 20 cities, available ${group.size}" }
        group.shuffled(random).take(20)
    }
}

class QueryPreparer(private val lookup: PlayerCitiesLookup, private val seed: Long,
    profile: GameLanguageProfile = GameLanguageProfiles.production.require(lookup.language)) {
    private val normalizer = profile.normalizer
    private var letters = "абвгдежзийклмнопрстуфхцчшщъыьэюя"

    fun prepare(selected: List<BenchmarkCity>): List<Query> {
        if (lookup.language != GameLanguage.Russian) letters = selected.flatMap {
            (normalizer.normalize(it.city.names.getValue(lookup.language).canonicalName) as NameNormalizationResult.Success).key.toList()
        }.distinct().sorted().joinToString("").also { require(it.length >= 2) { "Insufficient synthetic mutation alphabet" } }
        val random = Random(seed xor 0x51F1L)
        val exact = selected.map { Query(it,Phase.Exact,it.city.names.getValue(lookup.language).canonicalName,0) }
        val typo = selected.chunked(20).flatMap { group ->
            val edits = (List(10) { 1 } + List(10) { 2 }).shuffled(random)
            group.mapIndexed { index, city ->
                val canonical = city.city.names.getValue(lookup.language).canonicalName
                val originalKey = (normalizer.normalize(canonical) as NameNormalizationResult.Success).key
                val changed = generate(originalKey, edits[index], random, city.city.id)
                Query(city,Phase.Typo,changed,edits[index])
            }
        }
        return exact + typo
    }

    internal fun generate(original: String, edits: Int, random: Random, cityId: String,
        mutate: (String,Int,Random) -> String = ::mutate): String {
        require(edits in 1..2)
        repeat(200) {
            val proposed = mutate(original,edits,random)
            val key = (normalizer.normalize(proposed) as? NameNormalizationResult.Success)?.key ?: return@repeat
            if (BoundedLevenshtein.distance(original,key,edits) != EditDistance.WithinLimit(edits)) return@repeat
            if (lookup.findExact(key).isNotEmpty()) return@repeat
            return proposed
        }
        error("Cannot generate $edits edits for cityId=$cityId seed=$seed after 200 attempts")
    }

    private fun mutate(original: String, edits: Int, random: Random): String {
        val result = StringBuilder(original)
        repeat(edits) {
            if (result.isNotEmpty() && random.nextBoolean()) {
                val positions = result.indices.filter { result[it] in letters }
                if (positions.isNotEmpty()) {
                    val index = positions[random.nextInt(positions.size)]
                    val choices = letters.filter { it != result[index] }
                    result.setCharAt(index, choices[random.nextInt(choices.length)])
                } else result.insert(random.nextInt(result.length+1),letters[random.nextInt(letters.length)])
            } else result.insert(random.nextInt(result.length+1),letters[random.nextInt(letters.length)])
        }
        return result.toString()
    }
}
