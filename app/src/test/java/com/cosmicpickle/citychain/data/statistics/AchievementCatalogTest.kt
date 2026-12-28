package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AchievementCatalogTest {
    @Test fun onlySixCatalogEntriesGrantStartingResources() {
        assertEquals(mapOf(
            (6 to "level_10") to StartingReward.TextHint,
            (7 to "level_50") to StartingReward.Joker,
            (10 to "no_borders") to StartingReward.Skip,
            (31 to "easy_change_of_course") to StartingReward.ChangeLetter,
            (35 to "survival_wins_10") to StartingReward.Life,
            (45 to "battle_wins_10") to StartingReward.Life,
        ), achievementCatalog.filter { it.reward != null }.associate { (it.number to it.id) to it.reward })
        assertEquals(51, achievementCatalog.count { it.reward == null })
    }

    @Test fun onlyNewlyCompletedGoalsAppearInCatalogOrder() {
        val before = mapOf(
            "first_step" to AchievementProgress(1, true),
            "cities_1000" to AchievementProgress(999),
            "wins_10" to AchievementProgress(49),
        )
        val after = before + mapOf(
            "cities_1000" to AchievementProgress(1000, true),
            "wins_10" to AchievementProgress(50, true),
            "wins_100" to AchievementProgress(50),
        )
        assertEquals(listOf("wins_10", "cities_1000"), newlyEarnedAchievementIds(before, 2, after, 2))
        assertTrue(newlyEarnedAchievementIds(after, 2, after, 3).isEmpty())
        assertEquals(listOf("first_step"), newlyEarnedAchievementIds(emptyMap(), 1, before, 1))
    }

    @Test fun levelAwardsFollowEveryThresholdAndIgnorePreviousLevels() {
        fun changes(from: Int, to: Int) = newlyEarnedAchievementIds(emptyMap(), from, emptyMap(), to)
        assertEquals(listOf("level_10", "level_50"), changes(9, 50))
        assertEquals(listOf("level_100"), changes(50, 100))
        assertEquals(listOf("level_50", "level_100"), changes(12, 100))
        assertTrue(changes(100, 100).isEmpty())
    }

    @Test fun oneSessionKeepsCatalogOrderAcrossLevelAndCityAwards() {
        val before = mapOf("first_step" to AchievementProgress(1, true))
        val after = before + mapOf(
            "brevity" to AchievementProgress(15, true),
            "cities_1000" to AchievementProgress(1000, true),
        )
        val awards = newlyEarnedAchievementIds(before, 9, after, 50)
        assertEquals(listOf("cities_1000", "level_10", "level_50", "brevity"), awards)
        val page = PlayerProgress(achievements = after, earnedOrder = awards + "first_step")
        assertEquals(awards + "first_step", page.cards(50).filter { it.state == AchievementState.Earned }
            .map { it.definition.id })
        assertTrue(newlyEarnedAchievementIds(after, 50, after, 50).isEmpty())
    }

    @Test fun catalogAndArtwork() {
        assertEquals((1..57).toList(), achievementCatalog.map { it.number })
        assertEquals(57, achievementCatalog.distinctBy { it.id }.size)
        assertEquals(57, achievementCatalog.distinctBy { it.icon }.size)
        assertEquals(listOf(7, 24, 26), AchievementKind.entries.map { k -> achievementCatalog.count { it.kind == k } })
        assertEquals("- 50 100 1000 3 10 50 100 5 50 10 10 25 100 30 50 20 100 200 15 5 10 15 5 3 - 30 10 60 25000 - - 5 - 30 15 - 10 60 50 150 300 1000 - 10 50 100 3 15 50 20 20 20 3 75 200 1000",
            achievementCatalog.joinToString(" ") { it.goal?.toString() ?: "-" })
        achievementCatalog.forEach { item ->
            val expectedKind = when (item.number) {
                1, 26, 31, 32, 34, 37, 44 -> AchievementKind.Binary
                in 2..8, 10, 14, 18, 19, 27, 28, 35, 36, 45, 46, 47, 51, 52, 53, 55, 56, 57 ->
                    AchievementKind.Cumulative
                else -> AchievementKind.Record
            }
            assertEquals(item.id, expectedKind, item.kind)
            val mode = when (item.number) {
                in 1..25 -> null
                in 26..33 -> Difficulty.Easy
                in 34..43 -> Difficulty.Medium
                else -> Difficulty.Hard
            }
            assertEquals(mode, item.metric.mode)
            val name = "ic_achievement_${item.id}"
            assertEquals(R.string::class.java.getField("ach_${item.id}").getInt(null), item.title)
            assertEquals(R.string::class.java.getField("ach_${item.id}_rule").getInt(null), item.description)
            assertEquals(R.drawable::class.java.getField(name).getInt(null), item.icon)
            assertTrue(File("src/main/res/drawable/$name.xml").isFile)
        }
    }

    @Test fun translatedNamesAndConditions() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for ((suffix, hidden) in mapOf("" to "Hidden achievement", "-ru" to "Скрытое достижение", "-uk" to "Приховане досягнення")) {
            val strings = parser.parse(File("src/main/res/values$suffix/achievements.xml")).getElementsByTagName("string")
            val texts = (0 until strings.length).associate { i ->
                val node = strings.item(i) as Element
                node.getAttribute("name") to node.textContent
            }
            assertEquals(hidden, texts["ach_hidden"])
            for (item in achievementCatalog) {
                val key = "ach_${item.id}"
                assertFalse(texts[key].isNullOrBlank())
                val template = texts.getValue("${key}_rule")
                assertTrue(template.isNotBlank())
                val rendered = String.format(template, *item.arguments().toTypedArray())
                val expected = when (item.number) {
                    9 -> listOf(5L, 3L)
                    31 -> listOf(3L)
                    32 -> listOf(15_000L)
                    else -> item.arguments()
                }
                expected.forEach { assertTrue("$key$suffix: $rendered", it.toString() in rendered) }
                assertEquals(item.arguments().size, Regex("%[12]\\$"+"s").findAll(template).count())
            }
        }
    }
}
