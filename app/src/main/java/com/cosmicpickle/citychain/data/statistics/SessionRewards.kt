package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty
import java.math.BigInteger

enum class SessionOutcome { Completed, Victory, Defeat }

data class XpBonusAward(val type: XpBonus, val count: Int, val xp: Long)

data class SessionReward(
    val score: Long,
    val outcome: SessionOutcome,
    val baseXp: Long,
    val bonuses: List<XpBonusAward>,
    val victoryXp: Long?,
    val totalXp: Long,
)

data class SessionResults(
    val sessionId: String,
    val score: Long,
    val outcome: SessionOutcome,
    val reward: SessionReward? = null,
    val previousXp: Long = 0,
    val currentXp: Long = previousXp,
    val newAchievementIds: List<String> = emptyList(),
)

internal data class XpAnswer(
    val country: String? = null,
    val capital: Boolean = false,
    val population: Long? = null,
    val firstLetter: Char? = null,
    val lastLetter: Char? = null,
    val nameLetters: Int,
    val independent: Boolean?,
    val answerNanos: Long?,
    val hit: Boolean,
)

internal data class XpStreak(val key: String, val size: Int)

internal data class SessionBonusProgress(
    val counts: Map<XpBonus, Int> = emptyMap(),
    val continents: Map<XpContinent, Int> = emptyMap(),
    val initialLetters: Set<Char> = emptySet(),
    val streaks: Map<XpBonus, XpStreak> = emptyMap(),
) {
    fun interrupt() = copy(streaks = emptyMap())

    fun accept(answer: XpAnswer, rules: SessionXpRules): SessionBonusProgress {
        val nextCounts = counts.toMutableMap()
        val nextStreaks = streaks.toMutableMap()
        fun increment(type: XpBonus) {
            nextCounts[type] = nextCounts.getOrDefault(type, 0) + 1
        }
        fun streak(type: XpBonus, key: String?) {
            if (key == null) {
                nextStreaks.remove(type)
                return
            }
            val size = (nextStreaks[type]?.takeIf { it.key == key }?.size ?: 0) + 1
            if (size == rules.bonuses.getValue(type).count) {
                increment(type)
                nextStreaks.remove(type)
            } else {
                nextStreaks[type] = XpStreak(key, size)
            }
        }

        if (answer.capital) increment(XpBonus.Capitals)
        val population = answer.population
        if (population != null && population >= rules.metroPopulation) increment(XpBonus.Metropolises)
        if (population != null && population in 1 until rules.smallPopulationExclusive.toLong()) increment(XpBonus.SmallTowns)
        if (answer.nameLetters >= rules.longNameLetters) increment(XpBonus.LongNames)
        if (answer.nameLetters in 1..rules.shortNameLetters) increment(XpBonus.Brevity)
        val independent = answer.independent == true
        if (independent && answer.answerNanos != null &&
            answer.answerNanos in 0 until rules.fastSecondsExclusive * 1_000_000_000L
        ) increment(XpBonus.Lightning)
        streak(XpBonus.Country, answer.country)
        streak(XpBonus.SameLetter, answer.lastLetter?.toString())
        streak(XpBonus.Independence, "answer".takeIf { independent })
        streak(XpBonus.Unstoppable, "hit".takeIf { answer.hit })

        val continent = answer.country?.let(rules.continents::get)
        val nextContinents = if (continent == null) continents else
            continents + (continent to (continents.getOrDefault(continent, 0) + 1))
        val letters = if (answer.firstLetter == null) initialLetters else initialLetters + answer.firstLetter
        return SessionBonusProgress(nextCounts, nextContinents, letters, nextStreaks)
    }

    fun awards(rules: SessionXpRules, baseline: Milestones?, records: Milestones): List<XpBonusAward> =
        XpBonus.entries.mapNotNull { type ->
            val rule = rules.bonuses.getValue(type)
            val count = when (type) {
                XpBonus.Country, XpBonus.SameLetter, XpBonus.Independence, XpBonus.Unstoppable -> counts.getOrDefault(type, 0)
                XpBonus.World -> worldSets(rule.count)
                XpBonus.Alphabet -> initialLetters.size / rule.count
                XpBonus.Excellence -> (baseline?.let { improvedRecords(it, records) } ?: 0) / rule.count
                else -> counts.getOrDefault(type, 0) / rule.count
            }.let { if (rule.repeatable) it else minOf(it, 1) }
            if (count == 0) null else {
                val xp = rules.roundDown(count.toBigInteger() * rule.xp.toBigInteger()).asXp()
                XpBonusAward(type, count, xp)
            }
        }

    private fun worldSets(size: Int): Int {
        val total = continents.values.sumOf { it.toLong() }
        var low = 0L
        var high = total / size
        while (low < high) {
            val sets = (low + high + 1) / 2
            // A continent can contribute at most one city to each set.
            if (continents.values.sumOf { minOf(it.toLong(), sets) } >= sets * size) low = sets
            else high = sets - 1
        }
        return Math.toIntExact(low)
    }
}

internal fun SessionXpRules.reward(
    score: Long,
    difficulty: Difficulty,
    outcome: SessionOutcome,
    progress: SessionBonusProgress,
    baseline: Milestones?,
    records: Milestones,
): SessionReward {
    require(score >= 0)
    val bonuses = progress.awards(this, baseline, records)
    val base = roundDown(baseRate.apply(score.toBigInteger()))
    val subtotal = bonuses.fold(base) { sum, row -> sum + row.xp.toBigInteger() }
    val total = if (outcome == SessionOutcome.Victory)
        roundDown(victoryRates.getValue(difficulty).apply(subtotal + victoryBase.toBigInteger()))
    else subtotal
    val victory = if (outcome == SessionOutcome.Victory) (total - subtotal).asXp() else null
    return SessionReward(score, outcome, base.asXp(), bonuses, victory, total.asXp())
}

private fun SessionXpRules.roundDown(xp: BigInteger): BigInteger =
    xp - xp.remainder(roundingStep.toBigInteger())

private fun BigInteger.asXp(): Long {
    check(signum() >= 0 && bitLength() < Long.SIZE_BITS) { "Experience does not fit in storage" }
    return toLong()
}

private fun improvedRecords(before: Milestones, after: Milestones): Int {
    fun <T : Comparable<T>> higher(old: T?, new: T?) = old != null && new != null && new > old
    return listOf(
        higher(before.chain, after.chain),
        higher(after.fastestNanos, before.fastestNanos),
        higher(before.countries, after.countries),
        higher(before.name?.letters, after.name?.letters),
        higher(before.score, after.score),
        higher(before.kilometers, after.kilometers),
    ).count { it }
}
