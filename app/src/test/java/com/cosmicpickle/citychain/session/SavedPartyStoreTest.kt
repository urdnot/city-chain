package com.cosmicpickle.citychain.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.cosmicpickle.citychain.data.settings.testSettingsStorage
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.engine.SessionCheckpoint
import com.cosmicpickle.citychain.domain.model.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedPartyStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val snapshot = SessionCheckpoint.from(GameSession.newGame("first",
        SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules", "catalog")))

    @Test fun achievementsRoundTripWithoutEnrollingLegacyGames() {
        val old = SavedParty(snapshot, modeStatistics = ModePartyStatistics(2))
        val legacy = PartyCodec.encode(old)
        assertEquals(9, legacy[3].toInt())
        assertEquals(old, PartyCodec.decode(legacy))
        assertNull(PartyCodec.decode(PartyCodec.encode(PartyCodec.decode(legacy))).modeStatistics?.achievements)
        val state = PartyAchievements(peak = 12000).accept(
            XpAnswer("PL", true, 100000L, 'a', 'a', 5, true, 1100L, true)).change('x').hint(true)
        val game = old.copy(modeStatistics = ModePartyStatistics(2, achievements = state))
        val encoded = PartyCodec.encode(game)
        assertEquals(10, encoded[3].toInt())
        assertEquals(game, PartyCodec.decode(encoded))
        assertTrue(runCatching { PartyCodec.decode(encoded.dropLast(1).toByteArray()) }.isFailure)
    }

    @Test fun resumeRetainsTwoSuccessfulChangesAndPendingThirdLetter() {
        val answer = XpAnswer("PL", false, 5000L, 'a', 'b', 5, true, null, false)
        val twice = PartyAchievements().change('a').accept(answer).change('a').accept(answer)
        val game = SavedParty(snapshot, modeStatistics = ModePartyStatistics(2, achievements = twice.change('a')))
        val restored = PartyCodec.decode(PartyCodec.encode(game)).modeStatistics!!.achievements!!
        assertEquals(2, restored.answeredChanges)
        assertEquals(3, restored.accept(answer).answeredChanges)
        assertEquals(3, restored.accept(answer).change('a').accept(answer).answeredChanges)
    }

    @Test fun resumeKeepsTheDistinctCountryWindowAfterARepeat() {
        val answer = XpAnswer(null, false, 5000L, 'a', 'b', 5, true, null, false)
        val state = "ABCBDEFGHIJ".fold(PartyAchievements()) { party, code ->
            party.accept(answer.copy(country = "$code$code"))
        }
        val game = SavedParty(snapshot, modeStatistics = ModePartyStatistics(2, achievements = state))
        val restored = PartyCodec.decode(PartyCodec.encode(game)).modeStatistics!!.achievements!!
        assertEquals(9, restored.countries.size)
        assertEquals(10, restored.accept(answer.copy(country = "KK")).best[Metric.DifferentCountries])
    }

    private fun versionFour(party: SavedParty): ByteArray {
        val bytes = PartyCodec.encode(party)
        require(!party.engine.config.battle)
        val source = java.io.ByteArrayInputStream(bytes)
        java.io.DataInputStream(source).use { input ->
            input.readInt()
            repeat(5) { input.readUTF() }
            input.readInt(); input.readInt()
            val flag = bytes.size - input.available()
            return (bytes.copyOfRange(0, flag) + bytes.copyOfRange(flag + 1, bytes.size - 2)).apply { this[3] = 4 }
        }
    }

    @Test fun reopenReplaceAndRejectLateWriteAfterDelete() = runBlocking {
        val file = folder.root.resolve("session.preferences_pb")
        val saved = SavedParty(snapshot, "Москва", 1, 4, true, 780, 20, 100000L, 500L)
        suspend fun open(block: suspend (SavedPartyStore) -> Unit) {
            val job = SupervisorJob()
            try {
                block(SavedPartyStore(PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))))
            } finally { job.cancelAndJoin() }
        }
        open { repo ->
            assertEquals(SavedPartyStore.Entry(0, null), repo.read())
            assertEquals(1L, repo.replace(0, saved))
        }
        open { repo ->
            assertEquals(SavedPartyStore.Entry(1, saved), repo.read())
            assertEquals(2L, repo.replace(1, null))
            assertTrue(runCatching { repo.replace(1, saved) }.isFailure)
            assertEquals(SavedPartyStore.Entry(2, null), repo.read())
        }
    }

    @Test fun incompatiblePayloadIsDistinctFromMissingGame() {
        val bytes = PartyCodec.encode(SavedParty(snapshot))
        bytes[3] = Byte.MAX_VALUE
        assertThrows(IllegalArgumentException::class.java) { PartyCodec.decode(bytes) }
    }

    @Test fun modeStatisticsCheckpointPreservesElapsedTimeAndBattleCounters() {
        val config = SessionConfig(GameLanguage.Russian, Difficulty.Easy, "r", "c")
        val party = SavedParty(SessionCheckpoint.from(GameSession.newGame("mode", config)),
            modeStatistics = ModePartyStatistics(2, 4000, 3, 2, 3000))
        assertEquals(party, PartyCodec.decode(PartyCodec.encode(party)))
        val previousVersion = PartyCodec.encode(party).apply { this[3] = 8 }
        assertEquals(party, PartyCodec.decode(previousVersion))
        val legacy = party.copy(modeStatistics = null)
        assertEquals(legacy, PartyCodec.decode(PartyCodec.encode(legacy)))
    }

    @Test fun codecRetainsDoubledMovesAndLegacyTerminalVictory() {
        val oldMove = SessionCheckpoint.AcceptedMove(Player.Human, "city", "Анапа", 100, false)
        val victory = HumanVictoryReason.OpponentHealthDepleted
        val config = snapshot.config.copy(difficulty = Difficulty.Hard, battle = true)
        val battle = BattleState(1000, 0, listOf(BattleShield.Ending('а')), 1, 0, null,
            listOf('а', 'н', 'и'), shieldValue = 100)
        val decision = SavedParty(snapshot.copy(config = config, revision = 2,
            status = GameStatus.AwaitingFinishOrContinue, moves = listOf(oldMove), victory = victory,
            survival = SurvivalRules().start(), battle = battle))
        assertEquals(decision, PartyCodec.decode(PartyCodec.encode(decision)))
        val continued = decision.copy(engine = decision.engine.copy(status = GameStatus.AppTurn, continued = true,
            moves = listOf(oldMove.copy(points = 200, battleDoubled = true))))
        assertEquals(continued, PartyCodec.decode(PartyCodec.encode(continued)))
        val legacy = decision.copy(engine = decision.engine.copy(
            status = GameStatus.Finished(GameResult.HumanWon(victory)), completion = CompletionReason.OpponentHealthDepleted))
        val v6 = PartyCodec.encode(legacy).apply { this[3] = 6 }
        assertEquals(legacy, PartyCodec.decode(v6))
    }

    @Test fun codecRestoresRewardStreakAndReadsVersionFive() {
        val answer = XpAnswer(country = "PL", nameLetters = 7, independent = true, answerNanos = 4_000, hit = false)
        var bonuses = SessionBonusProgress()
        repeat(4) { bonuses = bonuses.accept(answer, sessionXpTestRules) }
        val baseline = Milestones(13, 30, 7, LongestName("1", "en", "Example", 7), 500, 300.0)
        val rewards = PartyRewards(4, baseline, 2, bonuses, textHintCityId = "candidate", finishOutcome = SessionOutcome.Victory)
        val party = SavedParty(snapshot.copy(revision = 2), rewards = rewards)
        val restored = PartyCodec.decode(PartyCodec.encode(party))
        assertEquals(party, restored)
        val fifth = restored.rewards!!.bonuses.accept(answer, sessionXpTestRules)
        assertEquals(70, fifth.awards(sessionXpTestRules, null, Milestones()).first { it.type == XpBonus.Country }.xp.toInt())
        val legacy = party.copy(rewards = null)
        val v5 = PartyCodec.encode(legacy).dropLast(1).toByteArray().apply { this[3] = 5 }
        assertEquals(legacy, PartyCodec.decode(v5))
    }

    @Test fun codecRestoresActionStateAndReadsVersionOne() {
        val party = SavedParty(snapshot.copy(actions = GameActions(
            stock = ActionStock(2, 1, 1, 0), earned = 5000, answers = 6,
            history = listOf(PlayedAction(GameAction.ChangeLetter, 3, 'м', 'в'),
                PlayedAction(GameAction.Joker, 3, 'в')),
            letters = listOf('а', 'б', 'к'), jokerActive = true,
            textHint = TextCityHint("17", "Вена", "Вина"),
        )), "Вина", correctedId = "17")
        assertEquals(party, PartyCodec.decode(PartyCodec.encode(party)))
        val oldParty = SavedParty(snapshot, "Минск")
        val encoded = versionFour(oldParty)
        // Version 1 ended before the new stock, progress, counts and two state flags.
        val oldBytes = encoded.copyOf(encoded.size - (7 * Int.SIZE_BYTES + Long.SIZE_BYTES + 2))
        oldBytes[3] = 1
        assertEquals(oldParty, PartyCodec.decode(oldBytes))
    }

    @Test fun codecDiscardsLegacyNicknameButRetainsFinishConfirmation() {
        val party = SavedParty(snapshot, "Москва", finishConfirmed = true)
        val encoded = versionFour(party)
        val actionsSize = 7 * Int.SIZE_BYTES + Long.SIZE_BYTES + 2
        val messageOffset = encoded.size - actionsSize - 1
        for (nickname in listOf("", "Tester", "Гость")) {
            val nameBytes = java.io.ByteArrayOutputStream().apply {
                java.io.DataOutputStream(this).use { it.writeUTF(nickname) }
            }.toByteArray()
            val legacy = encoded.copyOfRange(0, messageOffset) + nameBytes +
                encoded.copyOfRange(messageOffset, encoded.size)
            legacy[3] = 2
            assertEquals(party, PartyCodec.decode(legacy))
            val versionOne = legacy.copyOf(legacy.size - actionsSize).apply { this[3] = 1 }
            assertEquals(party, PartyCodec.decode(versionOne))
        }
        assertEquals(party, PartyCodec.decode(encoded))
    }

    @Test fun survivalCheckpointAndLegacyMediumAreDistinct() {
        val awarded = GameSession.newGame("awarded", snapshot.config.copy(difficulty = Difficulty.Medium),
            resources = StartingResources(ActionStock(1, 1, 1, 1), 5), actionRewards = ActionRewards())
        val opening = SavedParty(SessionCheckpoint.from(awarded))
        assertEquals(opening, PartyCodec.decode(PartyCodec.encode(opening)))
        val medium = SessionCheckpoint.from(GameSession.newGame("medium", snapshot.config.copy(difficulty = Difficulty.Medium)))
        val current = SavedParty(medium.copy(survival = SurvivalState(2, 3, 5), actions = GameActions(
            stock = ActionStock(joker = 1),
            history = listOf(PlayedAction(GameAction.Joker, 1, 'а', origin = HistoryActionOrigin.LifeLost)),
            jokerActive = true)), boosterUnits = 20000, boosterCarry = 123)
        assertEquals(current, PartyCodec.decode(PartyCodec.encode(current)))
        val old = versionFour(SavedParty(medium, boosterUnits = 12300))
        val legacy = old.copyOf(old.size - 3 * Int.SIZE_BYTES).apply { this[3] = 3 }
        val restored = PartyCodec.decode(legacy)
        assertTrue(restored.obsoleteTimedParty)
        assertEquals(SurvivalRules().start(), restored.engine.survival)
    }

    @Test fun battleCheckpointRetainsOrderedShieldsAndCountrySeries() {
        val config = snapshot.config.copy(difficulty = Difficulty.Hard, battle = true)
        val battle = BattleState(16500, 3000, listOf(BattleShield.Length(7, 2), BattleShield.Country(), BattleShield.Ending('а')),
            1, 2, "PL", listOf('а', 'б', 'в'))
        val candidate = SavedParty(snapshot.copy(config = config, battle = battle, survival = SurvivalState(2, 3, 5)),
            boosterUnits = 17000, boosterCarry = 123)
        assertEquals(candidate, PartyCodec.decode(PartyCodec.encode(candidate)))
        val rare = BattleState(19000, 18000, listOf(BattleShield.Ending('в')), 0, 2, null, listOf('в', 'б'))
        val legacyBattle = candidate.copy(engine = candidate.engine.copy(battle = rare))
        val restoredBattle = PartyCodec.decode(PartyCodec.encode(legacyBattle))
        assertEquals(legacyBattle, restoredBattle)
        assertFalse(restoredBattle.obsoleteTimedParty)
        val fourShields = battle.shields + BattleShield.Ending('н')
        val four = candidate.copy(engine = candidate.engine.copy(battle = BattleState(
            15000, 4500, fourShields, 1, 2, "PL", listOf('а', 'б', 'в'))))
        assertEquals(four, PartyCodec.decode(PartyCodec.encode(four)))
        val victory = HumanVictoryReason.BattleScoreTargetReached
        val finished = four.copy(engine = four.engine.copy(
            battle = BattleState(15000, 4500, fourShields, 4, 0, null, "аниое".toList()),
            status = GameStatus.Finished(GameResult.HumanWon(victory)), victory = victory,
            completion = CompletionReason.BattleScoreTargetReached,
            moves = listOf(SessionCheckpoint.AcceptedMove(Player.App, "1", "Москва", 0, false),
                SessionCheckpoint.AcceptedMove(Player.Human, "2", "Анапа", 5000, false)),
        ), finishConfirmed = true)
        assertEquals(finished, PartyCodec.decode(PartyCodec.encode(finished)))
        for (difficulty in Difficulty.entries) {
            val config = snapshot.config.copy(difficulty = difficulty)
            val old = SavedParty(SessionCheckpoint.from(GameSession.newGame("old", config)))
            assertEquals(difficulty != Difficulty.Easy, PartyCodec.decode(versionFour(old)).obsoleteTimedParty)
            assertFalse(PartyCodec.decode(versionFour(old.copy(finishConfirmed = true))).obsoleteTimedParty)
            assertFalse(PartyCodec.decode(PartyCodec.encode(old)).obsoleteTimedParty)
        }
    }
}
