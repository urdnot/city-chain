package com.cosmicpickle.citychain.data.statistics

import android.content.res.Resources
import androidx.annotation.ArrayRes
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty
import java.math.BigInteger

enum class XpBonus(@ArrayRes internal val rule: Int) {
    Country(R.array.session_xp_country),
    World(R.array.session_xp_world),
    Capitals(R.array.session_xp_capitals),
    Metropolises(R.array.session_xp_metropolises),
    SmallTowns(R.array.session_xp_small_towns),
    SameLetter(R.array.session_xp_same_letter),
    Alphabet(R.array.session_xp_alphabet),
    LongNames(R.array.session_xp_long_names),
    Brevity(R.array.session_xp_brevity),
    Independence(R.array.session_xp_independence),
    Lightning(R.array.session_xp_lightning),
    Unstoppable(R.array.session_xp_unstoppable),
    Excellence(R.array.session_xp_excellence),
}

internal enum class XpContinent { Europe, Asia, Africa, Oceania, Americas }

internal data class XpRate(val numerator: Int, val denominator: Int) {
    init { require(numerator > 0 && denominator > 0) }
    fun apply(value: BigInteger): BigInteger =
        value.multiply(numerator.toBigInteger()).divide(denominator.toBigInteger())
}

internal data class XpBonusRule(val xp: Int, val count: Int, val repeatable: Boolean) {
    init { require(xp > 0 && count > 0) }
}

internal data class SessionXpRules(
    val baseRate: XpRate,
    val roundingStep: Int,
    val victoryBase: Int,
    val victoryRates: Map<Difficulty, XpRate>,
    val bonuses: Map<XpBonus, XpBonusRule>,
    val metroPopulation: Int,
    val smallPopulationExclusive: Int,
    val longNameLetters: Int,
    val shortNameLetters: Int,
    val fastSecondsExclusive: Int,
    val continents: Map<String, XpContinent>,
    val levels: ExperienceRules,
) {
    init {
        require(roundingStep > 0 && victoryBase >= 0)
        require(victoryRates.keys == Difficulty.entries.toSet())
        require(victoryRates.values.all { it.numerator >= it.denominator })
        require(bonuses.keys == XpBonus.entries.toSet())
        require(bonuses.getValue(XpBonus.World).count <= XpContinent.entries.size)
        require(metroPopulation > 0 && smallPopulationExclusive > 1)
        require(longNameLetters > 0 && shortNameLetters > 0 && fastSecondsExclusive > 0)
    }

    companion object {
        fun from(resources: Resources): SessionXpRules {
            fun integer(id: Int) = resources.getInteger(id)
            fun rate(numerator: Int, denominator: Int) = XpRate(integer(numerator), integer(denominator))
            val continentResources = mapOf(
                XpContinent.Europe to R.string.session_xp_continent_eu,
                XpContinent.Asia to R.string.session_xp_continent_as,
                XpContinent.Africa to R.string.session_xp_continent_af,
                XpContinent.Oceania to R.string.session_xp_continent_oc,
                XpContinent.Americas to R.string.session_xp_continent_am,
            )
            val continents = buildMap {
                for ((continent, resource) in continentResources) {
                    for (code in resources.getString(resource).split(' ')) {
                        require(code.length == 2 && code.all { it in 'A'..'Z' } && code !in this)
                        put(code, continent)
                    }
                }
            }
            return SessionXpRules(
                rate(R.integer.session_xp_base_numerator, R.integer.session_xp_base_denominator),
                integer(R.integer.session_xp_rounding_step),
                integer(R.integer.session_xp_win_base),
                mapOf(
                    Difficulty.Easy to rate(R.integer.session_xp_easy_numerator, R.integer.session_xp_easy_denominator),
                    Difficulty.Medium to rate(R.integer.session_xp_medium_numerator, R.integer.session_xp_medium_denominator),
                    Difficulty.Hard to rate(R.integer.session_xp_hard_numerator, R.integer.session_xp_hard_denominator),
                ),
                XpBonus.entries.associateWith {
                    val rule = resources.getIntArray(it.rule)
                    require(rule.size == 3 && rule[2] in 0..1)
                    XpBonusRule(rule[0], rule[1], rule[2] == 1)
                },
                integer(R.integer.session_xp_metro_population),
                integer(R.integer.session_xp_small_population_exclusive),
                integer(R.integer.session_xp_long_name_letters),
                integer(R.integer.session_xp_short_name_letters),
                integer(R.integer.session_xp_fast_seconds_exclusive),
                continents,
                ExperienceRules.from(resources),
            )
        }
    }
}
