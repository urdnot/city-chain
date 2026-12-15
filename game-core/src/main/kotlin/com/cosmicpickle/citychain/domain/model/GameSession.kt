package com.cosmicpickle.citychain.domain.model

data class PaidCityHint(val cityId: String, val name: String)

/** Immutable accepted data. Commands and catalog validation belong to GameEngine. */
class GameSession internal constructor(
    val sessionId: String,
    val config: SessionConfig,
    val history: CitiesHistory,
    val status: GameStatus,
    val revision: Long = 0,
    val humanVictory: HumanVictoryReason? = null,
    val continuedAfterVictory: Boolean = false,
    val pendingChoice: GameChoice? = null,
    val completionReason: CompletionReason? = null,
    val paidHint: PaidCityHint? = null,
    val hintSpend: Long = 0,
    val actions: GameActions = GameActions(),
) {
    val humanScore: Long get() = history.humanScore - hintSpend
    val humanCorrectMoves: Int get() = history.humanCorrectMoves
    val completedChainLength: Int? get() = history.moves.size.takeIf { humanCorrectMoves > 0 }

    val countryCounts: Map<String, Int> by lazy {
        val counts = history.moves.asSequence()
            .filter { it.isIndependentAnswer }
            .mapNotNull { it.city.countryCode?.trim() }
            .filter { code -> code.length == 2 && code.all { it in 'a'..'z' || it in 'A'..'Z' } }
            .groupingBy { it.uppercase(java.util.Locale.ROOT) }
            .eachCount()
        java.util.Collections.unmodifiableMap(counts)
    }

    val usedCityIds: Set<String> get() = history.usedCityIds
    val requiredFirstLetter: Char? get() = actions.history.lastOrNull {
        it.afterCities == history.moves.size && it.action == GameAction.ChangeLetter
    }?.replacement ?: history.moves.lastOrNull()?.gameLetter
    val playerRequiredLetter: Char? get() = requiredFirstLetter.takeUnless { actions.jokerActive }
    val nextPlayer: Player? get() = status.nextPlayer
    val result: GameResult? get() = (status as? GameStatus.Finished)?.result
    val effectiveAiDifficulty: Difficulty get() = if (continuedAfterVictory) Difficulty.Hard else config.difficulty

    private val continuableVictory: Boolean get() = humanVictory == HumanVictoryReason.ScoreTargetReached

    init {
        requireSessionId(sessionId)
        require(hintSpend in 0..history.humanScore)
        require(revision >= 0) { "revision must be nonnegative" }
        require(history.language == config.language) { "history must use session language" }
        require(actions.history.zipWithNext().all { (first, next) -> first.afterCities <= next.afterCities })
        require(actions.history.all { it.afterCities <= history.moves.size })
        require(actions.earned <= history.humanScore && actions.answers <= history.humanCorrectMoves)
        require(!actions.jokerActive || status == GameStatus.HumanTurn || status == GameStatus.AwaitingChoice)
        require(!continuedAfterVictory || continuableVictory)
        require((status == GameStatus.AwaitingChoice) == (pendingChoice != null))
        require((status is GameStatus.Finished) == (completionReason != null))
        when (status) {
            GameStatus.AppTurn, GameStatus.HumanTurn -> require(status == activeStatus(history))
            GameStatus.AwaitingChoice -> {
                require(activeStatus(history) == GameStatus.HumanTurn)
                val choice = requireNotNull(pendingChoice)
                val source = choice.selection.context
                require(choice.token == ChoiceToken(sessionId, revision))
                require(source.requestRevision == revision - 1 && source.session.revision == source.requestRevision)
                require(source.session.status == GameStatus.HumanTurn && sameAcceptedContext(source.session))
            }
            GameStatus.AwaitingFinishOrContinue -> {
                require(history.moves.isNotEmpty() && activeStatus(history) == GameStatus.AppTurn)
                require(continuableVictory && !continuedAfterVictory)
            }
            is GameStatus.Finished -> when (val final = status.result) {
                is GameResult.HumanWon -> {
                    require(history.moves.isNotEmpty() && humanVictory == final.reason)
                    require(completionReason != CompletionReason.HumanSurrendered)
                    if (completionReason == CompletionReason.AiNoMoves) {
                        require(activeStatus(history) == GameStatus.AppTurn)
                        require(humanVictory == HumanVictoryReason.AiNoMoves || continuedAfterVictory)
                    }
                    if (humanVictory == HumanVictoryReason.AiNoMoves) require(completionReason == CompletionReason.AiNoMoves && !continuedAfterVictory)
                }
                is GameResult.AppWon -> {
                    require(humanVictory == null && activeStatus(history) == GameStatus.HumanTurn)
                    require(completionReason == CompletionReason.HumanSurrendered)
                }
                GameResult.Abandoned -> require(humanVictory == null && completionReason == CompletionReason.Abandoned)
            }
        }
        if (humanVictory != null && status !is GameStatus.Finished) {
            require(continuableVictory)
            require(continuedAfterVictory || status == GameStatus.AwaitingFinishOrContinue)
        }
    }

    internal fun sameAcceptedContext(other: GameSession): Boolean =
        sessionId == other.sessionId && config == other.config && history.moves == other.history.moves &&
            hintSpend == other.hintSpend && paidHint == other.paidHint && actions == other.actions &&
            humanVictory == other.humanVictory && continuedAfterVictory == other.continuedAfterVictory

    private fun checkedHistory(moves: List<Move>, nextActions: GameActions = actions): CitiesHistory {
        require(moves.size >= history.moves.size && moves.take(history.moves.size) == history.moves) {
            "accepted history prefix must not be changed or removed"
        }
        return if (moves === history.moves && nextActions.history === actions.history) history
        else CitiesHistory.withActions(config.language, moves, nextActions.history)
    }

    /** Compatibility factory for trusted accepted data; does not execute engine commands. */
    fun withAcceptedHistory(moves: List<Move>, result: GameResult? = null): GameSession {
        require(status == GameStatus.AppTurn || status == GameStatus.HumanTurn) { "session is not in an ordinary active turn" }
        val nextHistory = checkedHistory(moves)
        val active = activeStatus(nextHistory)
        when (result) {
            is GameResult.HumanWon -> require(nextHistory.moves.isNotEmpty() &&
                (active == GameStatus.AppTurn || humanVictory != null)) { "app defeat requires an app turn after a human move" }
            is GameResult.AppWon -> require(active == GameStatus.HumanTurn && humanVictory == null) {
                "human surrender requires a human turn before victory"
            }
            GameResult.Abandoned, null -> Unit
        }
        val final = if (result == GameResult.Abandoned && humanVictory != null) GameResult.HumanWon(humanVictory) else result
        val victory = (final as? GameResult.HumanWon)?.reason ?: humanVictory
        require(humanVictory == null || victory == humanVictory) { "achieved victory cannot change" }
        val reason = if (result == GameResult.Abandoned) CompletionReason.Abandoned else final?.let(::reasonFor)
        return GameSession(sessionId, config, nextHistory, final?.let(GameStatus::Finished) ?: active,
            revision, victory, continuedAfterVictory, completionReason = reason, hintSpend = hintSpend,
            paidHint = paidHint.takeIf { final == null && nextHistory.moves.size == history.moves.size },
            actions = if (final != null || nextHistory.moves.size != history.moves.size) actions.nextTurn() else actions)
    }

    /** Engine-only snapshot transition; never adopts mutable input or reopens Finished. */
    internal fun transition(
        status: GameStatus,
        moves: List<Move> = history.moves,
        humanVictory: HumanVictoryReason? = this.humanVictory,
        continuedAfterVictory: Boolean = this.continuedAfterVictory,
        pendingChoice: GameChoice? = null,
        completionReason: CompletionReason? = null,
        hintSpend: Long = this.hintSpend,
        paidHint: PaidCityHint? = this.paidHint.takeIf { status == GameStatus.HumanTurn || status == GameStatus.AwaitingChoice },
        actions: GameActions = this.actions.takeIf { status == GameStatus.HumanTurn || status == GameStatus.AwaitingChoice }
            ?: this.actions.nextTurn(),
    ): GameSession {
        require(this.status !is GameStatus.Finished) { "finished session cannot continue" }
        require(revision < Long.MAX_VALUE) { "revision overflows Long" }
        require(this.humanVictory == null || humanVictory == this.humanVictory) { "achieved victory cannot change" }
        require(!this.continuedAfterVictory || continuedAfterVictory) { "continuation cannot reset" }
        val nextHistory = checkedHistory(moves, actions)
        if (status is GameStatus.Finished && status.result is GameResult.HumanWon && activeStatus(nextHistory) == GameStatus.HumanTurn) {
            require(this.humanVictory != null) { "human-turn completion requires a previously achieved victory" }
        }
        return GameSession(sessionId, config, nextHistory, status, revision + 1, humanVictory,
            continuedAfterVictory, pendingChoice, completionReason, paidHint, hintSpend, actions)
    }

    companion object {
        fun newGame(sessionId: String, config: SessionConfig): GameSession =
            GameSession(sessionId, config, CitiesHistory.of(config.language, emptyList()), GameStatus.AppTurn)

        private fun activeStatus(history: CitiesHistory): GameStatus =
            if (history.nextPlayer == Player.App) GameStatus.AppTurn else GameStatus.HumanTurn

        private fun reasonFor(result: GameResult): CompletionReason = when (result) {
            is GameResult.HumanWon -> if (result.reason == HumanVictoryReason.AiNoMoves) CompletionReason.AiNoMoves else CompletionReason.ExplicitFinish
            is GameResult.AppWon -> CompletionReason.HumanSurrendered
            GameResult.Abandoned -> CompletionReason.Abandoned
        }
    }
}
