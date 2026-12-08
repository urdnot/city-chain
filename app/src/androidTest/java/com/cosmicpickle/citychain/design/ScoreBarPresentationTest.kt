package com.cosmicpickle.citychain.design

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.ui.game.GameContent
import com.cosmicpickle.citychain.ui.game.barLabels
import com.cosmicpickle.citychain.ui.game.scoreBarStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertTrue
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScoreBarPresentationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun labelsShrinkBeforeWrappingAndKeepAllDigits() {
        ui.setContent {
            CityGameTheme {
                val measure = rememberTextMeasurer()
                val style = scoreBarStyle()
                fun labels(width: Int, amount: String, scale: Float = 1f) =
                    measure.barLabels(width, Density(1f, scale), style, "Points", amount)
                val short = "4 290 / 6 600"
                val wide = labels(600, short)
                assertEquals(18f, wide.title.layoutInput.style.fontSize.value, 0f)
                assertTrue(wide.saved > 0)
                val narrow = labels(wide.title.size.width + wide.amount.size.width + 31, short)
                assertTrue(narrow.title.layoutInput.style.fontSize.value < 18f)
                assertEquals(narrow.left.y, narrow.right.y, 1f)
                val long = "9 223 372 036 854 775 807 / 6 600"
                val wrapped = labels(240, long, 1.5f)
                assertEquals(14f, wrapped.amount.layoutInput.style.fontSize.value, 0f)
                assertEquals(long, wrapped.amount.layoutInput.text.text)
                assertTrue(wrapped.right.y >= wrapped.left.y + wrapped.title.size.height)
                assertTrue(wrapped.right.y + wrapped.amount.size.height <= wrapped.height)
                assertTrue(!wrapped.amount.hasVisualOverflow)
            }
        }
        ui.waitForIdle()
    }

    @Test fun fullBarStillAnnouncesActualBalance() {
        ui.setContent { GameContent(GameFixtures.state("ready").copy(score = 7250), {}, {}, {}, {}, {}, scoreTarget = 6600) }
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
