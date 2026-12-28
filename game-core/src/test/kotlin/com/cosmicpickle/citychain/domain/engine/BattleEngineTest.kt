package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.language.UnsupportedGameLanguage
import com.cosmicpickle.citychain.domain.language.battleEndings
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import org.junit.Assert.*
import org.junit.Test

class BattleEngineTest {
    @Test fun additionalPlayerLivesLeaveOpponentAndAttackLettersUnchanged() {
        var opponent: BattleState? = null
        for (lives in 3..5) {
            val f = EngineFixture(actionRewards = ActionRewards())
            val command = EngineCommand.Start(f.header(), f.config.copy(difficulty = Difficulty.Hard, battle = true),
                StartingResources(lives = lives))
            val start = (f.engine.execute(command) as EngineResult.Applied).snapshot
            if (opponent == null) opponent = requireNotNull(start.battle)
            assertEquals(opponent, start.battle)
            assertEquals(SurvivalState(lives, lives, 5), start.survival)
            repeat(lives) { f.engine.execute(EngineCommand.LoseLife(f.header())) }
            assertEquals(CompletionReason.LivesExhausted, f.engine.snapshot()!!.completionReason)
        }
    }

    private val pool = GameLanguageProfiles.russian.battleEndings()
    private val random = RandomSource { 0.0 }

    @Test fun battlePoolsMatchCanonicalCatalogRankingsAndPlayableEndings() {
        val profiles = mapOf(
            GameLanguageProfiles.english to "aneiorsgudyl",
            GameLanguageProfiles.russian to "аниоесрлктду",
            GameLanguageProfiles.ukrainian to "аноіскерлтду",
        )
        for ((profile, expected) in profiles) {
            val endings = profile.battleEndings()
            assertEquals(expected.toList(), endings)
            assertEquals(12, endings.toSet().size)
            assertTrue(profile.playableEndings().containsAll(endings))
        }
        val unsupported = GameLanguageProfiles.english.copy(language = GameLanguage.Spanish)
        assertThrows(UnsupportedGameLanguage::class.java) { unsupported.battleEndings() }
    }

