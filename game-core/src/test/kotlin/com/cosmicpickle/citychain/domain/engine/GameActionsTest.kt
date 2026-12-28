package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.catalog.AICandidate
import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.catalog.testCity
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import org.junit.Assert.*
import org.junit.Test

class GameActionsTest {
    private val entries = listOf(
        rankedCity("moscow", "Москва", 1, 0.9),
        rankedCity("athens", "Афины", 1, 0.5),
        rankedCity("anapa", "Анапа", 1, 0.5),
        rankedCity("ny", "Нью-Йорк", 1, 0.7),
    )

    private fun started(stock: ActionStock, entries: List<AICandidate> = this.entries): EngineFixture {
        val source = EngineFixture(entries).apply { overrideCandidates = entries.take(1) }
        val opening = (source.start() as EngineResult.Applied).snapshot
        val fixture = EngineFixture(entries, actionRewards = ActionRewards())
        fixture.engine.restore(SessionCheckpoint.from(opening).copy(actions = GameActions(stock = stock)))
        return fixture
    }

    @Test fun openingStockIsIndependentOfScoreAnswersAndPaidHints() {
        val rules = ActionRewards()
        val stock = ActionStock(1, 1, 1, 1)
        val f = EngineFixture(entries, actionRewards = rules)
        val start = EngineCommand.Start(f.header(), f.config, StartingResources(stock, 5))
        val session = (f.engine.execute(start) as EngineResult.Applied).snapshot
        assertNull(session.survival)
        assertEquals(0L, session.humanScore)
        assertNull(session.paidHint)
        assertEquals(GameActions(stock), session.actions)
        assertEquals(ActionStock(5, 5, 3, 1), rules.capped(ActionStock(6, 6, 6, 6)))
        val move = Move(Player.Human, entries[1].testCity(), GameLanguage.Russian, 'н', LetterRange(3, 4), points = 1000)
        var actions = session.actions
        assertEquals(actions, rules.afterMove(actions, move.copy(usedCityHint = true, points = 0)))
        repeat(4) { actions = rules.afterMove(actions, move) }
        assertEquals(1, actions.stock.textHint)
        val spent = actions.copy(stock = actions.stock.spend(GameAction.Joker))
        val full = rules.afterMove(actions, move)
        assertEquals(2, full.stock.textHint)
        assertEquals(1, full.stock.joker)
        assertEquals(1, rules.afterMove(spent, move).stock.joker)
        val after = full.copy(stock = full.stock.spend(GameAction.Joker))
        assertEquals(0, rules.afterMove(after, move).stock.joker)
    }

    @Test fun awardsCrossedThresholdsOnceAndDiscardsOverflow() {
        val rules = ActionRewards()
        val city = entries[1].testCity()
        val move = Move(Player.Human, city, GameLanguage.Russian, 'н', LetterRange(3, 4), points = 6500)
        val awarded = rules.afterMove(GameActions(answers = 4), move)
        assertEquals(ActionStock(skip = 5, textHint = 1, changeLetter = 2, joker = 1), awarded.stock)
        val spent = awarded.copy(stock = awarded.stock.spend(GameAction.Skip))
        assertEquals(4, rules.afterMove(spent, move.copy(points = 100)).stock.skip)
        assertEquals(spent, rules.afterMove(spent, move.copy(points = 0, usedCityHint = true)))

        val fixture = started(ActionStock())
        val command = EngineCommand.Submit(fixture.header(), "Афины", multiplier = 25, exactOnly = true)
        val snapshot = (fixture.engine.execute(command) as EngineResult.Applied).snapshot
        assertEquals(1, snapshot.actions.stock.skip)
        assertSame(snapshot, (fixture.engine.execute(command) as EngineResult.AlreadyApplied).snapshot)
    }

