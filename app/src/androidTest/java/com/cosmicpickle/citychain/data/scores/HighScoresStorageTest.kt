package com.cosmicpickle.citychain.data.scores

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.SettingsStorage
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.data.statistics.StoredChains
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

class HighScoresStorageTest {
    @Test fun interruptedFinalizationRecoversAcrossTheThreeStores() = runBlocking {
        withDatabase { db, file ->
            val language = GameLanguage.English
            val config = SessionConfig(language, Difficulty.Easy, "rules", "catalog")
            fun move(id: String, name: String, player: Player, points: Long) =
                Move(player, City(id, mapOf(language to CityNames(name)), "IT"), language,
                    name.last().lowercaseChar(), LetterRange(name.lastIndex, name.length), points)
            val history = listOf(move("1", "Rome", Player.App, 0), move("2", "Erice", Player.Human, 50000))
            val scores = RoomHighScoresRepository(db, HighScoresStorage.starters(context.resources))
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            fun prefs(name: String) = PreferenceDataStoreFactory.create(scope = scope) {
                File(file.parentFile, "$name.preferences_pb")
            }
            val store = SavedPartyStore(prefs("session"))
            val stats = StoredChains(prefs("stats"), 500)
            try {
                for (completedSteps in 0..2) {
                    val id = "interrupted-$completedSteps"
                    val session = GameSession.newGame(id, config).withAcceptedHistory(history)
                    store.replace(store.read().version, SavedParty(SessionCheckpoint.from(session), confirmedName = "Tester"))
                    if (completedSteps >= 1) scores.saveOnce(id, "Tester", session.humanScore)
                    if (completedSteps >= 2) stats.append(id, history.size, session.countryCounts)
                    val factory = GameRuntimeFactory { _, _ -> object : GameRuntime {
                        override val config = session.config
                        override fun restore(saved: SessionCheckpoint, cancellation: OperationCancellation): GameSession {
                            assertEquals(SessionCheckpoint.from(session), saved)
                            return session
                        }
                        override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult =
                            error("Finalization must not replay moves")
                        override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData> =
                            error("Finalization must not rank cities")
                        override fun close() = Unit
                    } }
                    val coordinator = GameCoordinator(scope, SettingsStorage.get(context), scores, factory, statistics = stats)
                    try {
                        coordinator.attachSavedGames(store)
                        withTimeout(10000) { while (store.read().party != null) delay(20) }
                        assertEquals(completedSteps + 1, stats.history().first().size)
                        assertEquals(completedSteps + 1, scores.readPersonalTopTen().size)
                    } finally { coordinator.close() }
                }
            } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
        }
    }
    @Test fun completionReceiptAndScoreShareTheSameTransaction() = runBlocking {
        withDatabase { db, _ ->
            val seeds = HighScoresStorage.starters(context.resources)
            val broken = RoomHighScoresRepository(db, seeds) { throw IOException("before commit") }
            assertTrue(runCatching { broken.saveOnce("session", "Tester", 50000) }.isFailure)
            assertNull(db.scores().lastReceipt())
            repeat(2) {
                val repo = RoomHighScoresRepository(db, seeds)
                assertEquals(SaveScoreResult.Saved, repo.saveOnce("session", "Tester", 50000))
                assertEquals(1, repo.readPersonalTopTen().size)
            }
        }
    }
    @Test fun clearRestoresBothObservedBoards() = runBlocking {
        withDatabase { db, _ ->
            val seeds = HighScoresStorage.starters(context.resources)
            val repo = RoomHighScoresRepository(db, seeds)
            repeat(10) { repo.save("Test", 50000L + it) }
            assertEquals(10, repo.readPersonalTopTen().size)
            val general = async(start = CoroutineStart.UNDISPATCHED) { repo.topTen.first { it == seeds } }
            val personal = async(start = CoroutineStart.UNDISPATCHED) { repo.personalTopTen.first { it.isEmpty() } }
            repo.clearBoards()
            withTimeout(5000) { general.await(); personal.await() }
            repo.clearBoards()
            assertEquals(seeds, repo.readTopTen())
            assertTrue(repo.readPersonalTopTen().isEmpty())
        }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun withDatabase(action: suspend (HighScoresDatabase, File) -> Unit) {
        val directory = File(context.cacheDir, "scores-${UUID.randomUUID()}").apply { check(mkdirs()) }
        val file = File(directory, "high_scores.sqlite")
        val db = HighScoresStorage.openDatabase(context, file)
        try { action(db, file) }
        finally {
            db.close()
            check(directory.canonicalPath.startsWith(context.cacheDir.canonicalPath + File.separator))
            directory.deleteRecursively()
        }
    }

    @Test fun upgradeVersionOneKeepsOnlyGeneralRowsAndTheirOrder() = runBlocking {
        withDatabase { db, file ->
            // Room opens lazily. Populate the original schema before its first connection.
            android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
                old.execSQL("CREATE TABLE high_scores (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, playerName TEXT NOT NULL, score INTEGER NOT NULL)")
                for (op in listOf("INSERT", "UPDATE")) {
                    old.execSQL("CREATE TRIGGER high_scores_nonnegative_${op.lowercase()} BEFORE $op ON high_scores " +
                        "WHEN NEW.score < 0 BEGIN SELECT RAISE(ABORT, 'Score must be nonnegative'); END")
                }
                old.execSQL("INSERT INTO high_scores(playerName,score) VALUES ('A',24200),('B',24200),('B',24200)")
                old.version = 1
            }
            val repo = RoomHighScoresRepository(db, configuredStarters)
            assertEquals(listOf("A", "B", "B"), repo.readTopTen().take(3).map { it.playerName })
            assertEquals(listOf(1L, 2L, 3L), db.scores().readAll().map { it.id })
            assertTrue(repo.readPersonalTopTen().isEmpty())
            expectFailure<android.database.sqlite.SQLiteConstraintException> {
                db.openHelper.writableDatabase.execSQL("UPDATE high_scores SET score=-1")
            }
            assertEquals(SaveScoreResult.Saved, repo.save("C", 24200))
            assertEquals(listOf(HighScore("C", 24200)), repo.readPersonalTopTen())
            assertEquals(listOf("A", "B", "B", "C"), repo.readTopTen().take(4).map { it.playerName })
        }
    }