    @Test fun fixedBattleHealthAndDistinctEndingsAcrossLanguages() {
        for (profile in listOf(GameLanguageProfiles.russian, GameLanguageProfiles.english, GameLanguageProfiles.ukrainian)) {
            val endings = profile.battleEndings()
            for (count in 2..4) for (value in listOf(0.0, Math.nextDown(1.0))) {
                val rules = BattleRules(minShields = count, maxShields = count)
                val state = rules.start(endings, RandomSource { value })
                assertEquals(count, state.shields.size)
                assertEquals(5000, state.maximumHealth)
                assertEquals(count * 1000, state.floor)
                assertEquals(state.maximumHealth, state.health)
                assertEquals(2, state.attackEndings.distinct().size)
                assertTrue(endings.containsAll(state.attackEndings))
                assertTrue(state.shields.filterIsInstance<BattleShield.Ending>().all { it.letter in endings.take(8) })
                state.validateLanguage(profile.language)
            }
        }
        assertEquals(listOf(2, 3, 4), listOf(0.0, .5, Math.nextDown(1.0)).map { draw ->
            BattleRules().start(pool, RandomSource { draw }).shields.size
        })
        assertThrows(IllegalArgumentException::class.java) { BattleRules(maxShields = 5) }
        assertThrows(IllegalArgumentException::class.java) { BattleRules(initialHealth = 4000) }
        assertThrows(IllegalArgumentException::class.java) { BattleRules(shieldValue = 0) }
        assertThrows(IllegalArgumentException::class.java) { BattleRules(shieldValue = Int.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { SessionConfig(GameLanguage.Russian, Difficulty.Easy, "r", "c", battle = true) }
        assertEquals(BattleShield.Length(7, 2), BattleRules().start(pool, RandomSource { .4 }).shields.first())
        assertEquals(BattleShield.Length(13, 1), BattleRules().start(pool, RandomSource { .6 }).shields.first())
    }

    @Test fun everyShieldEndingCanBeDrawnFromTheEightMostFrequent() {
        val profiles = mapOf(
            GameLanguageProfiles.english to "aneiorsg",
            GameLanguageProfiles.russian to "аниоесрл",
            GameLanguageProfiles.ukrainian to "аноіскер",
        )
        val rules = BattleRules(minShields = 1, maxShields = 1)
        for ((profile, expected) in profiles) {
            val endings = profile.battleEndings()
            val drawn = expected.indices.map { index ->
                val choice = (index + 0.5) / expected.length
                val draws = ArrayDeque(listOf(0.0, 0.0, choice, 0.0, 0.0))
                val battle = rules.start(endings, RandomSource { draws.removeFirst() })
                (battle.activeShield as BattleShield.Ending).letter
            }
            assertEquals(expected.toList(), drawn)
        }
    }

    @Test fun everyAttackEndingCanBeDrawnFromTheTwelveMostFrequent() {
        for (profile in listOf(GameLanguageProfiles.russian, GameLanguageProfiles.english, GameLanguageProfiles.ukrainian)) {
            val endings = profile.battleEndings()
            endings.forEachIndexed { index, expected ->
                val choice = (index + 0.5) / endings.size
                val draws = ArrayDeque(listOf(0.0, 0.0, 0.0, choice, 0.0))
                val battle = BattleRules(minShields = 1, maxShields = 1).start(endings, RandomSource { draws.removeFirst() })
                assertEquals(expected, battle.attackEndings.first())
                assertEquals(2, battle.attackEndings.distinct().size)
                assertTrue(draws.isEmpty())
                for (removed in 0..4) {
                    val shields = List(4) { BattleShield.Country() }
                    val state = BattleState(16500, 16500, shields, removed, 0, null, endings.take(minOf(5, 2 + removed)))
                    val refreshed = state.afterSkip(endings, RandomSource { choice })
                    assertEquals(expected, refreshed.attackEndings.first())
                    assertEquals(minOf(5, 2 + removed), refreshed.attackEndings.distinct().size)
                    assertTrue(endings.containsAll(refreshed.attackEndings))
                    val afterMove = state.afterMove(move("Москва", 'а'), endings, RandomSource { choice })
                    assertEquals(refreshed.attackEndings, afterMove.attackEndings)
                }
            }
        }
    }

    private fun move(name: String, letter: Char, country: String? = "PL", hinted: Boolean = false, points: Long = 600): Move =
        Move(Player.Human, City(name, mapOf(GameLanguage.Russian to CityNames(name)), country), GameLanguage.Russian,
            letter, LetterRange(name.lastIndex, name.length), if (hinted) 0 else points, usedCityHint = hinted)

    @Test fun shieldSeriesAndDamageUseTheSameAcceptedMove() {
        var battle = BattleState(16500, 4500, listOf(BattleShield.Ending('а'), BattleShield.Length(7, 2), BattleShield.Country()),
            0, 0, null, listOf('а', 'б'))
        battle = battle.afterMove(move("Москва", 'а'), pool, random)
        assertEquals(4500, battle.health)
        assertEquals(1, battle.progress)
        battle = battle.afterMove(move("Самара", 'а'), pool, random)
        assertEquals(2, battle.progress)
        battle = battle.afterMove(move("Анапа", 'а'), pool, random)
        assertEquals(3900, battle.health)
        assertEquals(1, battle.removed)
        assertEquals(0, battle.progress)
        assertEquals(3, battle.attackEndings.size)
        assertTrue(pool.containsAll(battle.attackEndings))
        battle = battle.afterMove(move("А-бвгдеё", 'ё'), pool, random)
        assertEquals(1, battle.progress)
        battle = battle.afterMove(move("А-бвгдеё", 'ё', hinted = true), pool, random)
        assertEquals(0, battle.progress)
        battle = battle.afterMove(move("Абвгдеёж", 'ж'), pool, random).afterMove(move("Абвгдеёз", 'з'), pool, random)
        assertEquals(2, battle.removed)
        assertEquals(4, battle.attackEndings.size)
        assertTrue(pool.containsAll(battle.attackEndings))
        battle = battle.afterMove(move("Город", 'д', "PL"), pool, random)
        assertEquals("PL", battle.country)
        battle = battle.afterMove(move("Город", 'д', "UA"), pool, random)
        assertEquals(1, battle.progress)
        assertEquals("UA", battle.country)
        battle = battle.afterMove(move("Город", 'д', "UA"), pool, random)
        assertEquals(2, battle.progress)
        battle = battle.afterMove(move("Город", 'д', "UA"), pool, random)
        assertEquals(3, battle.removed)
        assertEquals(5, battle.attackEndings.size)
        assertTrue(pool.containsAll(battle.attackEndings))
        assertNull(battle.country)
    }

    @Test fun finalAttackWaitsForDecisionWithoutAiLookupAndSurvivesDuplicateCommand() {
        val source = EngineFixture()
        source.overrideCandidates = listOf(source.entries.first())
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val current = EngineFixture(targets = ScoreTargets(3000, 4000, 1))
        val candidate = current.entries.first { it.cityId !in opening.usedCityIds && it.canonicalName.first().lowercaseChar() == opening.requiredFirstLetter }
        val ending = current.names.findName(candidate.cityId, candidate.canonicalName)!!.lastSymbol.letter
        val attack = (listOf(ending) + pool.filter { it != ending }).take(3)
        val battle = BattleState(19000, 20, listOf(BattleShield.Country()), 1, 0, null, attack)
        current.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle))
        val command = EngineCommand.Submit(current.header(), candidate.canonicalName, 9)
        val result = current.engine.execute(command) as EngineResult.Applied
        assertEquals(0, result.snapshot.battle!!.health)
        assertEquals(GameStatus.AwaitingFinishOrContinue, result.snapshot.status)
        assertEquals(HumanVictoryReason.OpponentHealthDepleted, result.snapshot.humanVictory)
        assertNull(result.snapshot.result)
        assertEquals(1, result.events.filterIsInstance<EngineEvent.HumanVictoryAchieved>().size)
        assertTrue(result.events.none { it is EngineEvent.SessionFinished })
        assertFalse(result.snapshot.history.moves.last().battleDoubled)
        assertEquals(1, result.events.filterIsInstance<EngineEvent.MoveAccepted>().size)
        assertEquals(0, current.visits)
        assertSame(result.snapshot, (current.engine.execute(command) as EngineResult.AlreadyApplied).snapshot)
        assertTrue(current.aiMove() is EngineResult.Rejected)
        val finished = (current.engine.execute(EngineCommand.Finish(current.header())) as EngineResult.Applied).snapshot
        assertEquals(GameResult.HumanWon(HumanVictoryReason.OpponentHealthDepleted), finished.result)
        assertEquals(0, current.visits)
    }

