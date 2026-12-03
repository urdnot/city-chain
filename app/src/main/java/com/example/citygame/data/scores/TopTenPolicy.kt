package com.example.citygame.data.scores

import java.util.Collections

internal data class UserScore(val id: Long, val record: HighScore)
internal data class RankedScore(val record: HighScore, val userId: Long?, val order: Long)

internal object TopTenPolicy {
    const val LIMIT = 10
    val starters: List<HighScore> = Collections.unmodifiableList(listOf(
        HighScore("ACE", 3500), HighScore("GEO", 3000), HighScore("MAX", 2600),
        HighScore("ATLAS", 2200), HighScore("NOVA", 1800), HighScore("FOX", 1500),
        HighScore("SKY", 1200), HighScore("ZEN", 900), HighScore("BOT", 600), HighScore("ROO", 300),
    ))

    fun ranked(users: List<UserScore>, seeds: List<HighScore> = starters): List<RankedScore> {
        validate(users)
        val rows = users.map { RankedScore(it.record, it.id, it.id) } +
            seeds.mapIndexed { index, score -> RankedScore(score, null, index.toLong()) }
        return rows.sortedWith(compareByDescending<RankedScore> { it.record.score }
            .thenBy { if (it.userId != null) 0 else 1 }.thenBy { it.order }).take(LIMIT)
    }

    fun board(users: List<UserScore>, seeds: List<HighScore> = starters): List<HighScore> =
        Collections.unmodifiableList(ranked(users, seeds).map { it.record })

    fun qualifies(users: List<UserScore>, score: Long, seeds: List<HighScore> = starters): Boolean {
        require(score >= 0) { "Score must be nonnegative" }
        validate(users)
        // New users follow equal existing users but precede equal starters, without maxId+1.
        return score > 0 && users.count { it.record.score >= score } + seeds.count { it.score > score } < LIMIT
    }

    private fun validate(users: List<UserScore>) {
        check(users.all { it.id > 0 && HighScoreValidation.validate(it.record.playerName, it.record.score) == null }) {
            "Invalid stored high score"
        }
        check(users.map { it.id }.toSet().size == users.size) { "Duplicate high score ID" }
    }
}
