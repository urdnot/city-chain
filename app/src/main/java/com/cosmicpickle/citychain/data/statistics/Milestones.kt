package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.*
import java.text.Normalizer
import kotlin.math.*

data class LongestName(val cityId: String, val language: String, val spelling: String, val letters: Int)

data class Milestones(
    val chain: Int? = null,
    val fastestNanos: Long? = null,
    val countries: Int? = null,
    val name: LongestName? = null,
    val score: Long? = null,
    val kilometers: Double? = null,
) {
    fun improvedBy(other: Milestones) = Milestones(
        listOfNotNull(chain, other.chain).maxOrNull(),
        listOfNotNull(fastestNanos, other.fastestNanos).minOrNull(),
        listOfNotNull(countries, other.countries).maxOrNull(),
        listOfNotNull(name, other.name).maxByOrNull { it.letters },
        listOfNotNull(score, other.score).maxOrNull(),
        listOfNotNull(kilometers, other.kilometers).maxOrNull(),
    )
}

internal fun milestonesFor(moves: List<Move>, countryCount: Int, score: Long, fastestNanos: Long?): Milestones {
    val longest = moves.asSequence().filter { it.isIndependentAnswer }.map { move ->
        LongestName(move.cityId, move.language.code, move.playedName, cityNameLetterCount(move.playedName))
    }.maxByOrNull { it.letters }
    return Milestones(moves.size, fastestNanos, countryCount.takeIf { it > 0 }, longest,
        score.takeIf { it > 0 }, routeLength(moves))
}

internal fun cityNameLetterCount(name: String): Int {
    val normalized = Normalizer.normalize(name, Normalizer.Form.NFC)
    var letters = 0
    var index = 0
    while (index < normalized.length) {
        val cp = Character.codePointAt(normalized, index)
        if (Character.isLetter(cp)) letters++
        index += Character.charCount(cp)
    }
    return letters
}

private fun routeLength(moves: List<Move>): Double? {
    var previous: GeoPoint? = null
    var total = 0.0
    for (move in moves) {
        val point = move.city.location ?: return null
        val start = previous
        if (start != null) {
            val lat = Math.toRadians(start.latitude)
            val next = Math.toRadians(point.latitude)
            val delta = Math.toRadians(point.longitude - start.longitude)
            val a = sin((next - lat) / 2).pow(2) + cos(lat) * cos(next) * sin(delta / 2).pow(2)
            total += 2 * 6371.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        }
        previous = point
    }
    return total.takeIf { moves.size >= 2 }
}
