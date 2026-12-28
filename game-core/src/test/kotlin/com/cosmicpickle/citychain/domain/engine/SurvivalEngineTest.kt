package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import org.junit.Assert.*
import org.junit.Test

class SurvivalEngineTest {
    @Test fun startingLifeRewardsIncreaseSlotsWithoutChangingTheClock() {
        for (lives in listOf(3, 4, 5, 6)) {
            val f = EngineFixture(actionRewards = ActionRewards())
            val command = EngineCommand.Start(f.header(), f.config.copy(difficulty = Difficulty.Medium),
                StartingResources(lives = lives))
            val start = (f.engine.execute(command) as EngineResult.Applied).snapshot
            val slots = lives.coerceAtMost(5)
            assertEquals(SurvivalState(slots, slots, 5), start.survival)
            assertEquals(25, com.cosmicpickle.citychain.domain.scoring.ScoreBooster(survival = start.survival != null).seconds(0))
            repeat(slots) { f.engine.execute(EngineCommand.LoseLife(f.header())) }
            assertEquals(SurvivalState(0, slots, 5), f.engine.snapshot()!!.survival)
            assertEquals(CompletionReason.LivesExhausted, f.engine.snapshot()!!.completionReason)
        }
    }

    @Test fun threeTimeoutsApplyOnceAndDoNotCountAsMoves() {
        val f = EngineFixture(actionRewards = ActionRewards())
        f.start(f.config.copy(difficulty = Difficulty.Medium))
        val start = f.engine.snapshot()!!
        assertEquals(3, start.survival!!.lives)
        val command = EngineCommand.LoseLife(f.header())
        val first = (f.engine.execute(command) as EngineResult.Applied).snapshot
        assertEquals(2, first.survival!!.lives)
        assertNull(first.playerRequiredLetter)
        assertEquals(start.actions.stock, first.actions.stock)
        assertSame(first, (f.engine.execute(command) as EngineResult.AlreadyApplied).snapshot)
        assertEquals(HistoryActionOrigin.LifeLost, first.actions.history.single().origin)
        assertEquals(start.history.moves, first.history.moves)
        assertTrue(f.engine.execute(EngineCommand.SkipTurn(f.header())) is EngineResult.Rejected)
        val second = (f.engine.execute(EngineCommand.LoseLife(f.header())) as EngineResult.Applied).snapshot
        assertEquals(1, second.survival!!.lives)
        val last = (f.engine.execute(EngineCommand.LoseLife(f.header())) as EngineResult.Applied).snapshot
        assertEquals(0, last.survival!!.lives)
        assertEquals(CompletionReason.LivesExhausted, last.completionReason)
        assertEquals(GameResult.AppWon(HumanDefeatReason.LivesExhausted), last.result)
        assertEquals(3, last.actions.history.size)
        assertNull(last.completedChainLength)
        assertTrue(f.aiMove() is EngineResult.Rejected)
    }

    @Test fun timeoutAllowsNewCityButDoesNotSpendJoker() {
        val f = EngineFixture(actionRewards = ActionRewards())
        f.start(f.config.copy(difficulty = Difficulty.Medium))
        val initial = f.engine.snapshot()!!
        f.engine.execute(EngineCommand.LoseLife(f.header()))
        val repeated = f.submit(initial.history.moves.single().playedName) as EngineResult.Rejected
        assertEquals(EngineRejection.InvalidMove(RejectionReason.CityAlreadyUsed(initial.history.moves.single().cityId)), repeated.reason)
        val name = f.entries.first { it.cityId !in initial.usedCityIds }.canonicalName
        val accepted = (f.submit(name) as EngineResult.Applied).snapshot
        assertTrue(accepted.humanScore > 0)
        assertFalse(accepted.actions.jokerActive)
        assertEquals(2, accepted.survival!!.lives)
        assertTrue(f.engine.execute(EngineCommand.LoseLife(f.header())) is EngineResult.Rejected)
    }

    @Test fun easyHasNoTimeoutCommand() {
        val f = EngineFixture()
        f.start()
        assertNull(f.engine.snapshot()!!.survival)
        assertTrue(f.engine.execute(EngineCommand.LoseLife(f.header())) is EngineResult.Rejected)
    }

