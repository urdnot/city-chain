package com.cosmicpickle.citychain.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.domain.model.BattleShield
import com.cosmicpickle.citychain.ui.game.ShieldDestruction
import com.cosmicpickle.citychain.ui.game.ShieldDestructionDurationMillis
import com.cosmicpickle.citychain.ui.game.ShieldDestructionHost
import com.cosmicpickle.citychain.ui.game.VisibleBattleShield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ShieldDestructionTest {
    private val duration = object : MotionDurationScale {
        override var scaleFactor = 1f
    }

    @get:Rule val ui = createComposeRule(effectContext = duration)

    @Test fun pulseStartsAtTheOldBoundsGrowsAndPlaysOnlyOnce() {
        val destruction = fixture()
        val shield = ui.onNodeWithTag("shield-destruction", useUnmergedTree = true)
        ui.mainClock.autoAdvance = false
        ui.runOnIdle { destruction.applyRemoval(2) }
        ui.mainClock.advanceTimeBy(48)
        shield.assertIsDisplayed()
        val start = shield.fetchSemanticsNode().boundsInRoot
        assertEquals(80f, start.left, 1f)
        assertEquals(100f, start.top, 1f)
        assertEquals(36f, start.width, 2f)
        ui.mainClock.advanceTimeBy(ShieldDestructionDurationMillis.toLong() / 2)
        val middle = shield.fetchSemanticsNode().boundsInRoot
        assertEquals(start.center.x, middle.center.x, 1f)
        assertEquals(start.center.y, middle.center.y, 1f)
        assertTrue(middle.width > start.width * 2)
        ui.mainClock.advanceTimeBy(ShieldDestructionDurationMillis.toLong())
        shield.assertDoesNotExist()
        ui.runOnIdle { destruction.applyRemoval(2) }
        ui.mainClock.advanceTimeByFrame()
        shield.assertDoesNotExist()
    }

    @Test fun disabledMotionDiscardsTheEffectImmediately() {
        duration.scaleFactor = 0f
        val destruction = fixture()
        ui.runOnIdle { destruction.applyRemoval(2) }
        ui.waitForIdle()
        assertTrue(destruction.effects.isEmpty())
        ui.onNodeWithTag("shield-destruction", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun fixture(): ShieldDestruction {
        val destruction = ShieldDestruction(1)
        ui.setContent {
            ShieldDestructionHost(destruction, Modifier.size(240.dp)) {
                Spacer(Modifier.size(1.dp))
            }
        }
        ui.waitForIdle()
        ui.runOnIdle {
            destruction.visible[1] = VisibleBattleShield(BattleShield.Ending('а'), Offset(80f, 100f),
                IntSize(36, 27), .17f, compact = true)
        }
        return destruction
    }
}
