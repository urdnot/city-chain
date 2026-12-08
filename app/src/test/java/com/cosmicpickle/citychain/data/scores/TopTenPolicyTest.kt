package com.cosmicpickle.citychain.data.scores

import org.junit.Assert.*
import org.junit.Test

class TopTenPolicyTest {
    private val general = TopTenPolicy(testStarters)
    @Test fun invalidStarterResourcesAreRejectedBeforePairing() {
        val names = Array(10) { "Name" }
        val scores = IntArray(10) { 1 }
        fun invalid(resource: String, labels: Array<String>, values: IntArray) {
            val error = assertThrows(IllegalArgumentException::class.java) {
                HighScoresStorage.starterRecords(labels, values)
            }
            assertTrue(error.message.orEmpty().contains(resource))
        }
        invalid("general_record_names", names.take(9).toTypedArray(), scores)
        invalid("general_record_names", names.clone().apply { this[3] = " " }, scores)
        invalid("general_record_scores", names, scores.copyOf(11))
        invalid("general_record_scores", names, scores.clone().apply { this[5] = 0 })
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

    @Test fun exactStartersAndQualificationBoundary() {
        val expected = listOf("ACE" to 21000L, "GEO" to 18000L, "MAX" to 15600L, "ATLAS" to 13200L,
            "NOVA" to 10800L, "FOX" to 9000L, "SKY" to 7200L, "ZEN" to 5400L, "BOT" to 3600L, "ROO" to 1800L)
        assertEquals(expected.map { HighScore(it.first, it.second) }, general.board(emptyList()))
        assertFalse(general.qualifies(emptyList(), 1799))
        assertTrue(general.qualifies(emptyList(), 1800))
        assertTrue(general.qualifies(emptyList(), 1801))
        assertThrows(IllegalArgumentException::class.java) { general.qualifies(emptyList(), -1) }
        assertThrows(UnsupportedOperationException::class.java) { (testStarters as MutableList).clear() }
    }

    @Test fun userBeforeSeedAndOlderUserFirstWithoutNameDeduplication() {
        val users = listOf(UserScore(2, HighScore("BETA", 21000)), UserScore(1, HighScore("ALFA", 21000)),
            UserScore(3, HighScore("ALFA", 21000)))
        val before = users.toList()
        assertEquals(listOf("ALFA", "BETA", "ALFA", "ACE"), general.board(users).take(4).map { it.playerName })
        assertEquals(listOf(1L, 2L, 3L, null), general.ranked(users).take(4).map { it.userId })
        assertEquals(before, users)
        assertEquals("ALEX", general.board(listOf(UserScore(4, HighScore("ALEX", 1800)))).last().playerName)
    }

    @Test fun fullUserBoardRejectsEqualAndLongComparisonDoesNotOverflow() {
        val users = (1L..10).map { UserScore(it, HighScore("ACE", 24000)) }
        assertFalse(general.qualifies(users, 24000))
        assertTrue(general.qualifies(users, 24001))
        assertTrue(general.qualifies(users, Long.MAX_VALUE))
        val high = UserScore(Long.MAX_VALUE, HighScore("MAX", Long.MAX_VALUE))
        assertEquals(high.record, general.board(users + high).first())
        assertFalse(general.qualifies(List(10) { UserScore(it + 1L, HighScore("MAX", Long.MAX_VALUE)) }, Long.MAX_VALUE))
    }

    @Test fun personalUsesOnlyPositiveUserScoresAndKeepsOlderTies() {
        val personal = TopTenPolicy(emptyList())
        assertFalse(personal.qualifies(emptyList(), 0))
        assertTrue(personal.qualifies(emptyList(), 1))
        val users = (1L..10).map { UserScore(it, HighScore("Same", 1799)) }
        assertFalse(personal.qualifies(users, 1799))
        assertTrue(personal.qualifies(users, 1800))
        val ranked = personal.ranked(users.reversed() + UserScore(11, HighScore("Best", Long.MAX_VALUE)))
        assertEquals(listOf(11L) + (1L..9L), ranked.map { it.userId })
    }

    @Test fun invalidStoredRowsFailInsteadOfDisappearing() {
        assertThrows(IllegalStateException::class.java) { general.board(listOf(UserScore(1, HighScore("", 24000)))) }
        assertThrows(IllegalStateException::class.java) { general.board(listOf(UserScore(1, HighScore("ACE", -1)))) }
    }
}
