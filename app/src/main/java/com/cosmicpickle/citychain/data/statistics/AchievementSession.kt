package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.data.statistics.Metric.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.session.xpAnswer

/** Only facts that cannot be reconstructed reliably from the final list of cities. */
internal data class PartyAchievements(
    val revision: Long = 0,
    val runs: Map<Metric, Int> = emptyMap(),
    val best: Map<Metric, Int> = emptyMap(),
    val countries: List<String> = emptyList(),
    val lastLetter: Char? = null,
    val lastLength: Int = 0,
    val peak: Long = 0,
    val paid: Boolean = false,
    val assisted: Boolean = false,
    val hintThisTurn: Boolean = false,
    val changeThisTurn: Boolean = false,
    val replacement: Char? = null,
    val answeredChanges: Int = 0,
) {
    fun advance(previous: GameSession?, next: GameSession, human: Move?, nanos: Long?): PartyAchievements {
        if (next.revision <= revision) return this
        val current = copy(revision = next.revision, peak = maxOf(peak, next.humanScore))
        val action = next.actions.history.lastOrNull()?.takeIf {
            next.actions.history.size > (previous?.actions?.history?.size ?: 0)
        }
        return when {
            human != null && !human.isIndependentAnswer -> current.interrupt()
            human != null -> current.accept(
                human.xpAnswer(true, nanos, human.gameLetter in previous?.battle?.attackEndings.orEmpty()))
            action?.origin == HistoryActionOrigin.LifeLost || action?.action == GameAction.Skip -> current.interrupt()
            action?.action == GameAction.ChangeLetter -> current.change(requireNotNull(action.replacement))
            action?.action == GameAction.Joker -> current.joker()
            previous?.paidHint == null && next.paidHint != null -> current.hint(purchased = true)
            next.actions.textHint != null && next.actions.stock.textHint < (previous?.actions?.stock?.textHint ?: 0) ->
                current.hint(purchased = false)
            else -> current
        }
    }

    fun interrupt() = copy(runs = emptyMap(), countries = emptyList(), lastLetter = null, lastLength = 0,
        hintThisTurn = false, changeThisTurn = false, replacement = null)

    fun hint(purchased: Boolean) = copy(paid = paid || purchased, assisted = true, hintThisTurn = true,
        runs = runs - Unaided - Fast)

    fun joker() = copy(replacement = null)

    fun change(letter: Char) = copy(assisted = true, changeThisTurn = true, replacement = letter,
        runs = runs - Unaided)

    fun accept(answer: XpAnswer): PartyAchievements {
        val current = mutableMapOf<Metric, Int>()
        val records = best.toMutableMap()
        fun record(metric: Metric, count: Int) {
            if (count > 0) current[metric] = count
            if (count > records.getOrDefault(metric, 0)) records[metric] = count
        }
        fun extend(metric: Metric, eligible: Boolean, continues: Boolean = true) {
            if (eligible) record(metric, 1 + if (continues) runs.getOrDefault(metric, 0) else 0)
        }
        val country = answer.country
        val window = if (country == null) emptyList() else
            (countries.drop(countries.indexOf(country) + 1) + country)
                .takeLast(metricLimits.getValue(DifferentCountries).toInt())
        record(DifferentCountries, window.size)
        extend(SameCountry, country != null, country == countries.lastOrNull())
        extend(SameEnding, answer.lastLetter != null, answer.lastLetter == lastLetter)
        extend(Growing, answer.nameLetters > 0, answer.nameLetters > lastLength)
        extend(Loops, answer.firstLetter != null && answer.firstLetter == answer.lastLetter)
        extend(Unaided, !hintThisTurn && !changeThisTurn)
        extend(Fast, !hintThisTurn && answer.answerNanos != null &&
            answer.answerNanos in 0L until AchievementLimits.FAST_BELOW_SECONDS * 1_000_000_000L)
        extend(Unbroken, true)
        extend(Hits, answer.hit)
        return copy(runs = current, best = records, countries = window, lastLetter = answer.lastLetter,
            lastLength = answer.nameLetters, hintThisTurn = false, changeThisTurn = false, replacement = null,
            answeredChanges = if (replacement != null && replacement == answer.firstLetter) {
                (answeredChanges + 1).coerceAtMost(AchievementLimits.ANSWERED_CHANGES)
            } else answeredChanges)
    }
}

/** Computed once from the already accepted history before entering the statistics transaction. */
internal class AchievementCities {
    var count = 0L
        private set
    val byCountry = mutableMapOf<String, MutableSet<String>>()
    val capitals = mutableSetOf<String>()
    private val continents = IntArray(XpContinent.entries.size)
    private val alphabet = mutableSetOf<Char>()
    private var metros = 0L
    private var small = 0L
    private var longNames = 0L
    private var shortNames = 0L
    private var capitalCount = 0L

    fun add(id: String, city: XpAnswer, groups: Map<String, XpContinent>) {
        count++
        city.country?.let { code ->
            groups[code]?.let { continents[it.ordinal]++ }
            byCountry.getOrPut(code) { mutableSetOf() }.add(id)
        }
        if (city.capital) {
            capitalCount++
            capitals.add(id)
        }
        if (city.population != null && city.population >= AchievementLimits.METRO_FROM) metros++
        if (city.population != null && city.population in 1 until AchievementLimits.SMALL_BELOW) small++
        if (city.nameLetters >= AchievementLimits.LONG_FROM) longNames++
        if (city.nameLetters in 1..AchievementLimits.SHORT_THROUGH) shortNames++
        city.firstLetter?.let(alphabet::add)
    }

    fun records() = mapOf(
        Continents to continents.count { it >= AchievementLimits.CITIES_PER_CONTINENT }.toLong(),
        Alphabet to alphabet.size.toLong(),
        Capitals to capitalCount, Metros to metros, Small to small, LongNames to longNames,
        ShortNames to shortNames, Endurance to count)

    companion object {
        fun from(game: GameSession, groups: Map<String, XpContinent>) = AchievementCities().apply {
            for (move in game.history.moves) if (move.isIndependentAnswer) {
                add(move.cityId, move.xpAnswer(true, null, false), groups)
            }
        }
    }
}
