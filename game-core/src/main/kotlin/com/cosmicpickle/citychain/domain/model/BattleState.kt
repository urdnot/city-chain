package com.cosmicpickle.citychain.domain.model

import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import java.text.Normalizer
import java.util.Collections
import java.util.Locale

private const val SHIELD_ENDING_COUNT = 8

data class BattleRules(
    val minShields: Int = 2,
    val maxShields: Int = 4,
    val shieldValue: Int = 1000,
    val initialHealth: Int = 5000,
    val initialEndings: Int = 2,
    val extraEndings: Int = 1,
    val endingSeries: Int = 3,
    val shortLength: Int = 7,
    val shortSeries: Int = 2,
    val longLength: Int = 13,
    val longSeries: Int = 1,
    val countrySeries: Int = 3,
) {
    init {
        require(minShields in 1..maxShields && maxShields <= 4)
        require(shieldValue > 0 && initialHealth > maxShields.toLong() * shieldValue)
        require(initialEndings in 1..5 && extraEndings > 0)
        require(endingSeries in 1..3 && countrySeries in 1..3 && shortSeries in 1..3 && longSeries in 1..3)
        require(shortLength > 0 && longLength >= shortLength)
    }

    fun start(endings: List<Char>, random: RandomSource): BattleState {
        val count = minShields + random.index(maxShields - minShields + 1)
        val shieldEndingCount = minOf(SHIELD_ENDING_COUNT, endings.size)
        val shields = List(count) {
            when (random.index(3)) {
                0 -> BattleShield.Ending(endings[random.index(shieldEndingCount)], endingSeries)
                1 -> if (random.index(2) == 0) BattleShield.Length(shortLength, shortSeries) else BattleShield.Length(longLength, longSeries)
                else -> BattleShield.Country(countrySeries)
            }
        }
        return BattleState(initialHealth, initialHealth, shields, 0, 0, null, attackLetters(endings, random, initialEndings),
            shieldValue, initialEndings, extraEndings)
    }
}

sealed interface BattleShield {
    val required: Int
    data class Ending(val letter: Char, override val required: Int = 3) : BattleShield {
        init { require(letter.isLetter() && required in 1..3) }
    }
    data class Length(val minimum: Int, override val required: Int) : BattleShield {
        init { require(minimum > 0 && required in 1..3) }
    }
    data class Country(override val required: Int = 3) : BattleShield {
        init { require(required in 1..3) }
    }
}

/** Values are copied on construction; saved and published snapshots share only immutable facts. */
@ConsistentCopyVisibility
data class BattleState private constructor(
    val maximumHealth: Int,
    val health: Int,
    val shields: List<BattleShield>,
    val removed: Int,
    val progress: Int,
    val country: String?,
    val attackEndings: List<Char>,
    val shieldValue: Int,
    val initialEndings: Int,
    val extraEndings: Int,
) {
    val remaining: Int get() = shields.size - removed
    val activeShield: BattleShield? get() = shields.getOrNull(removed)
    val floor: Int get() = remaining * shieldValue

    init {
        require(shields.size in 1..4 && removed in 0..shields.size)
        require(shieldValue > 0 && shields.size.toLong() * shieldValue < maximumHealth)
        require(health in floor..maximumHealth)
        require(progress in 0 until (activeShield?.required ?: 1))
        require((country != null) == (activeShield is BattleShield.Country && progress > 0))
        require(country == null || country == countryCode(country))
        require(initialEndings in 1..5 && extraEndings > 0)
        require(attackEndings.size == attackCount(removed) && attackEndings.distinct().size == attackEndings.size)
        require(attackEndings.all { it.isLetter() })
    }

    private fun attackCount(removed: Int): Int =
        minOf(5L, initialEndings + removed.toLong() * extraEndings).toInt()

    fun threshold(index: Int): Int = (shields.size - index) * shieldValue

    fun validateLanguage(language: GameLanguage) {
        val endings = GameLanguageProfiles.production.require(language).playableEndings()
        require(attackEndings.all { it in endings })
        require(shields.filterIsInstance<BattleShield.Ending>().all { it.letter in endings })
    }

    internal fun afterMove(move: Move, endings: List<Char>, random: RandomSource): BattleState {
        val shield = activeShield
        val nextCountry = if (shield is BattleShield.Country && move.isIndependentAnswer) countryCode(move.city.countryCode) else null
        val nextProgress = if (!move.isIndependentAnswer) 0 else when (shield) {
            is BattleShield.Ending -> if (move.gameLetter == shield.letter) progress + 1 else 0
            is BattleShield.Length -> if (letterCount(move.playedName) >= shield.minimum) progress + 1 else 0
            is BattleShield.Country -> if (nextCountry == null) 0 else if (country == nextCountry) progress + 1 else 1
            null -> 0
        }
        val removedNow = shield != null && nextProgress == shield.required
        val nextRemoved = removed + if (removedNow) 1 else 0
        val nextFloor = (shields.size - nextRemoved) * shieldValue
        val damage = if (move.isIndependentAnswer && move.gameLetter in attackEndings)
            minOf(move.points, (health - nextFloor).toLong()).toInt() else 0
        val nextHealth = health - damage
        val count = attackCount(nextRemoved)
        return copy(health = nextHealth, removed = nextRemoved,
            progress = if (removedNow) 0 else nextProgress,
            country = nextCountry.takeUnless { removedNow },
            attackEndings = if (nextHealth > 0 || health == 0) attackLetters(endings, random, count)
                else Collections.unmodifiableList(attackEndings + endings.filterNot { it in attackEndings }.take(count - attackEndings.size)))
    }

    internal fun afterSkip(endings: List<Char>, random: RandomSource) = resetSeries().copy(
        attackEndings = attackLetters(endings, random, attackEndings.size))

    internal fun resetSeries() = copy(progress = 0, country = null)

    companion object {
        operator fun invoke(maximumHealth: Int, health: Int, shields: List<BattleShield>, removed: Int,
            progress: Int, country: String?, attackEndings: List<Char>, shieldValue: Int = 1500,
            initialEndings: Int = 2, extraEndings: Int = 1): BattleState = BattleState(maximumHealth, health,
            Collections.unmodifiableList(ArrayList(shields)), removed, progress, country,
            Collections.unmodifiableList(ArrayList(attackEndings)), shieldValue, initialEndings, extraEndings)
    }
}

private fun RandomSource.index(size: Int): Int {
    val value = nextDouble()
    require(size > 0 && value.isFinite() && value >= 0.0 && value < 1.0)
    return (value * size).toInt().coerceAtMost(size - 1)
}

private fun attackLetters(endings: List<Char>, random: RandomSource, count: Int): List<Char> {
    val pool = endings.distinct().toMutableList()
    require(pool.size >= count)
    return Collections.unmodifiableList(List(count) { pool.removeAt(random.index(pool.size)) })
}

private fun countryCode(value: String?) = value?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }

private fun letterCount(name: String): Int = Normalizer.normalize(name, Normalizer.Form.NFC).codePoints()
    .filter { Character.isLetter(it) }.count().toInt()
