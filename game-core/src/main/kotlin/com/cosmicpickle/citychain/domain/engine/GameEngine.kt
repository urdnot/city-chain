package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import com.cosmicpickle.citychain.domain.ai.*
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.validation.*
import com.cosmicpickle.citychain.domain.scoring.PlayerScoreCalculator
import com.cosmicpickle.citychain.domain.language.GameLanguageProfile
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.language.battleEndings
import java.util.concurrent.CancellationException

/** One in-memory session owner. Sources are synchronous and must not retain callbacks. */
class GameEngine(
    private val targets: ScoreTargets,
    private val playerLookup: PlayerCitiesLookup,
    private val gameplayLookup: CityGameplayLookup,
    private val aiStore: AICitiesStore,
    private val random: RandomSource,
    private val rulesVersion: String,
    private val languageProfile: GameLanguageProfile = GameLanguageProfiles.production.require(playerLookup.language),
    private val actionRewards: ActionRewards? = null,
    private val survivalRules: SurvivalRules = SurvivalRules(),
    private val battleRules: BattleRules = BattleRules(),
) {
    private val monitor = Any()
    private var current: GameSession? = null
    private var executing = false
    private val applied = HashMap<String, EngineCommand>()
    private val resolver = CityNameResolver(playerLookup, languageProfile)
    private val validator = PlayerMoveValidator(resolver, rulesVersion)
    private val planner = AIMovePlanner(aiStore, random)
    private val battleEndings by lazy { languageProfile.battleEndings() }

    init { require(rulesVersion.isNotBlank()) }

    fun snapshot(): GameSession? = synchronized(monitor) { current }

    /** Installs accepted state into a fresh owner without executing a gameplay command. */
    fun restore(checkpoint: SessionCheckpoint): GameSession = synchronized(monitor) {
        check(current == null && !executing)
        checkConfiguration(checkpoint.config)
        val restored = checkpoint.materialize(playerLookup, validator)
        restored.history.moves.filter { it.player == Player.App }.forEach { planner.recordAppMove(it.gameLetter) }
        current = restored
        restored
    }

    fun startSession(header: CommandHeader, config: SessionConfig) = execute(EngineCommand.Start(header, config))
    fun submitHumanMove(header: CommandHeader, input: String) = execute(EngineCommand.Submit(header, input))
    fun confirmCandidate(header: CommandHeader, token: ChoiceToken, cityId: String) = execute(EngineCommand.Confirm(header, token, cityId))
    fun cancelChoice(header: CommandHeader, token: ChoiceToken) = execute(EngineCommand.CancelChoice(header, token))
    fun makeAiMove(header: CommandHeader) = execute(EngineCommand.MakeAiMove(header))
    fun continueAfterVictory(header: CommandHeader) = execute(EngineCommand.Continue(header))
    fun finishSession(header: CommandHeader) = execute(EngineCommand.Finish(header))
    fun surrenderHuman(header: CommandHeader) = execute(EngineCommand.Surrender(header))
    fun abandonSession(header: CommandHeader) = execute(EngineCommand.Abandon(header))

    fun execute(command: EngineCommand): EngineResult = synchronized(monitor) {
        if (executing) return@synchronized rejected(EngineRejection.Busy)
        val before = current
        val header = command.header
        if (before != null && header.sessionId != before.sessionId) return@synchronized rejected(EngineRejection.WrongSession)
        applied[header.commandId]?.let { original ->
            return@synchronized if (original == command) EngineResult.AlreadyApplied(requireNotNull(before))
            else rejected(EngineRejection.CommandIdConflict)
        }
        if (command is EngineCommand.Start) {
            if (before != null) return@synchronized rejected(EngineRejection.AlreadyStarted)
            if (header.expectedRevision != 0L) return@synchronized rejected(EngineRejection.StaleRevision)
        } else {
            if (before == null) return@synchronized rejected(EngineRejection.NotStarted)
            if (header.expectedRevision != before.revision) return@synchronized rejected(EngineRejection.StaleRevision)
            if (before.status is GameStatus.Finished) return@synchronized rejected(EngineRejection.WrongPhase)
        }
        executing = true
        try {
            val result = when (command) {
                is EngineCommand.Start -> start(command)
                is EngineCommand.RequestCityHint -> requestCityHint()
                is EngineCommand.RequestTextHint -> requestTextHint(command.input)
                is EngineCommand.SkipTurn -> playAction(GameAction.Skip)
                is EngineCommand.OfferLetters -> offerLetters()
                is EngineCommand.ChangeLetter -> playAction(GameAction.ChangeLetter, command.letter)
                is EngineCommand.UseJoker -> playAction(GameAction.Joker)
                is EngineCommand.LoseLife -> loseLife()
                is EngineCommand.Submit -> submit(command)
                is EngineCommand.Confirm -> confirm(command)
                is EngineCommand.CancelChoice -> cancelChoice(command)
                is EngineCommand.MakeAiMove -> makeAiMove()
                is EngineCommand.Continue -> continueAfterVictory()
                is EngineCommand.Finish -> finishSession()
                is EngineCommand.Surrender -> surrenderHuman()
                is EngineCommand.Abandon -> abandonSession()
            }
            if (result is EngineResult.Applied) {
                for (event in result.events) {
                    if (event is EngineEvent.MoveAccepted && event.move.player == Player.App) {
                        planner.recordAppMove(event.move.gameLetter)
                    }
                }
                applied[header.commandId] = command
                current = result.snapshot
            }
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: DataFailure) {
            EngineResult.Failed(current, failure.failure)
        } catch (failure: Exception) {
            EngineResult.Failed(current, EngineFailure.OperationFailed(command.javaClass.simpleName, failure))
        } finally {
            executing = false
        }
    }

    private fun rejected(reason: EngineRejection) = EngineResult.Rejected(current, reason)
    private class DataFailure(val failure: EngineFailure) : RuntimeException()
    private fun inconsistent(detail: String): Nothing = throw DataFailure(EngineFailure.CatalogInconsistent(detail))

    private fun checkConfiguration(config: SessionConfig) {
        if (languageProfile.language != config.language || languageProfile.rulesVersion != rulesVersion ||
            config.rulesVersion != rulesVersion || config.scoringVersion != PlayerScoreCalculator.VERSION ||
            playerLookup.language != config.language || gameplayLookup.language != config.language || aiStore.language != config.language ||
            playerLookup.catalogVersion != config.catalogVersion || gameplayLookup.catalogVersion != config.catalogVersion ||
            aiStore.catalogVersion != config.catalogVersion) {
            throw DataFailure(EngineFailure.IncompatibleConfiguration("Session and source language/versions must match supported rules/scoring"))
        }
    }

    private fun indicators(session: GameSession, cityId: String): CityGameplayData {
        val data = gameplayLookup.find(cityId) ?: inconsistent("Missing indicators for $cityId")
        if (data.cityId != cityId || data.language != session.config.language) inconsistent("Wrong indicators identity for $cityId")
        return data
    }

    private fun selectAiMove(session: GameSession, difficulty: Difficulty, mode: SelectionMode): Move? {
        val candidate = planner.chooseMove(difficulty, session.requiredFirstLetter, session.usedCityIds, mode) ?: return null
        val name = playerLookup.findName(candidate.cityId, candidate.canonicalName)
            ?: inconsistent("Missing canonical name for ${candidate.cityId}")
        val data = indicators(session, candidate.cityId)
        if (name.cityId != candidate.cityId || name.language != session.config.language || name.nameKind != CityNameKind.Canonical ||
            name.playedName != candidate.canonicalName || name.canonicalName != candidate.canonicalName ||
            candidate.data != data || candidate.cityId in session.usedCityIds ||
            (mode == SelectionMode.APP_MOVE && candidate.lastLetter != name.lastSymbol.letter) ||
            data.difficulty > DifficultyProfile.forDifficulty(difficulty).maxCityDifficulty ||
            (session.requiredFirstLetter != null && session.requiredFirstLetter != name.firstSymbol.letter)) {
            inconsistent("Invalid selected AI candidate ${candidate.cityId}")
        }
        return Move(Player.App, name.city, session.config.language, name.lastSymbol.letter, name.lastSymbol.range)
    }

    private fun start(command: EngineCommand.Start): EngineResult.Applied {
        checkConfiguration(command.config)
        val battle = if (command.config.battle) battleRules.start(battleEndings, random) else null
        val initial = GameSession.newGame(command.header.sessionId, command.config, survivalRules, battle,
            command.resources, actionRewards)
        val move = selectAiMove(initial, initial.effectiveAiDifficulty, SelectionMode.APP_MOVE)
            ?: throw DataFailure(EngineFailure.InitialCatalogEmpty)
        return EngineResult.Applied(initial.transition(GameStatus.HumanTurn, listOf(move)), listOf(EngineEvent.MoveAccepted(move)))
    }

    private fun requestCityHint(): EngineResult {
        val session = requireNotNull(current)
        if (session.status != GameStatus.HumanTurn && session.status != GameStatus.AwaitingChoice)
            return rejected(EngineRejection.WrongPhase)
        checkConfiguration(session.config)
        val cached = session.paidHint
        if (cached != null) {
            val name = playerLookup.findName(cached.cityId, cached.name)
                ?: inconsistent("Missing purchased hint name for ${cached.cityId}")
            if (name.firstSymbol.letter != session.requiredFirstLetter) return rejected(EngineRejection.WrongPhase)
            val next = if (session.pendingChoice == null) session else session.transition(GameStatus.HumanTurn)
            return EngineResult.Applied(next, emptyList())
        }
        val levels = Difficulty.entries
        val first = (session.effectiveAiDifficulty.ordinal + 1).coerceAtMost(levels.lastIndex)
        for (index in first..levels.lastIndex) {
            val move = selectAiMove(session, levels[index], SelectionMode.HINT) ?: continue
            val debit = minOf(session.config.hintCostPoints.toLong(), session.humanScore)
            return EngineResult.Applied(session.transition(GameStatus.HumanTurn,
                hintSpend = session.hintSpend + debit, paidHint = PaidCityHint(move.cityId, move.canonicalName)), emptyList())
        }
        return EngineResult.Applied(session, emptyList())
    }

    private fun submit(command: EngineCommand.Submit): EngineResult {
        val session = requireNotNull(current)
        if (session.status != GameStatus.HumanTurn) return rejected(EngineRejection.WrongPhase)
        checkConfiguration(session.config)
        return when (val result = validator.validate(command.input, ValidationContext(session, session.revision), command.exactOnly)) {
            is ValidationResult.AcceptedCandidate -> acceptHuman(session, result.candidate, command.multiplier)
            is ValidationResult.Rejected -> rejected(EngineRejection.InvalidMove(result.reason))
            is ValidationResult.Suggestions -> openChoice(session, result.pending)
            is ValidationResult.Ambiguous -> openChoice(session, result.pending)
        }
    }

    private fun acceptHuman(session: GameSession, candidate: ValidatedCandidate, multiplier: Int): EngineResult.Applied {
        require(multiplier > 0)
        val data = indicators(session, candidate.cityId)
        val usedHint = candidate.cityId == session.paidHint?.cityId
        val ordinaryPoints = if (usedHint) 0 else
            Math.multiplyExact(PlayerScoreCalculator.calculatePoints(data.familiarityRank), multiplier.toLong())
        val doubled = ordinaryPoints > 0 && session.continuedAfterVictory &&
            session.humanVictory == HumanVictoryReason.OpponentHealthDepleted &&
            session.battle?.attackEndings?.contains(candidate.nextLetter) == true
        val move = Move(Player.Human, candidate.city, session.config.language, candidate.nextLetter, candidate.letterRange,
            if (doubled) Math.multiplyExact(ordinaryPoints, 2L) else ordinaryPoints,
            candidate.playedName, usedCityHint = usedHint, battleDoubled = doubled)
        val actions = actionRewards?.afterMove(session.actions, move) ?: session.actions
        val battle = session.battle?.afterMove(move, battleEndings, random)
        val moves = session.history.moves + move
        val accepted = listOf(EngineEvent.MoveAccepted(move))
        if (battle?.health == 0 && session.humanVictory == null) {
            val victory = HumanVictoryReason.OpponentHealthDepleted
            val next = session.transition(GameStatus.AwaitingFinishOrContinue, moves,
                humanVictory = victory,
                actions = actions.nextTurn(), battle = battle)
            return EngineResult.Applied(next, accepted + EngineEvent.HumanVictoryAchieved(victory))
        }
        val next = session.transition(GameStatus.AppTurn, moves, actions = actions.nextTurn(), battle = battle)
        return EngineResult.Applied(next, accepted)
    }

    private fun GameSession.canUse(action: GameAction): Boolean =
        actionRewards != null && status == GameStatus.HumanTurn && actions.stock[action] > 0 &&
            (!actions.jokerActive || action == GameAction.TextHint)

    private fun requestTextHint(input: String): EngineResult {
        val session = requireNotNull(current)
        if (!session.canUse(GameAction.TextHint)) return rejected(EngineRejection.WrongPhase)
        val candidates = (resolver.suggest(input, session.playerRequiredLetter) as? NameResolution.Fuzzy)?.candidates.orEmpty()
        val candidate = candidates.maxByOrNull { indicators(session, it.name.cityId).familiarityRank }
        val actions = session.actions
        val updated = if (candidate == null) actions.copy(textHint = null) else actions.copy(
            stock = actions.stock.spend(GameAction.TextHint),
            textHint = TextCityHint(candidate.name.cityId, candidate.name.playedName, input),
        )
        return EngineResult.Applied(session.transition(GameStatus.HumanTurn, actions = updated), emptyList())
    }

    private fun offerLetters(): EngineResult {
        val session = requireNotNull(current)
        if (!session.canUse(GameAction.ChangeLetter)) return rejected(EngineRejection.WrongPhase)
        if (session.actions.letters.isNotEmpty()) return EngineResult.Applied(session, emptyList())
        val pool = languageProfile.playableEndings().filter { it != session.requiredFirstLetter }.toMutableList()
        val letters = List(3) { pool.removeAt((random.nextDouble() * pool.size).toInt().coerceIn(pool.indices)) }
        val next = session.transition(GameStatus.HumanTurn, actions = session.actions.copy(letters = letters))
        return EngineResult.Applied(next, emptyList())
    }

    private fun playAction(action: GameAction, letter: Char? = null): EngineResult {
        val session = requireNotNull(current)
        if (!session.canUse(action)) return rejected(EngineRejection.WrongPhase)
        val currentLetter = session.requiredFirstLetter ?: return rejected(EngineRejection.WrongPhase)
        if (action == GameAction.ChangeLetter && letter !in session.actions.letters) return rejected(EngineRejection.StaleChoice)
        val actions = session.actions.copy(
            stock = session.actions.stock.spend(action),
            history = session.actions.history + PlayedAction(action, session.history.moves.size, currentLetter, letter),
            letters = emptyList(),
            jokerActive = action == GameAction.Joker,
            textHint = null,
        )
        val phase = if (action == GameAction.Skip) GameStatus.AppTurn else GameStatus.HumanTurn
        val hint = session.paidHint.takeUnless { action == GameAction.Skip }
        val battle = if (action == GameAction.Skip) session.battle?.afterSkip(battleEndings, random) else session.battle
        return EngineResult.Applied(session.transition(phase, actions = actions, paidHint = hint, battle = battle), emptyList())
    }

    private fun openChoice(session: GameSession, pending: PendingSelection): EngineResult.Applied {
        val choice = GameChoice(ChoiceToken(session.sessionId, Math.addExact(session.revision, 1)), pending)
        return EngineResult.Applied(session.transition(GameStatus.AwaitingChoice, pendingChoice = choice),
            listOf(EngineEvent.ChoiceRequested(choice)))
    }

    private fun loseLife(): EngineResult {
        val session = requireNotNull(current)
        val survival = session.survival ?: return rejected(EngineRejection.WrongPhase)
        if (session.status != GameStatus.HumanTurn && session.status != GameStatus.AwaitingChoice || survival.lives == 0)
            return rejected(EngineRejection.WrongPhase)
        val letter = session.requiredFirstLetter ?: return rejected(EngineRejection.WrongPhase)
        val nextLives = survival.loseLife()
        val actions = session.actions.copy(
            history = session.actions.history + PlayedAction(GameAction.Joker, session.history.moves.size, letter,
                origin = HistoryActionOrigin.LifeLost),
            letters = emptyList(), textHint = null, jokerActive = nextLives.lives > 0,
        )
        val next = if (nextLives.lives == 0) {
            session.transition(GameStatus.Finished(GameResult.AppWon(HumanDefeatReason.LivesExhausted)),
                completionReason = CompletionReason.LivesExhausted, paidHint = null, actions = actions, survival = nextLives,
                battle = session.battle?.resetSeries())
        } else session.transition(GameStatus.HumanTurn, paidHint = null, actions = actions, survival = nextLives,
            battle = session.battle?.resetSeries())
        return if (nextLives.lives == 0) terminal(next) else EngineResult.Applied(next, emptyList())
    }

    private fun confirm(command: EngineCommand.Confirm): EngineResult {
        val session = requireNotNull(current)
        if (session.status != GameStatus.AwaitingChoice) return rejected(EngineRejection.WrongPhase)
        val choice = requireNotNull(session.pendingChoice)
        if (choice.token != command.token || !session.sameAcceptedContext(choice.selection.context.session)) {
            return rejected(EngineRejection.StaleChoice)
        }
        checkConfiguration(session.config)
        // Opening the choice changed only phase/revision, not accepted gameplay data.
        return when (val result = validator.confirm(choice.selection, command.cityId, choice.selection.context)) {
            is ValidationResult.AcceptedCandidate -> acceptHuman(session, result.candidate, command.multiplier)
            is ValidationResult.Rejected -> rejected(EngineRejection.InvalidMove(result.reason))
            else -> error("Confirmation must resolve or reject the chosen candidate")
        }
    }

    private fun cancelChoice(command: EngineCommand.CancelChoice): EngineResult {
        val session = requireNotNull(current)
        if (session.status != GameStatus.AwaitingChoice) return rejected(EngineRejection.WrongPhase)
        if (session.pendingChoice!!.token != command.token) return rejected(EngineRejection.StaleChoice)
        return EngineResult.Applied(session.transition(GameStatus.HumanTurn), listOf(EngineEvent.ChoiceCancelled))
    }

    private fun makeAiMove(): EngineResult {
        val session = requireNotNull(current)
        if (session.status != GameStatus.AppTurn) return rejected(EngineRejection.WrongPhase)
        checkConfiguration(session.config)
        if (!session.config.battle && session.humanVictory == null && session.humanScore >= targets.targetFor(session.config.difficulty)) {
            val next = session.transition(GameStatus.AwaitingFinishOrContinue, humanVictory = HumanVictoryReason.ScoreTargetReached)
            return EngineResult.Applied(next, listOf(EngineEvent.HumanVictoryAchieved(HumanVictoryReason.ScoreTargetReached)))
        }
        return aiReply(session)
    }

    private fun aiReply(session: GameSession, continued: Boolean = session.continuedAfterVictory): EngineResult.Applied {
        val first = if (continued) Difficulty.Hard else session.config.difficulty
        for (index in first.ordinal..Difficulty.Hard.ordinal) {
            val move = selectAiMove(session, Difficulty.entries[index], SelectionMode.APP_MOVE) ?: continue
            val next = session.transition(GameStatus.HumanTurn, session.history.moves + move, continuedAfterVictory = continued)
            return EngineResult.Applied(next, listOf(EngineEvent.MoveAccepted(move)))
        }
        val victory = session.humanVictory ?: HumanVictoryReason.AiNoMoves
        val next = session.transition(GameStatus.Finished(GameResult.HumanWon(victory)), humanVictory = victory,
            continuedAfterVictory = continued, completionReason = CompletionReason.AiNoMoves)
        val events = if (session.humanVictory == null) listOf(EngineEvent.HumanVictoryAchieved(victory)) else emptyList()
        return terminal(next, events)
    }

    private fun terminal(session: GameSession, events: List<EngineEvent> = emptyList()): EngineResult.Applied {
        val final = requireNotNull(session.result)
        val reason = requireNotNull(session.completionReason)
        val event = if (reason == CompletionReason.Abandoned) EngineEvent.SessionAbandoned(final, session.humanScore)
        else EngineEvent.SessionFinished(final, session.humanScore, reason)
        return EngineResult.Applied(session, events + event)
    }

    private fun continueAfterVictory(): EngineResult {
        val session = requireNotNull(current)
        if (session.status != GameStatus.AwaitingFinishOrContinue) return rejected(EngineRejection.WrongPhase)
        checkConfiguration(session.config)
        return aiReply(session, continued = true)
    }

    private fun finishSession(): EngineResult {
        val session = requireNotNull(current)
        val victory = session.humanVictory ?: return rejected(EngineRejection.WrongPhase)
        return terminal(session.transition(GameStatus.Finished(GameResult.HumanWon(victory)),
            completionReason = CompletionReason.ExplicitFinish))
    }

    private fun surrenderHuman(): EngineResult {
        val session = requireNotNull(current)
        if (session.humanVictory != null) return finishSession()
        if (session.status != GameStatus.HumanTurn && session.status != GameStatus.AwaitingChoice) return rejected(EngineRejection.WrongPhase)
        return terminal(session.transition(GameStatus.Finished(GameResult.AppWon()), completionReason = CompletionReason.HumanSurrendered))
    }

    private fun abandonSession(): EngineResult {
        val session = requireNotNull(current)
        val result = session.humanVictory?.let(GameResult::HumanWon) ?: GameResult.Abandoned
        return terminal(session.transition(GameStatus.Finished(result), completionReason = CompletionReason.Abandoned))
    }
}
