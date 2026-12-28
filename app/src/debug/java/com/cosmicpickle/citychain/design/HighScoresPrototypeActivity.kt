package com.cosmicpickle.citychain.design

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.LongestName
import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.data.statistics.ModeStatistics
import com.cosmicpickle.citychain.data.statistics.PlayerProgress
import com.cosmicpickle.citychain.data.statistics.AchievementProgress
import com.cosmicpickle.citychain.data.statistics.ExperienceRules
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.scores.AchievementsContent
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import kotlinx.coroutines.flow.flowOf

internal object HighScoresFixtures {
    val longHistory = fixture(List(500) { it + 1 })
    val populated = fixture(listOf(14, 21, 17, 32, 24, 58, 42, 69, 37, 51))

    fun progressFixture(xp: Long, largeCounts: Boolean = false) = fixture(listOf(14, 22, 30, 18), PlayerProgress(
        totalXp = xp,
        achievements = mapOf(
            "cities_1000" to AchievementProgress(720),
            "no_borders" to AchievementProgress(30),
            "easy_wins_10" to AchievementProgress(9),
            "survival_wins_10" to AchievementProgress(3),
            "brevity" to AchievementProgress(15, true),
            "first_step" to AchievementProgress(1, true),
            "country_expert" to AchievementProgress(9),
        ),
        earnedOrder = listOf("brevity", "first_step"),
        modeStatistics = mapOf(
            Difficulty.Easy to ModeStatistics(starts = if (largeCounts) Long.MAX_VALUE else 5, wins = 3,
                points = 21_500, activeNanos = 4_908_000_000_000L, cities = 142),
            Difficulty.Medium to ModeStatistics(starts = 18, wins = 9, points = 46_500,
                activeNanos = 11_700_000_000_000L, cities = 264, noLifeLossWins = 4),
            Difficulty.Hard to ModeStatistics(starts = 12, wins = 5, points = 55_800,
                activeNanos = 16_200_000_000_000L, cities = 314, damage = 38_400, attacks = 165, matches = 76,
                endingShields = 7, lengthShields = 8, countryShields = 4,
                shieldRemovalNanos = 1_577_000_000_000L, timedShieldCount = 19),
        ),
    ))

    private fun fixture(lengths: List<Int>, snapshot: PlayerProgress = PlayerProgress()) = object : ChainStatistics {
        override fun history() = flowOf(lengths)
        override val countries = flowOf(mapOf("PL" to 12L, "DE" to 7L, "UA" to 16L, "US" to 3L))
        override val milestones = flowOf(Milestones(69, 950_000_000L, 12,
            LongestName("1", "ru", "Петропавловск-Камчатский", 23), 5200, 19210.0))
        override val progress = flowOf(snapshot)
        override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) =
            error("Read-only statistics fixture")
    }
}

class HighScoresPrototypeActivity : ComponentActivity() {
    var lastEvent: String? = null
        private set

    private fun event(value: String) {
        lastEvent = value
        Log.i("HighScoresPrototype", value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val fixture = intent.getStringExtra("fixture")
        val initialPage = intent.getIntExtra("page", 0).coerceIn(0, 1)
        val sampleLevel = intent.getIntExtra("level", 50).coerceIn(1, 100)
        val experience = ExperienceRules.from(resources)
        val sampleXp = intent.getLongExtra("xp", -1).takeIf { it >= 0 }
            ?: (experience.thresholds[sampleLevel - 1] + if (sampleLevel < 100) 500 else 0)
        setContent {
            val language = GameLanguage.fromCode(intent.getStringExtra("language") ?: "ru") ?: GameLanguage.Russian
            var theme by remember { mutableStateOf(AppThemeMode.entries.firstOrNull { it.code == intent.getStringExtra("theme") } ?: AppThemeMode.Default) }
            CompositionLocalProvider(LocalGameLanguage provides language,
                LocalGamePresentation provides GamePresentationProfiles.production.require(language)) {
                CityGameTheme(theme, { theme = theme.next() }) {
                    if (fixture == "icons") ProgressIconGallery()
                    else AchievementsContent(onBack = { event("Back"); finish() },
                        statistics = when (fixture) {
                            "long-history" -> HighScoresFixtures.longHistory
                            "empty" -> null
                            "mixed", "large-progress" -> HighScoresFixtures.progressFixture(sampleXp, fixture == "large-progress")
                            else -> HighScoresFixtures.populated
                        }, onClear = { event("Clear") }, initialPage = initialPage)
                }
            }
        }
    }
}