    @Test fun timeoutClearsHintsWhileAnExistingJokerRemainsSpentOnce() {
        val source = EngineFixture()
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Medium)) as EngineResult.Applied).snapshot
        val f = EngineFixture(actionRewards = ActionRewards())
        f.engine.restore(SessionCheckpoint.from(opening).copy(actions = GameActions(
            stock = ActionStock(skip = 1, textHint = 1, changeLetter = 1, joker = 1))))
        f.engine.execute(EngineCommand.OfferLetters(f.header()))
        val joker = (f.engine.execute(EngineCommand.UseJoker(f.header())) as EngineResult.Applied).snapshot
        assertTrue(joker.actions.jokerActive)
        val hinted = (f.engine.execute(EngineCommand.RequestTextHint(f.header(), "Моска")) as EngineResult.Applied).snapshot
        assertNotNull(hinted.actions.textHint)
        val lost = (f.engine.execute(EngineCommand.LoseLife(f.header())) as EngineResult.Applied).snapshot
        assertEquals(hinted.actions.stock, lost.actions.stock)
        assertNull(lost.actions.textHint)
        assertTrue(lost.actions.letters.isEmpty())
        assertTrue(lost.actions.jokerActive)
        assertNull(lost.playerRequiredLetter)
        assertEquals(listOf(HistoryActionOrigin.Resource, HistoryActionOrigin.LifeLost), lost.actions.history.map { it.origin })
        assertTrue(f.engine.execute(EngineCommand.OfferLetters(f.header())) is EngineResult.Rejected)
        assertTrue(f.engine.execute(EngineCommand.UseJoker(f.header())) is EngineResult.Rejected)
    }

    @Test fun configuredSurvivalTargetUsesNetBalanceAndKeepsBothDecisions() {
        val source = thresholdFixture(Difficulty.Medium, 7)
        val pending = SessionCheckpoint.from(source.engine.snapshot()!!)
        val targets = com.cosmicpickle.citychain.domain.scoring.ScoreTargets(3000, 4000, 5000)
        for (balance in 3999L..4001L) {
            val game = EngineFixture(source.entries, targets = targets)
            game.engine.restore(pending.copy(hintSpend = 4200 - balance))
            val checked = (game.aiMove() as EngineResult.Applied).snapshot
            assertEquals(balance, checked.humanScore)
            assertEquals(if (balance < 4000) GameStatus.HumanTurn else GameStatus.AwaitingFinishOrContinue, checked.status)
            if (balance == 4000L) {
                val finished = game.engine.execute(EngineCommand.Finish(game.header())) as EngineResult.Applied
                assertEquals(CompletionReason.ExplicitFinish, finished.snapshot.completionReason)
            } else if (balance == 4001L) {
                val continued = game.engine.execute(EngineCommand.Continue(game.header())) as EngineResult.Applied
                assertEquals(Difficulty.Hard, continued.snapshot.effectiveAiDifficulty)
                assertTrue(continued.snapshot.continuedAfterVictory)
            }
        }
    }

    @Test fun defeatAfterLevelVictoryRetainsAchievedGoal() {
        val f = thresholdFixture(Difficulty.Medium, 9,
            targets = com.cosmicpickle.citychain.domain.scoring.ScoreTargets(3000, 5000, 16500))
        val victory = (f.aiMove() as EngineResult.Applied).snapshot
        assertEquals(GameStatus.AwaitingFinishOrContinue, victory.status)
        f.overrideCandidates = listOf(f.entries.single { it.cityId == "human-9" })
        val continued = (f.engine.execute(EngineCommand.Continue(f.header())) as EngineResult.Applied).snapshot
        assertEquals(Difficulty.Hard, continued.effectiveAiDifficulty)
        assertEquals(3, continued.survival!!.lives)
        repeat(3) { f.engine.execute(EngineCommand.LoseLife(f.header())) as EngineResult.Applied }
        val defeat = f.engine.snapshot()!!
        assertEquals(GameResult.AppWon(HumanDefeatReason.LivesExhausted), defeat.result)
        assertEquals(HumanVictoryReason.ScoreTargetReached, defeat.humanVictory)
        assertEquals(continued.humanScore, defeat.humanScore)
        assertEquals(continued.history.moves, defeat.history.moves)
    }
}
