package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.language.CitySymbolResult
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.model.*
import java.util.Locale

internal data class PartyRewards(
    val resetVersion: Long,
    val baseline: Milestones?,
    val revision: Long = 0,
    val bonuses: SessionBonusProgress = SessionBonusProgress(),
    val textHintCityId: String? = null,
    val finishOutcome: SessionOutcome? = null,
) {
    fun advance(
        rules: SessionXpRules,
        previous: GameSession?,
        next: GameSession,
        move: Move?,
        answerNanos: Long?,
        streakInterrupted: Boolean,
    ): PartyRewards {
        if (next.revision <= revision) return this
        val progress = when {
            move != null -> {
                val oldHealth = previous?.battle?.health
                val newHealth = next.battle?.health
                bonuses.accept(move.xpAnswer(
                    independent = !move.usedCityHint && previous?.paidHint?.cityId != move.cityId &&
                        textHintCityId != move.cityId,
                    answerNanos = answerNanos,
                    hit = oldHealth != null && newHealth != null && newHealth < oldHealth,
                ), rules)
            }
            streakInterrupted -> bonuses.interrupt()
            else -> bonuses
        }
        return copy(revision = next.revision, bonuses = progress,
            textHintCityId = textHintCityId.takeUnless { move != null || streakInterrupted })
    }

    companion object {
        fun recoverLegacy(session: GameSession, generation: Long, rules: SessionXpRules): PartyRewards {
            val breaks = session.actions.history.asSequence()
                .filter { it.action == GameAction.Skip || it.origin == HistoryActionOrigin.LifeLost }
                .map { it.afterCities }.toSet()
            var bonuses = SessionBonusProgress()
            session.history.moves.forEachIndexed { index, move ->
                if (index in breaks) bonuses = bonuses.interrupt()
                if (move.player == Player.Human) {
                    bonuses = bonuses.accept(move.xpAnswer(independent = null, answerNanos = null, hit = false), rules)
                }
            }
            if (session.history.moves.size in breaks) bonuses = bonuses.interrupt()
            return PartyRewards(generation, null, session.revision, bonuses)
        }
    }
}

internal fun Move.xpAnswer(independent: Boolean?, answerNanos: Long?, hit: Boolean): XpAnswer {
    val rules = GameLanguageProfiles.production.find(language)?.letterRules
    val first = rules?.firstSymbol(playedName) as? CitySymbolResult.Found
    return XpAnswer(
        country = city.countryCode?.trim()?.uppercase(Locale.ROOT)
            ?.takeIf { it.length == 2 && it.all { char -> char in 'A'..'Z' } },
        capital = city.featureCode == "PPLC",
        population = city.population,
        firstLetter = first?.letter,
        lastLetter = gameLetter,
        nameLetters = cityNameLetterCount(playedName),
        independent = independent,
        answerNanos = answerNanos,
        hit = hit,
    )
}