    @Test fun configuredGeneralBoardUsesResourcesThroughout() = runBlocking {
        val alternate = InstrumentationRegistry.getArguments().getString("alternateBalance") == "true"
        val last = if (alternate) HighScore("TEST", 1900) else HighScore("ROO", 1800)
        val expected = listOf(
            HighScore("ACE", 21000), HighScore("GEO", 18000), HighScore("MAX", 15600),
            HighScore("ATLAS", 13200), HighScore("NOVA", 10800), HighScore("FOX", 9000),
            HighScore("SKY", 7200), HighScore("ZEN", 5400), HighScore("BOT", 3600), last,
        )
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            assertEquals(expected, repo.readTopTen())
            assertEquals(expected, repo.topTen.first())
            assertTrue(repo.personalTopTen.first().isEmpty())
            assertFalse(repo.qualifies(last.score - 1))
            assertTrue(repo.qualifies(last.score))
            assertEquals(SaveScoreResult.Saved, repo.save("Below", last.score - 1))
            assertEquals(expected, repo.readTopTen())
            assertEquals(SaveScoreResult.Saved, repo.save("Equal", last.score))
            val equal = HighScore("Equal", last.score)
            assertEquals(expected.dropLast(1) + equal, repo.topTen.first())
            assertEquals(listOf(equal, HighScore("Below", last.score - 1)), repo.readPersonalTopTen())
            assertEquals(listOf(equal.playerName), db.scores().readAll().map { it.playerName })
        }
    }

    @Test fun updatedStartersRerankWithoutRewritingEitherBoard() = runBlocking {
        withDatabase { db, file ->
            val previous = configuredStarters.map { it.copy(score = it.score / 6) }
            val old = RoomHighScoresRepository(db, previous)
            val saved = listOf(HighScore("A", 4000), HighScore("B", 4000), HighScore("C", 1500))
            for (row in saved) assertEquals(SaveScoreResult.Saved, old.save(row.playerName, row.score))
            assertTrue(old.readTopTen().containsAll(saved))
            val rows = ScoreBoard.entries.associateWith { db.scores().readAll(it.key) }
            db.close()
            repeat(2) {
                val reopened = HighScoresStorage.openDatabase(context, file)
                try {
                    val repo = RoomHighScoresRepository(reopened, configuredStarters)
                    val board = repo.readTopTen()
                    assertEquals(configuredStarters.take(8) + saved.take(2), board)
                    assertEquals(board, repo.topTen.first())
                    assertEquals(saved, repo.readPersonalTopTen())
                    for ((key, original) in rows) assertEquals(original, reopened.scores().readAll(key.key))
                } finally { reopened.close() }
            }
        }
    }

    @Test fun independentEvictionAndZeroSurviveReopen() = runBlocking {
        withDatabase { db, file ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            assertEquals(SaveScoreResult.NotQualified, repo.save("Zero", 0))
            assertTrue(repo.readPersonalTopTen().isEmpty())
            assertEquals(SaveScoreResult.Saved, repo.save("One", 1))
            assertEquals(configuredStarters, repo.readTopTen())
            repo.save("First", 1800)
            repo.save("Second", 1801)
            assertEquals(1801L, repo.readTopTen().last().score)
            assertEquals(SaveScoreResult.NotQualified, repo.save("Zero", 0))
            val expected = listOf(HighScore("Second", 1801), HighScore("First", 1800), HighScore("One", 1))
            assertEquals(expected, repo.personalTopTen.first())
            db.close()
            val reopened = HighScoresStorage.openDatabase(context, file)
            try {
                assertEquals(expected, RoomHighScoresRepository(reopened, configuredStarters).readPersonalTopTen())
                assertEquals(1, reopened.scores().readAll().size)
            } finally { reopened.close() }
        }
    }

    @Test fun validatesUnicodeNames() {
        for (name in listOf("A", "AbCdEfGhIjKl", "Alex", "Émile")) {
            assertNull(name, HighScoreValidation.validate(name, Long.MAX_VALUE))
        }
        assertEquals(ScoreInputIssue.EmptyName, HighScoreValidation.validate("", 500))
        assertEquals(ScoreInputIssue.NameTooLong, HighScoreValidation.validate("A".repeat(21), 500))
        for (name in listOf(" Алекс", "Алекс", "Alex ", "ACE2", "A-B", "A_B", "😀", "E\u0301mile")) {
            assertNull(name, HighScoreValidation.validate(name, 500))
        }
        assertEquals(ScoreInputIssue.NegativeScore, HighScoreValidation.validate("ACE", -1))
        assertNull(HighScoreValidation.validate("ACE", 0))
    }

    @Test fun legacyNamesRemainReadableOnBothBoards() = runBlocking {
        withDatabase { db, _ ->
            val oldName = "👨‍👩‍👦".repeat(20)
            val repo = RoomHighScoresRepository(db, configuredStarters)
            for (board in ScoreBoard.entries) {
                db.scores().insert(UserScoreEntity(playerName = oldName, score = 60000, board = board.key))
            }
            assertEquals(SaveScoreResult.Saved, repo.save("  E\u0301ля 🌻  ", 50000))
            val expected = listOf(HighScore(oldName, 60000), HighScore("Éля 🌻", 50000))
            assertEquals(expected, repo.readTopTen().take(2))
            assertEquals(expected, repo.readPersonalTopTen())
            db.scores().insert(UserScoreEntity(playerName = "A\u202EB", score = 1))
            expectFailure<IllegalStateException> { repo.readTopTen() }
        }
    }

    @Test fun unicodeBoundariesOnDevice() {
        fun issue(name: String) = HighScoreValidation.validate(name, 42)
        val hundred = ("x" + "\u0301".repeat(4)).repeat(20)
        assertNull(issue(hundred))
        assertEquals(ScoreInputIssue.NameTooLong, issue(hundred + "\uFE0F"))
        assertEquals("É", HighScoreValidation.normalized("\u2003E\u0301\u00A0"))
        fun flag(code: String) = buildString {
            append("🏴")
            code.forEach { appendCodePoint(0xE0000 + it.code) }
            appendCodePoint(0xE007F)
        }
        for (code in listOf("gbeng", "gbsct", "gbwls")) {
            val name = "a".repeat(19) + flag(code)
            assertNull(issue(name))
            assertEquals(name, HighScoreValidation.normalized(name))
        }
        assertEquals(ScoreInputIssue.InvalidName, issue(flag("other")))
        assertEquals(ScoreInputIssue.InvalidName, issue(flag("gbeng").dropLast(2)))
        assertEquals(ScoreInputIssue.NameTooLong, issue("李".repeat(21)))
        assertNull(issue("é" + "\u0301".repeat(3)))
        assertEquals(ScoreInputIssue.ExcessDiacritics, issue("é" + "\u0301".repeat(4)))
        for (name in listOf("☕️", "می‌روم", "🇺🇦", "1️⃣", "नमस्ते", "👩🏽‍🚀")) assertNull(name, issue(name))
        for (name in listOf("\uDC00", "\uD800", "A\tB", "A\n", "\u202EЯ", "A\u200B", "A\uFEFF")) {
            assertEquals(name, ScoreInputIssue.InvalidName, issue(name))
        }
        for (name in listOf(" ", "\u200C\u200D", "\uFE0F", "\u2800")) assertEquals(ScoreInputIssue.EmptyName, issue(name))
    }

    @Test fun schemaEmptyTableAndSqlConstraints() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            assertEquals(configuredStarters, repo.readTopTen())
            assertTrue(db.scores().readAll().isEmpty())
            val sql = db.openHelper.writableDatabase
            sql.query("SELECT sql FROM sqlite_master WHERE name='high_scores'").use {
                assertTrue(it.moveToFirst()); assertTrue(it.getString(0).contains("AUTOINCREMENT", ignoreCase = true))
            }
            sql.query("SELECT count(*) FROM sqlite_master WHERE type='trigger' AND name LIKE 'high_scores_nonnegative_%'").use {
                assertTrue(it.moveToFirst()); assertEquals(2, it.getInt(0))
            }
            sql.query("PRAGMA table_info(high_scores)").use {
                val required = mutableSetOf<String>()
                while (it.moveToNext()) if (it.getInt(it.getColumnIndexOrThrow("notnull")) == 1) {
                    required.add(it.getString(it.getColumnIndexOrThrow("name")))
                }
                assertTrue(required.containsAll(listOf("playerName", "score")))
            }
            expectFailure<android.database.sqlite.SQLiteConstraintException> {
                sql.execSQL("INSERT INTO high_scores(playerName,score) VALUES ('BAD',-1)")
            }
            expectFailure<android.database.sqlite.SQLiteConstraintException> {
                sql.execSQL("INSERT INTO high_scores(playerName,score) VALUES (NULL,500)")
            }
            assertEquals(SaveScoreResult.Saved, repo.save("Alex", 24000))
            expectFailure<android.database.sqlite.SQLiteConstraintException> { sql.execSQL("UPDATE high_scores SET score=-1") }
            assertEquals(24000L, db.scores().readAll().single().score)
        }
    }

    @Test fun initialBoundaryAndInvalidInputsDoNotInsert() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            assertFalse(repo.qualifies(1799)); assertTrue(repo.qualifies(1800)); assertTrue(repo.qualifies(1801))
            assertTrue(db.scores().readAll().isEmpty())
            for ((name, score) in listOf("" to 24000L, "\t" to 24000L, "\u202EА" to 24000L,
                "Я".repeat(21) to 24000L, "ACE" to -1L)) {
                assertTrue(repo.save(name, score) is SaveScoreResult.InvalidInput)
            }
            expectFailure<IllegalArgumentException> { repo.qualifies(-1) }
            assertTrue(db.scores().readAll().isEmpty())
            assertEquals(SaveScoreResult.Saved, repo.save("Alex", 1799))
            assertEquals(listOf(HighScore("Alex", 1799)), repo.readPersonalTopTen())
            assertEquals(configuredStarters, repo.readTopTen())
            assertEquals(SaveScoreResult.Saved, repo.save("Alex", 1800))
            assertEquals(HighScore("Alex", 1800), repo.readTopTen().last())
            assertEquals(1, db.scores().readAll().size)
            assertEquals(SaveScoreResult.Saved, repo.save("Émile", Long.MAX_VALUE))
            assertEquals(HighScore("Émile", Long.MAX_VALUE), repo.readTopTen().first())
        }
    }

    @Test fun pruningDuplicatesAndStalePreview() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            repeat(10) { assertEquals(SaveScoreResult.Saved, repo.save("Alex", 24000)) }
            assertEquals(10, db.scores().readAll().size)
            assertTrue(repo.readTopTen().all { it == HighScore("Alex", 24000) })
            val old = db.scores().readAll()
            assertEquals(SaveScoreResult.NotQualified, repo.save("New", 24000))
            assertEquals(old, db.scores().readAll())
            assertTrue(repo.qualifies(25000))
            repeat(10) { assertEquals(SaveScoreResult.Saved, repo.save("Better", 26000)) }
            assertEquals(SaveScoreResult.NotQualified, repo.save("Stale", 25000))
            assertEquals(10, db.scores().readAll().size)
            assertTrue(db.scores().readAll().all { it.playerName == "Better" })
        }
    }

    @Test fun concurrentSavesKeepStrongestAndStableEqualUsers() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            coroutineScope { (1..24).map { value -> async(Dispatchers.Default) { repo.save("Alex", 24000L + value) } }.awaitAll() }
            assertEquals((24024L downTo 24015L).toList(), repo.readTopTen().map { it.score })
            assertEquals(10, db.scores().readAll().size)
            val before = db.scores().readAll()
            assertEquals(SaveScoreResult.NotQualified, repo.save("Equal", 24015))
            assertEquals(before, db.scores().readAll())
            assertEquals(10, db.scores().readAll("personal").size)
            assertEquals(repo.readTopTen(), repo.readPersonalTopTen())
        }
    }

    @Test fun observersSeeOnlyCommittedTopTen() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            val a = mutableListOf<List<HighScore>>()
            val b = mutableListOf<List<HighScore>>()
            val readyA = CompletableDeferred<Unit>()
            val readyB = CompletableDeferred<Unit>()
            coroutineScope {
                val first = launch { repo.topTen.onEach { if (!readyA.isCompleted) readyA.complete(Unit) }.take(2).toList(a) }
                val second = launch { repo.topTen.onEach { if (!readyB.isCompleted) readyB.complete(Unit) }.take(2).toList(b) }
                withTimeout(10000) {
                    readyA.await(); readyB.await()
                    assertEquals(SaveScoreResult.Saved, repo.save("Alex", 24000))
                    first.join(); second.join()
                }
            }
            assertEquals(a, b)
            assertEquals(configuredStarters, a.first())
            assertEquals(repo.readTopTen(), a.last())
            assertTrue(a.all { it.size == 10 })
        }
    }

    @Test fun failuresAfterInsertAndPruneRollbackAndAllowRetry() = runBlocking {
        withDatabase { db, _ ->
            val normal = RoomHighScoresRepository(db, configuredStarters)
            repeat(10) { normal.save("Old", 24000) }
            for (phase in SavePhase.entries) {
                val before = db.scores().readAll()
                val personalBefore = db.scores().readAll("personal")
                var visits = 0
                val broken = RoomHighScoresRepository(db, configuredStarters) {
                    if (it == phase && ++visits == 2) throw IOException("injected on personal $phase")
                }
                expectFailure<IOException> { broken.save("New", 25000) }
                assertEquals(personalBefore, db.scores().readAll("personal"))
                assertEquals(before, db.scores().readAll())
                assertEquals(SaveScoreResult.Saved, normal.save("Retry", 25000))
            }
        }
    }

    @Test fun controlledCancellationRollsBackAndSuccessfulCommitReturnsSaved() = runBlocking {
        withDatabase { db, _ ->
            val normal = RoomHighScoresRepository(db, configuredStarters)
            normal.save("Old", 24000)
            val before = db.scores().readAll()
            val reached = CompletableDeferred<Unit>()
            val broken = RoomHighScoresRepository(db, configuredStarters) { phase ->
                if (phase == SavePhase.AfterPrune) { reached.complete(Unit); awaitCancellation() }
            }
            coroutineScope {
                val operation = launch { broken.save("New", 25000); fail("Cancelled save returned") }
                withTimeout(10000) { reached.await() }
                operation.cancelAndJoin()
                assertTrue(operation.isCancelled)
            }
            assertEquals(before, db.scores().readAll())
            assertEquals(SaveScoreResult.Saved, normal.save("New", 25000))
            assertEquals(HighScore("New", 25000), normal.readTopTen().first())
            assertEquals(normal.readTopTen().take(2), normal.readPersonalTopTen())
        }
    }

    @Test fun invalidStoredDataAndReadFlowErrorsAreExplicit() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            db.scores().insert(UserScoreEntity(playerName = "", score = 24000))
            expectFailure<IllegalStateException> { repo.readTopTen() }
            expectFailure<IllegalStateException> { repo.topTen.first() }
            db.openHelper.writableDatabase.execSQL("DELETE FROM high_scores")
            assertEquals(configuredStarters, repo.readTopTen())
            db.openHelper.writableDatabase.execSQL("DROP TABLE high_scores")
            expectFailure<android.database.sqlite.SQLiteException> { repo.readTopTen() }
            expectFailure<android.database.sqlite.SQLiteException> { repo.topTen.first() }
        }
    }

    @Test fun reopenRetainsOrderAndIdsAreNotReusedAfterDeletion() = runBlocking {
        withDatabase { db, file ->
            val repo = RoomHighScoresRepository(db, configuredStarters)
            repo.save("Alfa", 24000); repo.save("Beta", 24000)
            val old = db.scores().readAll()
            val largestId = old.maxOf { it.id }
            // Delete the largest ID in this isolated fixture to prove AUTOINCREMENT, not MAX(id)+1.
            db.scores().prune(listOf(old.first().id))
            repo.save("  E\u0301ва 李🌻  ", 24000)
            assertEquals("Éва 李🌻", db.scores().readAll().last().playerName)
            assertTrue(db.scores().readAll().last().id > largestId)
            val expected = repo.readTopTen()
            val expectedRows = db.scores().readAll()
            db.close()
            val reopened = HighScoresStorage.openDatabase(context, file)
            try {
                assertEquals(expectedRows, reopened.scores().readAll())
                assertEquals(expected, RoomHighScoresRepository(reopened, configuredStarters).readTopTen())
                assertEquals(listOf("Alfa", "Éва 李🌻"), expected.take(2).map { it.playerName })
            } finally { reopened.close() }
        }
    }

    @Test fun ownerIsSharedAndRecordsDoNotChangeSettingsOrCatalog() = runBlocking {
        val wrapper = object : ContextWrapper(context) {
            override fun getDatabasePath(name: String): File = error("Use applicationContext")
        }
        assertSame(HighScoresStorage.get(wrapper), HighScoresStorage.get(context.applicationContext))
        val hashBefore = assetHash()
        val settingsFile = File(context.cacheDir, "scores-settings-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        try {
            val settings = SettingsStorage.create(settingsFile, CoroutineScope(job + Dispatchers.IO))
            settings.setDifficulty(Difficulty.Hard)
            val settingsBefore = settingsFile.readBytes()
            withDatabase { db, _ ->
                val repo = RoomHighScoresRepository(db, configuredStarters)
                assertEquals(SaveScoreResult.Saved, repo.save("Alex", 24000))
                assertEquals(HighScore("Alex", 24000), repo.readTopTen().first())
            }
            assertArrayEquals(settingsBefore, settingsFile.readBytes())
            assertEquals(Difficulty.Hard, settings.read().difficulty)
            assertArrayEquals(hashBefore, assetHash())
        } finally { job.cancelAndJoin(); settingsFile.delete() }
    }

    private fun assetHash(): ByteArray = context.assets.open("catalog/cities-ru.sqlite").use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        digest.digest()
    }

    private suspend inline fun <reified T : Throwable> expectFailure(block: () -> Unit) {
        try { block(); fail("Expected ${T::class.java.simpleName}") }
        catch (failure: Throwable) { if (failure !is T) throw failure }
    }
}
