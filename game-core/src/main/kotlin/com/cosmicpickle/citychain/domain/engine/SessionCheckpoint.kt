package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.validation.*

/** Accepted facts only. Catalog metadata is resolved using the pinned catalog version. */
data class SessionCheckpoint(
    val sessionId: String,
    val config: SessionConfig,
    val revision: Long,
    val status: GameStatus,
    val moves: List<AcceptedMove>,
    val victory: HumanVictoryReason?,
    val continued: Boolean,
    val completion: CompletionReason?,
    val hint: PaidCityHint?,
    val hintSpend: Long,
    val choiceKind: MatchKind?,
    val candidates: List<Candidate>,
    val actions: GameActions = GameActions(),
    val survival: SurvivalState? = if (config.timed) SurvivalRules().start() else null,
    val battle: BattleState? = null,
) {
    data class AcceptedMove(val player: Player, val cityId: String, val spelling: String,
                            val points: Long, val hinted: Boolean, val battleDoubled: Boolean = false)
    data class Candidate(val cityId: String, val spelling: String, val distance: Int)

    internal fun materialize(lookup: PlayerCitiesLookup, validator: PlayerMoveValidator): GameSession {
        fun name(id: String, spelling: String): CatalogName =
            requireNotNull(lookup.findName(id, spelling)).also {
                require(it.cityId == id && it.playedName == spelling && it.language == config.language)
            }
        val history = CitiesHistory.withActions(config.language, moves.map { saved ->
            val catalog = name(saved.cityId, saved.spelling)
            Move(saved.player, catalog.city, config.language, catalog.lastSymbol.letter,
                catalog.lastSymbol.range, saved.points, saved.spelling, saved.hinted, saved.battleDoubled)
        }, actions.history)
        fun session(phase: GameStatus, at: Long, choice: GameChoice?) =
            GameSession(sessionId, config, history, phase, at, victory, continued, choice, completion, hint, hintSpend, actions, survival, battle)
        require((status == GameStatus.AwaitingChoice) == (choiceKind != null))
        require((choiceKind == null) == candidates.isEmpty())
        val choice = choiceKind?.let { kind ->
            val source = session(GameStatus.HumanTurn, revision - 1, null)
            val context = ValidationContext(source, source.revision)
            val choices = candidates.map {
                validator.evaluate(CityNameMatch(name(it.cityId, it.spelling), it.distance), context)
            }
            GameChoice(ChoiceToken(sessionId, revision), PendingSelection(context, kind, choices))
        }
        return session(status, revision, choice)
    }

    companion object {
        fun from(session: GameSession) = SessionCheckpoint(session.sessionId, session.config,
            session.revision, session.status, session.history.moves.map {
                AcceptedMove(it.player, it.cityId, it.playedName, it.points, it.usedCityHint, it.battleDoubled)
            }, session.humanVictory, session.continuedAfterVictory, session.completionReason,
            session.paidHint, session.hintSpend, session.pendingChoice?.matchKind,
            session.pendingChoice?.candidates.orEmpty().map { Candidate(it.cityId, it.playedName, it.distance) }, session.actions, session.survival, session.battle)
    }
}
