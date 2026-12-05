package com.example.citygame.design

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.citygame.domain.scoring.ScoreBooster
import com.example.citygame.ui.game.GameContent
import com.example.citygame.ui.game.ScoreBar
import com.example.citygame.ui.theme.CityGameTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScoreBarPresentationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun fullBarStillAnnouncesActualBalance() {
        ui.setContent { CityGameTheme { ScoreBar(7250, 6600) } }
        ui.onNodeWithTag("game-score")
            .assertContentDescriptionEquals("Очки: 7\u00a0250 из 6\u00a0600")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(1f, 0f..1f)))
    }

    @Test fun browsingEarlierMovesKeepsHeaderAndMultiplierInPlace() {
        val state = GameFixtures.state("history-scroll")
        ui.setContent {
            GameContent(state, {}, {}, {}, {}, {}, scoreTarget = 6600, booster = ScoreBooster())
        }
        fun bounds(tag: String) = ui.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val header = bounds("game-score")
        val ring = bounds("score-booster")
        ui.onNodeWithTag("game-history").performScrollToIndex(0)
        ui.onNodeWithTag("move-0").assertIsDisplayed()
        assertEquals(header, bounds("game-score"))
        assertEquals(ring, bounds("score-booster"))
    }
}
