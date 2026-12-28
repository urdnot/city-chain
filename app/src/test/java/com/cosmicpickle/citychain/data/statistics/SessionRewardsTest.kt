package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test

internal val sessionXpTestRules = SessionXpRules(
    XpRate(1, 5), 10, 100,
    mapOf(Difficulty.Easy to XpRate(1, 1), Difficulty.Medium to XpRate(6, 5), Difficulty.Hard to XpRate(13, 10)),
    mapOf(
        XpBonus.Country to XpBonusRule(75, 5, true),
        XpBonus.World to XpBonusRule(150, 5, true),
        XpBonus.Capitals to XpBonusRule(150, 10, false),
        XpBonus.Metropolises to XpBonusRule(100, 10, false),
        XpBonus.SmallTowns to XpBonusRule(150, 10, false),
        XpBonus.SameLetter to XpBonusRule(100, 5, true),
        XpBonus.Alphabet to XpBonusRule(100, 15, false),
        XpBonus.LongNames to XpBonusRule(100, 5, false),
        XpBonus.Brevity to XpBonusRule(75, 5, false),
        XpBonus.Independence to XpBonusRule(75, 10, true),
        XpBonus.Lightning to XpBonusRule(50, 5, true),
        XpBonus.Unstoppable to XpBonusRule(75, 3, true),
        XpBonus.Excellence to XpBonusRule(150, 1, true),
    ),
    1_000_000, 10_000, 10, 4, 5,
    mapOf("PL" to XpContinent.Europe, "JP" to XpContinent.Asia, "EG" to XpContinent.Africa,
        "AU" to XpContinent.Oceania, "US" to XpContinent.Americas, "BR" to XpContinent.Americas),
    ExperienceRules(1000, 1, 100, 1.03, 1.02, 50, 100),
)

class SessionRewardsTest {
    private val rules = sessionXpTestRules
    private val neutral = XpAnswer(nameLetters = 5, independent = null, answerNanos = null, hit = false)

    @Test fun victoryRowsAddExactlyToTheRoundedTotal() {
        val progress = SessionBonusProgress(counts = mapOf(XpBonus.SameLetter to 2))
        val awards = Difficulty.entries.map {
            rules.reward(4_049, it, SessionOutcome.Victory, progress, null, Milestones())
        }
        assertEquals(listOf(1100L, 1320L, 1430L), awards.map { it.totalXp })
        assertEquals(listOf(100L, 320L, 430L), awards.map { it.victoryXp })
        for (award in awards) assertEquals(
            award.totalXp, award.baseXp + award.bonuses.sumOf { it.xp } + award.victoryXp!!
        )
        for (outcome in listOf(SessionOutcome.Defeat, SessionOutcome.Completed)) {
            val award = rules.reward(4_049, Difficulty.Hard, outcome, progress, null, Milestones())
            assertEquals(1000L, award.totalXp)
            assertNull(award.victoryXp)
        }
    }

    @Test fun streaksDoNotOverlapAndAreRoundedAfterAggregation() {
        val answer = neutral.copy(country = "PL", lastLetter = 'a', independent = true)
        var progress = SessionBonusProgress()
        repeat(5) { progress = progress.accept(answer, rules) }
        assertEquals(70L, progress.rows().getValue(XpBonus.Country).xp)
        repeat(14) { progress = progress.accept(answer, rules) }
        assertEquals(1, progress.rows().getValue(XpBonus.Independence).count)
        progress = progress.accept(answer, rules)
        assertEquals(2, progress.rows().getValue(XpBonus.Independence).count)
        assertEquals(150L, progress.rows().getValue(XpBonus.Independence).xp)
        assertEquals(4, progress.rows().getValue(XpBonus.SameLetter).count)
        progress = SessionBonusProgress().add(answer, 4).interrupt().add(answer, 4)
        assertTrue(progress.rows().isEmpty())
    }

