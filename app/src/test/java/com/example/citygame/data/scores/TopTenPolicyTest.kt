package com.example.citygame.data.scores

import org.junit.Assert.*
import org.junit.Test

class TopTenPolicyTest {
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
        val expected = listOf("ACE" to 3500L, "GEO" to 3000L, "MAX" to 2600L, "ATLAS" to 2200L,
            "NOVA" to 1800L, "FOX" to 1500L, "SKY" to 1200L, "ZEN" to 900L, "BOT" to 600L, "ROO" to 300L)
        assertEquals(expected.map { HighScore(it.first, it.second) }, TopTenPolicy.board(emptyList()))
        assertFalse(TopTenPolicy.qualifies(emptyList(), 299))
        assertTrue(TopTenPolicy.qualifies(emptyList(), 300))
        assertTrue(TopTenPolicy.qualifies(emptyList(), 301))
        assertThrows(IllegalArgumentException::class.java) { TopTenPolicy.qualifies(emptyList(), -1) }
        assertThrows(UnsupportedOperationException::class.java) { (TopTenPolicy.starters as MutableList).clear() }
    }

    @Test fun userBeforeSeedAndOlderUserFirstWithoutNameDeduplication() {
        val users = listOf(UserScore(2, HighScore("BETA", 3500)), UserScore(1, HighScore("ALFA", 3500)),
            UserScore(3, HighScore("ALFA", 3500)))
        val before = users.toList()
        assertEquals(listOf("ALFA", "BETA", "ALFA", "ACE"), TopTenPolicy.board(users).take(4).map { it.playerName })
        assertEquals(listOf(1L, 2L, 3L, null), TopTenPolicy.ranked(users).take(4).map { it.userId })
        assertEquals(before, users)
        assertEquals("ALEX", TopTenPolicy.board(listOf(UserScore(4, HighScore("ALEX", 300)))).last().playerName)
    }

    @Test fun fullUserBoardRejectsEqualAndLongComparisonDoesNotOverflow() {
        val users = (1L..10).map { UserScore(it, HighScore("ACE", 4000)) }
        assertFalse(TopTenPolicy.qualifies(users, 4000))
        assertTrue(TopTenPolicy.qualifies(users, 4001))
        assertTrue(TopTenPolicy.qualifies(users, Long.MAX_VALUE))
        val high = UserScore(Long.MAX_VALUE, HighScore("MAX", Long.MAX_VALUE))
        assertEquals(high.record, TopTenPolicy.board(users + high).first())
        assertFalse(TopTenPolicy.qualifies(List(10) { UserScore(it + 1L, HighScore("MAX", Long.MAX_VALUE)) }, Long.MAX_VALUE))
    }

    @Test fun personalUsesOnlyPositiveUserScoresAndKeepsOlderTies() {
        val seeds = emptyList<HighScore>()
        assertFalse(TopTenPolicy.qualifies(emptyList(), 0, seeds))
        assertTrue(TopTenPolicy.qualifies(emptyList(), 1, seeds))
        val users = (1L..10).map { UserScore(it, HighScore("Same", 299)) }
        assertFalse(TopTenPolicy.qualifies(users, 299, seeds))
        assertTrue(TopTenPolicy.qualifies(users, 300, seeds))
        val ranked = TopTenPolicy.ranked(users.reversed() + UserScore(11, HighScore("Best", Long.MAX_VALUE)), seeds)
        assertEquals(listOf(11L) + (1L..9L), ranked.map { it.userId })
    }

    @Test fun invalidStoredRowsFailInsteadOfDisappearing() {
        assertThrows(IllegalStateException::class.java) { TopTenPolicy.board(listOf(UserScore(1, HighScore("", 4000)))) }
        assertThrows(IllegalStateException::class.java) { TopTenPolicy.board(listOf(UserScore(1, HighScore("ACE", -1)))) }
    }
}