    private fun wonBattle(): EngineFixture {
        val source = EngineFixture()
        val entries = source.entries + listOf(rankedCity("kazan", "Казань"), rankedCity("kirov", "Киров"))
        source.overrideCandidates = listOf(source.entries.first())
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val fixture = EngineFixture(entries, actionRewards = ActionRewards(skip = ActionReward(50, 5)))
        val battle = BattleState(1000, 20, listOf(BattleShield.Ending('н')), 1, 0, null,
            listOf('н', 'а', 'и'), shieldValue = 100)
        fixture.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle, actions = GameActions(
            stock = ActionStock(textHint = 1))))
        assertEquals(GameStatus.AwaitingFinishOrContinue, fixture.submit("Афины").snapshot?.status)
        return fixture
    }

    @Test fun continuedBattleReusesOneReplyAndCanEndByExhaustionOrLives() {
        val fixture = wonBattle()
        val decision = requireNotNull(fixture.engine.snapshot())
        val resume = EngineCommand.Continue(fixture.header())
        val continued = (fixture.engine.execute(resume) as EngineResult.Applied).snapshot
        assertEquals(decision.history.moves.size + 1, continued.history.moves.size)
        assertEquals(decision.survival, continued.survival)
        assertEquals(decision.battle, continued.battle)
        assertTrue(continued.continuedAfterVictory)
        assertTrue(fixture.engine.execute(resume) is EngineResult.AlreadyApplied)
        repeat(3) { fixture.engine.execute(EngineCommand.LoseLife(fixture.header())) }
        val defeat = fixture.engine.snapshot()!!
        assertEquals(CompletionReason.LivesExhausted, defeat.completionReason)
        assertEquals(GameResult.AppWon(HumanDefeatReason.LivesExhausted), defeat.result)
        assertEquals(HumanVictoryReason.OpponentHealthDepleted, defeat.humanVictory)

        val exhausted = wonBattle()
        exhausted.overrideCandidates = emptyList()
        val terminal = exhausted.engine.execute(EngineCommand.Continue(exhausted.header())) as EngineResult.Applied
        assertEquals(CompletionReason.AiNoMoves, terminal.snapshot.completionReason)
        assertTrue(terminal.events.none { it is EngineEvent.HumanVictoryAchieved })
    }

    @Test fun postVictoryPointsUseOfferedLettersAndPreserveHintRulesAndReplay() {
        val source = wonBattle()
        source.engine.execute(EngineCommand.Continue(source.header()))
        val checkpoint = SessionCheckpoint.from(requireNotNull(source.engine.snapshot()))
        fun runWith(name: String, hint: GameAction? = null, paid: Boolean = false): Pair<Long, Boolean> {
            val resourceRules = ActionRewards(skip = ActionReward(50, 5))
            val fixture = EngineFixture(source.entries, actionRewards = resourceRules)
            fixture.engine.restore(checkpoint)
            if (hint == GameAction.TextHint) {
                val hinted = fixture.engine.execute(EngineCommand.RequestTextHint(fixture.header(), "Казанн"))
                assertEquals("kazan", hinted.snapshot?.actions?.textHint?.cityId)
            }
            if (paid) {
                fixture.overrideCandidates = fixture.entries.filter { it.cityId == "kazan" }
                assertEquals("kazan", fixture.engine.execute(EngineCommand.RequestCityHint(fixture.header())).snapshot?.paidHint?.cityId)
            }
            val before = fixture.engine.snapshot()!!
            assertTrue(fixture.submit("!!!") is EngineResult.Rejected)
            assertEquals(before.battle, fixture.engine.snapshot()!!.battle)
            val command = EngineCommand.Submit(fixture.header(), name, multiplier = 3)
            fixture.randomValue = 0.0
            val accepted = (fixture.engine.execute(command) as EngineResult.Applied).snapshot
            val move = accepted.history.moves.last()
            assertEquals(move.points, accepted.humanScore - before.humanScore)
            assertEquals(move.points, accepted.actions.earned - before.actions.earned)
            assertEquals(resourceRules.afterMove(before.actions, move).stock, accepted.actions.stock)
            assertEquals(pool.take(3), accepted.battle?.attackEndings)
            assertEquals(0, accepted.battle?.health)
            assertEquals(GameStatus.AppTurn, accepted.status)
            assertTrue(fixture.engine.execute(command) is EngineResult.AlreadyApplied)
            val restored = EngineFixture(source.entries).engine.restore(SessionCheckpoint.from(accepted))
            assertEquals(move, restored.history.moves.last())
            return move.points to move.battleDoubled
        }
        val ordinary = runWith("Киров")
        val match = runWith("Казань")
        assertTrue(ordinary.first > 0)
        assertFalse(ordinary.second)
        assertEquals(ordinary.first * 2 to true, match)
        assertEquals(match, runWith("Казань", hint = GameAction.TextHint))
        assertEquals(0L to false, runWith("Казань", paid = true))
    }

    @Test fun lifeLossPreservesHealthAndLettersButResetsSeries() {
        val source = EngineFixture()
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val f = EngineFixture(actionRewards = ActionRewards())
        val battle = BattleState(19000, 17000, listOf(BattleShield.Country()), 0, 2, "PL", listOf('а', 'б'))
        f.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle))
        repeat(3) { f.engine.execute(EngineCommand.LoseLife(f.header())) as EngineResult.Applied }
        val final = f.engine.snapshot()!!
        assertEquals(0, final.survival!!.lives)
        assertEquals(17000, final.battle!!.health)
        assertEquals(listOf('а', 'б'), final.battle!!.attackEndings)
        assertEquals(0, final.battle!!.progress)
        assertEquals(CompletionReason.LivesExhausted, final.completionReason)
    }

    @Test fun skipAndHintDoNotDamageAndOnlyAcceptedTurnRefreshesEndings() {
        val source = EngineFixture()
        source.overrideCandidates = listOf(source.entries.first())
        val config = source.config.copy(difficulty = Difficulty.Hard, hintCostPoints = 200, battle = true)
        val opening = (source.start(config) as EngineResult.Applied).snapshot
        val battle = BattleState(19000, 17000, listOf(BattleShield.Country()), 0, 2, "PL", listOf('р', 'с'))
        fun restored(): EngineFixture = EngineFixture(actionRewards = ActionRewards()).also {
            it.randomValue = 0.0
            it.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle, actions = GameActions(stock = ActionStock(skip = 1))))
        }
        val skip = restored()
        val skipped = (skip.engine.execute(EngineCommand.SkipTurn(skip.header())) as EngineResult.Applied).snapshot
        assertEquals(17000, skipped.battle!!.health)
        assertEquals(0, skipped.battle!!.progress)
        assertNotEquals(battle.attackEndings, skipped.battle!!.attackEndings)
        assertTrue(pool.containsAll(skipped.battle!!.attackEndings))
        val hint = restored()
        assertTrue(hint.submit("!!!") is EngineResult.Rejected)
        assertEquals(battle, hint.engine.snapshot()!!.battle)
        val bought = (hint.engine.execute(EngineCommand.RequestCityHint(hint.header())) as EngineResult.Applied).snapshot
        assertEquals(battle, bought.battle)
        val accepted = (hint.submit(bought.paidHint!!.name) as EngineResult.Applied).snapshot
        assertEquals(0L, accepted.humanScore)
        assertEquals(17000, accepted.battle!!.health)
        assertEquals(0, accepted.battle!!.progress)
        assertNotEquals(battle.attackEndings, accepted.battle!!.attackEndings)
        assertTrue(pool.containsAll(accepted.battle!!.attackEndings))
    }

    @Test fun engineGenerationUsesFrequentEndingsButLetterChangeKeepsAllPlayableLetters() {
        val fixture = EngineFixture(actionRewards = ActionRewards())
        fixture.randomValue = Math.nextDown(1.0)
        val opening = (fixture.start(fixture.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        assertTrue(pool.containsAll(opening.battle!!.attackEndings))
        val restored = EngineFixture(actionRewards = ActionRewards())
        restored.engine.restore(SessionCheckpoint.from(opening).copy(actions = GameActions(stock = ActionStock(changeLetter = 1))))
        val offered = (restored.engine.execute(EngineCommand.OfferLetters(restored.header())) as EngineResult.Applied).snapshot
        assertTrue(offered.actions.letters.any { it !in pool })
        assertEquals(opening.battle, offered.battle)
        val changed = (restored.engine.execute(EngineCommand.ChangeLetter(restored.header(), offered.actions.letters.first())) as EngineResult.Applied).snapshot
        assertEquals(opening.battle, changed.battle)
    }

    @Test fun legacyRareShieldAndAttackAreHonoredUntilNextGeneration() {
        val entries = listOf(rankedCity("moscow", "Москва"), rankedCity("alexandrov", "Александров"))
        val source = EngineFixture(entries).apply { overrideCandidates = listOf(entries.first()) }
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val rareShield = BattleShield.Ending('в')
        val legacy = BattleState(19000, 17000, listOf(rareShield), 0, 1, null, listOf('в', 'б'))
        fun restore(battle: BattleState) = EngineFixture(entries, actionRewards = ActionRewards()).also { fixture ->
            fixture.randomValue = 0.0
            val restored = fixture.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle,
                actions = GameActions(stock = ActionStock(skip = 1))))
            assertEquals(battle, restored.battle)
        }

        val played = restore(legacy)
        val accepted = (played.submit("Александров") as EngineResult.Applied).snapshot
        val updated = requireNotNull(accepted.battle)
        assertTrue(accepted.humanScore > 0)
        assertEquals(legacy.health - accepted.humanScore.toInt(), updated.health)
        assertEquals(rareShield, updated.activeShield)
        assertEquals(2, updated.progress)
        assertEquals(pool.take(2), updated.attackEndings)

        val skipped = restore(legacy)
        val skip = (skipped.engine.execute(EngineCommand.SkipTurn(skipped.header())) as EngineResult.Applied).snapshot
        assertEquals(rareShield, skip.battle?.activeShield)
        assertEquals(0, skip.battle?.progress)
        assertEquals(legacy.health, skip.battle?.health)
        assertEquals(pool.take(2), skip.battle?.attackEndings)

        val finishing = restore(BattleState(19000, 1500, listOf(rareShield), 0, 2, null, listOf('в', 'б')))
        val terminal = (finishing.submit("Александров", 100) as EngineResult.Applied).snapshot
        assertEquals(GameStatus.AwaitingFinishOrContinue, terminal.status)
        assertEquals(0, terminal.battle?.health)
        assertEquals(listOf('в', 'б', pool.first()), terminal.battle?.attackEndings)
    }

    @Test fun restoredShieldFromNinthEndingCanCompleteItsSavedSeries() {
        val entries = listOf(rankedCity("moscow", "Москва"), rankedCity("arsk", "Арск"))
        val source = EngineFixture(entries).apply { overrideCandidates = listOf(entries.first()) }
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val shield = BattleShield.Ending('к')
        assertEquals(shield.letter, pool[8])
        val savedBattle = BattleState(5000, 5000, listOf(shield), 0, 2, null, listOf('а', 'н'))
        val resumed = EngineFixture(entries)
        val restored = resumed.engine.restore(SessionCheckpoint.from(opening).copy(battle = savedBattle))
        assertEquals(savedBattle, restored.battle)

        val updated = (resumed.submit("Арск") as EngineResult.Applied).snapshot
        val battle = requireNotNull(updated.battle)
        assertEquals(1, battle.removed)
        assertEquals(0, battle.progress)
        assertNull(battle.activeShield)
    }

    @Test fun scoreAboveTargetWithShieldDoesNotEndBattleButAiExhaustionDoes() {
        val source = EngineFixture()
        source.overrideCandidates = listOf(source.entries.first())
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val current = EngineFixture()
        val battle = BattleState(19000, 17000, listOf(BattleShield.Length(13, 1)), 0, 0, null, listOf('а', 'б'))
        current.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle))
        val accepted = (current.submit("Афины", 1000) as EngineResult.Applied).snapshot
        assertTrue(accepted.humanScore > 16500)
        assertEquals(GameStatus.AppTurn, accepted.status)
        assertEquals(17000, accepted.battle!!.health)
        current.sourceFailure = IllegalStateException("read failed")
        assertTrue(current.aiMove() is EngineResult.Failed)
        assertSame(accepted, current.engine.snapshot())
        current.sourceFailure = null
        current.overrideCandidates = emptyList()
        val finished = (current.aiMove() as EngineResult.Applied).snapshot
        assertEquals(GameResult.HumanWon(HumanVictoryReason.AiNoMoves), finished.result)
        assertEquals(1, finished.battle!!.remaining)
    }

    @Test fun gatesClipDamageAndLengthThirteenCompletesInOneAcceptedCity() {
        val shields = listOf(BattleShield.Ending('а'), BattleShield.Country(), BattleShield.Country(), BattleShield.Length(13, 1))
        for (shieldValue in listOf(1000, 1500)) for (removed in 0..3) {
            val floor = (4 - removed) * shieldValue
            val letters = pool.take(2 + removed)
            val state = BattleState(4 * shieldValue + 1000, floor + 200, shields, removed, 0, null, letters, shieldValue)
            val hit = state.afterMove(move("Город", letters.first(), points = 600), pool, random)
            assertEquals(floor, hit.health)
            assertEquals(floor, hit.afterMove(move("Город", letters.first(), points = 600), pool, random).health)
        }
        val state = BattleState(16500, 1500, shields, 3, 0, null, pool.take(5))
        val longer = state.afterMove(move("Абвгдеёжзийкл", 'а', points = 900), pool, random)
        assertEquals(0, longer.remaining)
        assertEquals(600, longer.health)
        assertEquals(5, longer.attackEndings.size)
    }

    @Test fun scoreDoesNotEndBattleOnTheFinalShieldOrOnPendingAppTurns() {
        val source = EngineFixture().apply { overrideCandidates = listOf(entries.first()) }
        val opening = (source.start(source.config.copy(difficulty = Difficulty.Hard, battle = true)) as EngineResult.Applied).snapshot
        val app = SessionCheckpoint.from(opening).moves.single()
        val candidate = "Афины"
        val battle = BattleState(15000, 15000, List(4) { BattleShield.Length(5, 1) },
            3, 0, null, pool.take(5))
        val highTarget = EngineFixture(targets = ScoreTargets(3000, 4000, 20000))
        highTarget.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle))
        val accepted = (highTarget.submit(candidate) as EngineResult.Applied).snapshot
        val checkpoint = SessionCheckpoint.from(accepted)
        assertEquals(0, accepted.battle?.remaining)

        val immediate = EngineFixture(targets = ScoreTargets(3000, 4000, 5000))
        immediate.engine.restore(SessionCheckpoint.from(opening).copy(battle = battle))
        val multiplier = (4999 / accepted.humanScore + 1).toInt()
        val command = EngineCommand.Submit(immediate.header(), candidate, multiplier)
        val result = immediate.engine.execute(command) as EngineResult.Applied
        assertTrue(result.snapshot.humanScore >= 5000)
        assertEquals(0, result.snapshot.battle?.remaining)
        assertEquals(GameStatus.AppTurn, result.snapshot.status)
        assertTrue(requireNotNull(result.snapshot.battle).health > 0)
        assertEquals(0, immediate.visits)
        assertTrue(result.events.none { it is EngineEvent.SessionFinished })
        assertTrue(immediate.engine.execute(command) is EngineResult.AlreadyApplied)

        for (score in 4999L..5001L) {
            val restored = EngineFixture(targets = ScoreTargets(3000, 4000, 5000))
            val pending = restored.engine.restore(checkpoint.copy(moves = listOf(app, checkpoint.moves.last().copy(points = 5200)),
                hintSpend = 5200 - score))
            assertEquals(GameStatus.AppTurn, pending.status)
            assertEquals(score, pending.humanScore)
            for (battleState in listOf(battle, requireNotNull(pending.battle))) {
                val resumed = EngineFixture(targets = ScoreTargets(3000, 4000, 5000))
                val restoredParty = resumed.engine.restore(SessionCheckpoint.from(pending).copy(battle = battleState))
                assertEquals(battleState, restoredParty.battle)
                val reply = resumed.aiMove() as EngineResult.Applied
                assertEquals(GameStatus.HumanTurn, reply.snapshot.status)
                assertEquals(score, reply.snapshot.humanScore)
                assertEquals(battleState, reply.snapshot.battle)
                assertEquals(restoredParty.revision + 1, reply.snapshot.revision)
                assertEquals(1, resumed.visits)
                assertTrue(reply.events.none { it is EngineEvent.SessionFinished })
            }
        }
    }
}
