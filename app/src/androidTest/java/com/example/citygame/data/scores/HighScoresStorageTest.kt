package com.example.citygame.data.scores

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.settings.SettingsStorage
import com.example.citygame.domain.model.Difficulty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

class HighScoresStorageTest {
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
                old.execSQL("INSERT INTO high_scores(playerName,score) VALUES ('A',4200),('B',4200),('B',4200)")
                old.version = 1
            }
            val repo = RoomHighScoresRepository(db)
            assertEquals(listOf("A", "B", "B"), repo.readTopTen().take(3).map { it.playerName })
            assertEquals(listOf(1L, 2L, 3L), db.scores().readAll().map { it.id })
            assertTrue(repo.readPersonalTopTen().isEmpty())
            expectFailure<android.database.sqlite.SQLiteConstraintException> {
                db.openHelper.writableDatabase.execSQL("UPDATE high_scores SET score=-1")
            }
            assertEquals(SaveScoreResult.Saved, repo.save("C", 4200))
            assertEquals(listOf(HighScore("C", 4200)), repo.readPersonalTopTen())
            assertEquals(listOf("A", "B", "B", "C"), repo.readTopTen().take(4).map { it.playerName })
        }
    }

    @Test fun independentEvictionAndZeroSurviveReopen() = runBlocking {
        withDatabase { db, file ->
            val repo = RoomHighScoresRepository(db)
            assertEquals(SaveScoreResult.NotQualified, repo.save("Zero", 0))
            assertTrue(repo.readPersonalTopTen().isEmpty())
            assertEquals(SaveScoreResult.Saved, repo.save("One", 1))
            assertEquals(TopTenPolicy.starters, repo.readTopTen())
            repo.save("First", 300)
            repo.save("Second", 301)
            assertEquals(301L, repo.readTopTen().last().score)
            assertEquals(SaveScoreResult.NotQualified, repo.save("Zero", 0))
            val expected = listOf(HighScore("Second", 301), HighScore("First", 300), HighScore("One", 1))
            assertEquals(expected, repo.personalTopTen.first())
            db.close()
            val reopened = HighScoresStorage.openDatabase(context, file)
            try {
                assertEquals(expected, RoomHighScoresRepository(reopened).readPersonalTopTen())
                assertEquals(1, reopened.scores().readAll().size)
            } finally { reopened.close() }
        }
    }

    @Test fun unicodeBoundariesOnDevice() {
        val family = "👨‍👩‍👦"
        fun issue(name: String) = HighScoreValidation.validate(name, 42)
        assertNull(issue(family.repeat(20))) // 20 clusters, 100 code points
        assertEquals(ScoreInputIssue.NameTooLong, issue(family.repeat(20) + "\uFE0F"))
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
            val repo = RoomHighScoresRepository(db)
            assertEquals(TopTenPolicy.starters, repo.readTopTen())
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
            assertEquals(SaveScoreResult.Saved, repo.save("Alex", 4000))
            expectFailure<android.database.sqlite.SQLiteConstraintException> { sql.execSQL("UPDATE high_scores SET score=-1") }
            assertEquals(4000L, db.scores().readAll().single().score)
        }
    }

    @Test fun initialBoundaryAndInvalidInputsDoNotInsert() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db)
            assertFalse(repo.qualifies(299)); assertTrue(repo.qualifies(300)); assertTrue(repo.qualifies(301))
            assertTrue(db.scores().readAll().isEmpty())
            for ((name, score) in listOf("" to 4000L, "\t" to 4000L, "\u202EА" to 4000L,
                "Я".repeat(21) to 4000L, "ACE" to -1L)) {
                assertTrue(repo.save(name, score) is SaveScoreResult.InvalidInput)
            }
            expectFailure<IllegalArgumentException> { repo.qualifies(-1) }
            assertTrue(db.scores().readAll().isEmpty())
            assertEquals(SaveScoreResult.Saved, repo.save("Alex", 299))
            assertEquals(listOf(HighScore("Alex", 299)), repo.readPersonalTopTen())
            assertEquals(TopTenPolicy.starters, repo.readTopTen())
            assertEquals(SaveScoreResult.Saved, repo.save("Alex", 300))
            assertEquals(HighScore("Alex", 300), repo.readTopTen().last())
            assertEquals(1, db.scores().readAll().size)
            assertEquals(SaveScoreResult.Saved, repo.save("Émile", Long.MAX_VALUE))
            assertEquals(HighScore("Émile", Long.MAX_VALUE), repo.readTopTen().first())
        }
    }

    @Test fun pruningDuplicatesAndStalePreview() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db)
            repeat(10) { assertEquals(SaveScoreResult.Saved, repo.save("Alex", 4000)) }
            assertEquals(10, db.scores().readAll().size)
            assertTrue(repo.readTopTen().all { it == HighScore("Alex", 4000) })
            val old = db.scores().readAll()
            assertEquals(SaveScoreResult.NotQualified, repo.save("New", 4000))
            assertEquals(old, db.scores().readAll())
            assertTrue(repo.qualifies(5000))
            repeat(10) { assertEquals(SaveScoreResult.Saved, repo.save("Better", 6000)) }
            assertEquals(SaveScoreResult.NotQualified, repo.save("Stale", 5000))
            assertEquals(10, db.scores().readAll().size)
            assertTrue(db.scores().readAll().all { it.playerName == "Better" })
        }
    }

    @Test fun concurrentSavesKeepStrongestAndStableEqualUsers() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db)
            coroutineScope { (1..24).map { value -> async(Dispatchers.Default) { repo.save("Alex", 4000L + value) } }.awaitAll() }
            assertEquals((4024L downTo 4015L).toList(), repo.readTopTen().map { it.score })
            assertEquals(10, db.scores().readAll().size)
            val before = db.scores().readAll()
            assertEquals(SaveScoreResult.NotQualified, repo.save("Equal", 4015))
            assertEquals(before, db.scores().readAll())
            assertEquals(10, db.scores().readAll("personal").size)
            assertEquals(repo.readTopTen(), repo.readPersonalTopTen())
        }
    }

    @Test fun observersSeeOnlyCommittedTopTen() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db)
            val a = mutableListOf<List<HighScore>>()
            val b = mutableListOf<List<HighScore>>()
            val readyA = CompletableDeferred<Unit>()
            val readyB = CompletableDeferred<Unit>()
            coroutineScope {
                val first = launch { repo.topTen.onEach { if (!readyA.isCompleted) readyA.complete(Unit) }.take(2).toList(a) }
                val second = launch { repo.topTen.onEach { if (!readyB.isCompleted) readyB.complete(Unit) }.take(2).toList(b) }
                withTimeout(10000) {
                    readyA.await(); readyB.await()
                    assertEquals(SaveScoreResult.Saved, repo.save("Alex", 4000))
                    first.join(); second.join()
                }
            }
            assertEquals(a, b)
            assertEquals(TopTenPolicy.starters, a.first())
            assertEquals(repo.readTopTen(), a.last())
            assertTrue(a.all { it.size == 10 })
        }
    }

    @Test fun failuresAfterInsertAndPruneRollbackAndAllowRetry() = runBlocking {
        withDatabase { db, _ ->
            val normal = RoomHighScoresRepository(db)
            repeat(10) { normal.save("Old", 4000) }
            for (phase in SavePhase.entries) {
                val before = db.scores().readAll()
                val personalBefore = db.scores().readAll("personal")
                var visits = 0
                val broken = RoomHighScoresRepository(db) {
                    if (it == phase && ++visits == 2) throw IOException("injected on personal $phase")
                }
                expectFailure<IOException> { broken.save("New", 5000) }
                assertEquals(personalBefore, db.scores().readAll("personal"))
                assertEquals(before, db.scores().readAll())
                assertEquals(SaveScoreResult.Saved, normal.save("Retry", 5000))
            }
        }
    }

    @Test fun controlledCancellationRollsBackAndSuccessfulCommitReturnsSaved() = runBlocking {
        withDatabase { db, _ ->
            val normal = RoomHighScoresRepository(db)
            normal.save("Old", 4000)
            val before = db.scores().readAll()
            val reached = CompletableDeferred<Unit>()
            val broken = RoomHighScoresRepository(db) { phase ->
                if (phase == SavePhase.AfterPrune) { reached.complete(Unit); awaitCancellation() }
            }
            coroutineScope {
                val operation = launch { broken.save("New", 5000); fail("Cancelled save returned") }
                withTimeout(10000) { reached.await() }
                operation.cancelAndJoin()
                assertTrue(operation.isCancelled)
            }
            assertEquals(before, db.scores().readAll())
            assertEquals(SaveScoreResult.Saved, normal.save("New", 5000))
            assertEquals(HighScore("New", 5000), normal.readTopTen().first())
            assertEquals(normal.readTopTen().take(2), normal.readPersonalTopTen())
        }
    }

    @Test fun invalidStoredDataAndReadFlowErrorsAreExplicit() = runBlocking {
        withDatabase { db, _ ->
            val repo = RoomHighScoresRepository(db)
            db.scores().insert(UserScoreEntity(playerName = "", score = 4000))
            expectFailure<IllegalStateException> { repo.readTopTen() }
            expectFailure<IllegalStateException> { repo.topTen.first() }
            db.openHelper.writableDatabase.execSQL("DELETE FROM high_scores")
            assertEquals(TopTenPolicy.starters, repo.readTopTen())
            db.openHelper.writableDatabase.execSQL("DROP TABLE high_scores")
            expectFailure<android.database.sqlite.SQLiteException> { repo.readTopTen() }
            expectFailure<android.database.sqlite.SQLiteException> { repo.topTen.first() }
        }
    }

    @Test fun reopenRetainsOrderAndIdsAreNotReusedAfterDeletion() = runBlocking {
        withDatabase { db, file ->
            val repo = RoomHighScoresRepository(db)
            repo.save("Alfa", 4000); repo.save("Beta", 4000)
            val old = db.scores().readAll()
            val largestId = old.maxOf { it.id }
            // Delete the largest ID in this isolated fixture to prove AUTOINCREMENT, not MAX(id)+1.
            db.scores().prune(listOf(old.first().id))
            repo.save("  E\u0301ва 李🌻  ", 4000)
            assertEquals("Éва 李🌻", db.scores().readAll().last().playerName)
            assertTrue(db.scores().readAll().last().id > largestId)
            val expected = repo.readTopTen()
            val expectedRows = db.scores().readAll()
            db.close()
            val reopened = HighScoresStorage.openDatabase(context, file)
            try {
                assertEquals(expectedRows, reopened.scores().readAll())
                assertEquals(expected, RoomHighScoresRepository(reopened).readTopTen())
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
                val repo = RoomHighScoresRepository(db)
                assertEquals(SaveScoreResult.Saved, repo.save("Alex", 4000))
                assertEquals(HighScore("Alex", 4000), repo.readTopTen().first())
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
