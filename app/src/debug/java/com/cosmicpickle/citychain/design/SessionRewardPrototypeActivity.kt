package com.cosmicpickle.citychain.design

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.SessionRewardScreen
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.theme.CityGameTheme

class SessionRewardPrototypeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val language = GameLanguage.fromCode(intent.getStringExtra("language").orEmpty()) ?: GameLanguage.Russian
        val numbers = intent.getIntArrayExtra("achievements")?.toSet().orEmpty()
        val ids = achievementCatalog.filter { it.number in numbers }.map { it.id }
        val outcome = SessionOutcome.entries.firstOrNull { it.name == intent.getStringExtra("outcome") }
            ?: SessionOutcome.Victory
        val score = when (outcome) {
            SessionOutcome.Victory -> 5_000L
            SessionOutcome.Defeat -> 2_450L
            SessionOutcome.Completed -> 600L
        }
        val base = score / 5
        val bonuses = if (outcome == SessionOutcome.Victory) listOf(
            XpBonusAward(XpBonus.Country, 2, 150), XpBonusAward(XpBonus.SameLetter, 1, 100),
            XpBonusAward(XpBonus.LongNames, 1, 100), XpBonusAward(XpBonus.Independence, 1, 70),
            XpBonusAward(XpBonus.Lightning, 2, 100),
        ) else if (outcome == SessionOutcome.Defeat) listOf(
            XpBonusAward(XpBonus.Alphabet, 1, 100), XpBonusAward(XpBonus.Brevity, 1, 70),
        ) else emptyList()
        val victory = 100L.takeIf { outcome == SessionOutcome.Victory }
        val total = base + bonuses.sumOf { it.xp } + (victory ?: 0)
        val rules = ExperienceRules.from(resources)
        val priorXp = when {
            intent.getBooleanExtra("maximumLevel", false) -> rules.thresholds.last() - 100
            intent.getBooleanExtra("multipleLevels", false) -> rules.thresholds[9] - 100
            else -> rules.thresholds[9] - 920
        }
        val result = SessionResults("preview", score, outcome,
            SessionReward(score, outcome, base, bonuses, victory, total), priorXp, priorXp + total, ids)
        setContent {
            var theme by remember {
                mutableStateOf(AppThemeMode.entries.firstOrNull { it.code == intent.getStringExtra("theme") }
                    ?: AppThemeMode.Default)
            }
            CompositionLocalProvider(LocalGameLanguage provides language,
                LocalGamePresentation provides GamePresentationProfiles.production.require(language)) {
                CityGameTheme(theme, { theme = theme.next() }) {
                    SessionRewardScreen(result, Difficulty.Easy, ::finish,
                        animate = intent.getBooleanExtra("animate", false))
                }
            }
        }
    }
}