    @Test fun geographyAndLengthUseInclusiveCountsAndKnownPopulation() {
        val marked = neutral.copy(capital = true, population = 1_000_000, nameLetters = 10)
        var progress = SessionBonusProgress().add(marked, 4)
        assertTrue(progress.rows().isEmpty())
        progress = progress.add(marked, 1)
        assertEquals(setOf(XpBonus.LongNames), progress.rows().keys)
        progress = progress.add(marked, 4)
        assertEquals(setOf(XpBonus.LongNames), progress.rows().keys)
        progress = progress.add(marked, 11)
        assertEquals(setOf(XpBonus.LongNames, XpBonus.Capitals, XpBonus.Metropolises), progress.rows().keys)
        assertEquals(1, progress.rows().getValue(XpBonus.Capitals).count)
        progress = progress.add(neutral.copy(population = 9_999, nameLetters = 4), 5)
        assertEquals(70L, progress.rows().getValue(XpBonus.Brevity).xp)
        progress = progress.add(neutral.copy(population = 9_999), 4).add(neutral.copy(population = 10_000), 2)
            .add(neutral.copy(population = 0), 2).add(neutral, 2)
        assertFalse(XpBonus.SmallTowns in progress.rows())
        assertEquals(150L, progress.add(neutral.copy(population = 1), 1).rows().getValue(XpBonus.SmallTowns).xp)
    }

    @Test fun worldSetsAndAlphabetCountDistinctGroupsAndLetters() {
        val codes = listOf("PL", "JP", "EG", "AU", "US", "BR")
        var progress = SessionBonusProgress()
        for (code in codes + codes.take(3)) progress = progress.accept(neutral.copy(country = code), rules)
        assertEquals(1, progress.rows().getValue(XpBonus.World).count)
        progress = progress.accept(neutral.copy(country = "AU"), rules)
        assertEquals(2, progress.rows().getValue(XpBonus.World).count)
        for (letter in 'a'..'n') progress = progress.accept(neutral.copy(firstLetter = letter), rules)
        assertFalse(XpBonus.Alphabet in progress.rows())
        assertEquals(100L, progress.accept(neutral.copy(firstLetter = 'o'), rules).rows().getValue(XpBonus.Alphabet).xp)
    }

    @Test fun fastAnswersAndDamageTestActualBoundaries() {
        val fast = neutral.copy(independent = true, answerNanos = 4_999_999_999)
        var progress = SessionBonusProgress().add(fast, 4)
            .add(fast.copy(answerNanos = 5_000_000_000), 2)
            .add(fast.copy(independent = false), 2).interrupt()
        assertFalse(XpBonus.Lightning in progress.rows())
        progress = progress.accept(fast, rules)
        assertEquals(50L, progress.rows().getValue(XpBonus.Lightning).xp)
        val hit = neutral.copy(hit = true)
        progress = progress.add(hit, 2).accept(neutral, rules).add(hit, 2)
        assertFalse(XpBonus.Unstoppable in progress.rows())
        assertEquals(70L, progress.accept(hit, rules).rows().getValue(XpBonus.Unstoppable).xp)
    }

    @Test fun eachExistingRecordCanAwardOnce() {
        val name = LongestName("1", "en", "Example", 7)
        val after = Milestones(13, 30, 7, name.copy(letters = 8), 500, 300.0)
        val before = Milestones(12, 31, 6, name, 400, 290.0)
        val progress = SessionBonusProgress()
        assertTrue(progress.awards(rules, Milestones(), after).isEmpty())
        assertTrue(progress.awards(rules, after, after).isEmpty())
        assertEquals(XpBonusAward(XpBonus.Excellence, 6, 900), progress.awards(rules, before, after).single())
    }

    private fun SessionBonusProgress.add(answer: XpAnswer, count: Int) =
        (1..count).fold(this) { current, _ -> current.accept(answer, rules) }

    private fun SessionBonusProgress.rows() = awards(rules, null, Milestones()).associateBy { it.type }
}