    @Test fun skipRestoresPendingAiAndAllowsConsecutiveAppCities() {
        val first = started(ActionStock(skip = 1))
        val skip = EngineCommand.SkipTurn(first.header())
        val pending = (first.engine.execute(skip) as EngineResult.Applied).snapshot
        assertEquals(GameStatus.AppTurn, pending.status)
        assertEquals(1, pending.history.moves.size)
        assertEquals(0L, pending.humanScore)
        assertEquals(0, pending.actions.stock.skip)
        val resumed = EngineFixture(entries, actionRewards = ActionRewards())
        resumed.engine.restore(SessionCheckpoint.from(pending))
        val next = (resumed.aiMove() as EngineResult.Applied).snapshot
        assertEquals(GameStatus.HumanTurn, next.status)
        assertEquals(listOf(Player.App, Player.App), next.history.moves.map { it.player })
        assertEquals(0, next.humanCorrectMoves)

        val exhausted = started(ActionStock(skip = 1), entries.take(1))
        exhausted.engine.execute(EngineCommand.SkipTurn(exhausted.header()))
        assertEquals(CompletionReason.AiNoMoves, (exhausted.aiMove() as EngineResult.Applied).snapshot.completionReason)
    }

    @Test fun letterOffersAreStableAndJokerOnlyRelaxesTheLetter() {
        for (profile in listOf(GameLanguageProfiles.russian, GameLanguageProfiles.english, GameLanguageProfiles.ukrainian)) {
            assertTrue(profile.playableEndings().size >= 4)
        }
        val fixture = started(ActionStock(skip = 1, textHint = 1, changeLetter = 1, joker = 1))
        val first = (fixture.engine.execute(EngineCommand.OfferLetters(fixture.header())) as EngineResult.Applied).snapshot
        val offered = first.actions.letters
        assertEquals(3, offered.distinct().size)
        assertTrue(offered.none { it in "аъьый" })
        val reopened = (fixture.engine.execute(EngineCommand.OfferLetters(fixture.header())) as EngineResult.Applied).snapshot
        assertSame(first, reopened)
        val changed = (fixture.engine.execute(EngineCommand.ChangeLetter(fixture.header(), offered.first())) as EngineResult.Applied).snapshot
        assertEquals(offered.first(), changed.requiredFirstLetter)
        assertEquals(0, changed.actions.stock.changeLetter)
        val joker = (fixture.engine.execute(EngineCommand.UseJoker(fixture.header())) as EngineResult.Applied).snapshot
        assertNull(joker.playerRequiredLetter)
        assertEquals(0, joker.actions.stock.joker)
        assertEquals(2, joker.actions.history.size)
        assertTrue(fixture.engine.execute(EngineCommand.SkipTurn(fixture.header())) is EngineResult.Rejected)
        val repeat = fixture.engine.execute(EngineCommand.Submit(fixture.header(), "Москва", exactOnly = true)) as EngineResult.Rejected
        assertEquals(EngineRejection.InvalidMove(RejectionReason.CityAlreadyUsed("moscow")), repeat.reason)
        assertTrue(repeat.snapshot!!.actions.jokerActive)
        val correction = (fixture.engine.execute(EngineCommand.RequestTextHint(fixture.header(), "Моска"))
            as EngineResult.Applied).snapshot
        assertEquals("moscow", correction.actions.textHint?.cityId)
        val accepted = (fixture.engine.execute(EngineCommand.Submit(fixture.header(), "Нью-Йорк", exactOnly = true)) as EngineResult.Applied).snapshot
        assertTrue(accepted.humanScore > 0)
        assertEquals('к', accepted.requiredFirstLetter)
        assertFalse(accepted.actions.jokerActive)
    }

    @Test fun exactSubmissionAndPaidTextSearchHaveIndependentEntryPoints() {
        val fixture = started(ActionStock(textHint = 2))
        val invalid = fixture.engine.execute(EngineCommand.Submit(fixture.header(), "Афини", exactOnly = true))
        assertTrue(invalid is EngineResult.Rejected)
        assertEquals(0, fixture.fuzzyCalls)
        val request = EngineCommand.RequestTextHint(fixture.header(), "Афини")
        val hint = (fixture.engine.execute(request) as EngineResult.Applied).snapshot
        assertEquals("Афины", hint.actions.textHint?.name)
        assertEquals(1, fixture.fuzzyCalls)
        assertEquals(1, hint.actions.stock.textHint)
        assertEquals(0L, hint.humanScore)
        assertEquals(1, hint.history.moves.size)
        assertSame(hint, (fixture.engine.execute(request) as EngineResult.AlreadyApplied).snapshot)
        val empty = (fixture.engine.execute(EngineCommand.RequestTextHint(fixture.header(), "а")) as EngineResult.Applied).snapshot
        assertNull(empty.actions.textHint)
        assertEquals(1, empty.actions.stock.textHint)
    }
}
