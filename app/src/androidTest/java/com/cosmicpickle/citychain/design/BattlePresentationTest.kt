package com.cosmicpickle.citychain.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.ui.game.*
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BattlePresentationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun shieldAnchorsAreStableAndHealthIsIndependentOfScore() {
        val shields = listOf(BattleShield.Ending('а'), BattleShield.Length(7, 2), BattleShield.Country())
        fun battle(health: Int, removed: Int, progress: Int = 0) = BattleState(16500, health, shields,
            removed, progress, if (removed == 2 && progress > 0) "PL" else null, "абнрс".take(2 + removed).toList())
        var state by mutableStateOf(battle(16500, 0, 1))
        var theme by mutableStateOf(AppThemeMode.Notebook)
        var score by mutableStateOf(0L)
        ui.setContent {
            CompositionLocalProvider(LocalGameLanguage provides GameLanguage.Russian) {
                CityGameTheme(theme) {
                    Column(Modifier.width(320.dp)) {
                        BattleAttackTitle(state)
                        BattleStatus(state, SurvivalState(3, 5, 5), score, { state.health.toFloat() / state.maximumHealth })
                    }
                }
            }
        }
        val health = ui.onNodeWithTag("game-score").fetchSemanticsNode().boundsInRoot
        val last = ui.onNodeWithTag("battle-shield-2").fetchSemanticsNode().boundsInRoot
        assertEquals(health.center.y, last.center.y, 1f)
        assertEquals(health.left + health.width * (1f - 1500f / 16500f), last.left, 1f)
        assertTrue(last.width > health.width * 1500f / 16500f)
        assertTrue(last.height > health.height)
        assertEquals(1.3f, last.width / last.height, .06f)
        for (index in 0..1) {
            val bounds = ui.onNodeWithTag("battle-shield-$index").fetchSemanticsNode().boundsInRoot
            assertEquals(last.width, bounds.width, 1f)
            assertEquals(last.height, bounds.height, 1f)
            val spacing = health.width * 1500f / 16500f
            assertTrue(spacing - bounds.width * .78f >= spacing * .12f)
        }
        ui.onNodeWithTag("battle-shield-0").assertContentDescriptionContains("1 из 3", substring = true)
        ui.runOnIdle { score = 2000; state = battle(4500, 1, 1) }
        ui.onNodeWithTag("battle-shield-0").assertDoesNotExist()
        ui.onNodeWithTag("battle-shield-1").assertContentDescriptionContains("1 из 2", substring = true)
        assertEquals(last, ui.onNodeWithTag("battle-shield-2").fetchSemanticsNode().boundsInRoot)
        for (mode in AppThemeMode.entries) {
            ui.runOnIdle { theme = mode; score -= 200 }
            assertEquals(health, ui.onNodeWithTag("game-score").fetchSemanticsNode().boundsInRoot)
            ui.onNodeWithTag("game-score").assertContentDescriptionContains("4\u00a0500", substring = true)
        }
        ui.runOnIdle { state = battle(0, 3) }
        ui.onNodeWithTag("game-score").assertContentDescriptionContains("0 из", substring = true)
        ui.onNodeWithTag("battle-attack").assertContentDescriptionContains("а, б, н, р, с", substring = true)
        ui.onNodeWithTag("battle-shield-2").assertDoesNotExist()
    }

    @Test fun modeNameIsLocalized() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("Battle", GameStrings(context, GameLanguage.English).difficulty(Difficulty.Hard))
        assertEquals("Сражение", GameStrings(context, GameLanguage.Russian).difficulty(Difficulty.Hard))
        assertEquals("Битва", GameStrings(context, GameLanguage.Ukrainian).difficulty(Difficulty.Hard))
    }

    @Test fun largerOrdinaryShieldsKeepTheirGatesAndClearTheHearts() {
        val shields = listOf(BattleShield.Ending('а'), BattleShield.Length(13, 1),
            BattleShield.Country(), BattleShield.Length(7, 2))
        fun battle(count: Int, removed: Int) = BattleState(
            5000, 5000 - 1000 * removed, shields.take(count), removed, 0, null,
            "аниое".take(2 + removed).toList(), shieldValue = 1000,
        )
        var state by mutableStateOf(battle(4, 0))
        var metrics by mutableStateOf(BattleStatusMetrics.Portrait)
        ui.setContent {
            CityGameTheme(AppThemeMode.Notebook) {
                Column(Modifier.width(320.dp)) {
                    BattleStatus(state, SurvivalState(5, 5, 5), 4370, { state.health / 5000f }, metrics = metrics)
                }
            }
        }
        fun bounds(tag: String) = ui.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        for (mode in BattleStatusMetrics.entries) {
            ui.runOnIdle { metrics = mode; state = battle(4, 0) }
            val health = bounds("game-score")
            val lives = bounds("survival-lives")
            val status = bounds("battle-status")
            val portrait = mode == BattleStatusMetrics.Portrait
            val width = if (portrait) 36.4.dp else 50.96.dp
            val height = if (portrait) 28.dp else 39.2.dp
            val gates = (0..3).map { bounds("battle-shield-$it") }
            gates.zipWithNext().forEach { (left, right) -> assertTrue(left.right < right.left) }
            for (count in 2..4) for (removed in 0..count) {
                ui.runOnIdle { state = battle(count, removed) }
                assertEquals(health, bounds("game-score"))
                assertEquals(status, bounds("battle-status"))
                assertEquals(lives, bounds("survival-lives"))
                for (index in 0..3) {
                    if (index !in removed until count) {
                        ui.onNodeWithTag("battle-shield-$index").assertDoesNotExist()
                        continue
                    }
                    val shield = bounds("battle-shield-$index")
                    assertEquals(gates[4 - count + index], shield)
                    assertEquals(with(ui.density) { width.toPx() }, shield.width, 1f)
                    assertEquals(with(ui.density) { height.toPx() }, shield.height, 1f)
                    assertEquals(health.right - health.width * (count - index) / 5f, shield.left, 1f)
                    assertEquals(health.center.y, shield.center.y, 1f)
                    assertTrue(shield.top >= status.top && shield.bottom < lives.top && shield.right <= status.right)
                }
            }
        }
    }

    @Test fun closeLegacyGatesFitTheTrackEvenWithOnlyOneShield() {
        val shields = listOf(BattleShield.Ending('а'), BattleShield.Length(13, 1),
            BattleShield.Country(), BattleShield.Length(7, 2))
        val descriptions = listOf("с буквой А, 1 из 3", "13 букв, 0 из 1", "одной страны, 0 из 3", "7 букв, 0 из 2")
        fun restored(count: Int) = BattleState(16500, 16500, shields.take(count),
            0, 1, null, listOf('а', 'н'), shieldValue = 1500)
        var battle by mutableStateOf(restored(4))
        var metrics by mutableStateOf(BattleStatusMetrics.Portrait)
        ui.setContent {
            CompositionLocalProvider(LocalGameLanguage provides GameLanguage.Russian) {
                CityGameTheme(AppThemeMode.Notebook) {
                    Column(Modifier.width(160.dp)) {
                        BattleStatus(battle, SurvivalState(5, 5, 5), 4370, { 1f }, metrics = metrics)
                    }
                }
            }
        }
        for (mode in BattleStatusMetrics.entries) {
            ui.runOnIdle { metrics = mode; battle = restored(4) }
            val status = ui.onNodeWithTag("battle-status").fetchSemanticsNode().boundsInRoot
            val track = ui.onNodeWithTag("game-score").fetchSemanticsNode().boundsInRoot
            val slot = track.width * 1500f / 16500f
            val badges = descriptions.mapIndexed { index, description ->
                val node = ui.onNodeWithTag("battle-shield-$index").assertIsDisplayed()
                    .assertContentDescriptionContains(description, substring = true).fetchSemanticsNode()
                node.boundsInRoot.also { box ->
                    assertEquals(node.size.width.toFloat(), box.width, 1f)
                    assertEquals(node.size.height.toFloat(), box.height, 1f)
                    assertEquals(track.right - slot * (4 - index), box.left, 1f)
                    assertEquals(track.center.y, box.center.y, 1f)
                    assertEquals(1.3f, box.width / box.height, .06f)
                    assertTrue(box.right <= status.right + 1f)
                }
            }
            badges.zipWithNext().forEach { (left, right) ->
                val projectedEdge = left.right - mode.shieldSlant * left.width
                assertTrue(right.left - projectedEdge >= with(ui.density) { 1.dp.toPx() })
            }
            ui.runOnIdle { battle = restored(1) }
            assertEquals(badges.last(), ui.onNodeWithTag("battle-shield-0").fetchSemanticsNode().boundsInRoot)
            ui.onNodeWithTag("battle-shield-1").assertDoesNotExist()
        }
    }

    @Test fun compactPortraitKeepsEveryShieldCenteredAndUsesSharedBandHeight() {
        val battle = BattleState(5000, 4600,
            listOf(BattleShield.Ending('а'), BattleShield.Length(7, 2), BattleShield.Country(), BattleShield.Ending('н')),
            0, 1, null, listOf('а', 'н'), shieldValue = 1000)
        var theme by mutableStateOf(AppThemeMode.Notebook)
        var portrait by mutableStateOf(true)
        ui.setContent {
            CompositionLocalProvider(LocalGameLanguage provides GameLanguage.Russian) {
                CityGameTheme(theme) {
                    Column(Modifier.width(320.dp)) {
                        BattleStatus(battle, SurvivalState(3, 5, 5), 4370, { 4600f / 5000 },
                            portrait = portrait)
                        BattleHealthBar(battle, { 4600f / 5000 },
                            Modifier.width(320.dp).testTag("compact-battle-band"), compact = true)
                    }
                }
            }
        }
        fun statusNode(tag: String) = ui.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag("battle-status")), true)
        fun compactNode(tag: String) = ui.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag("compact-battle-band")), true)
        for (mode in AppThemeMode.entries) {
            ui.runOnIdle { theme = mode }
            ui.onNodeWithTag("battle-status").assertHeightIsEqualTo(54.dp)
            val health = statusNode("game-score").assertHeightIsEqualTo(16.dp)
                .assertContentDescriptionContains("4\u00a0600 из 5\u00a0000", substring = true).fetchSemanticsNode().boundsInRoot
            statusNode("battle-score").assertIsDisplayed()
            val lives = statusNode("survival-lives").assertHeightIsEqualTo(20.dp).fetchSemanticsNode().boundsInRoot
            val score = statusNode("battle-score").fetchSemanticsNode().boundsInRoot
            assertEquals(health.top, score.bottom, 1f)
            assertEquals(with(ui.density) { 7.dp.toPx() }, lives.top - health.bottom, 1.5f)
            val spacing = health.width * 1000f / 5000f
            val shields = (0..3).map { statusNode("battle-shield-$it").assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
            shields.forEachIndexed { index, shield ->
                assertEquals(health.center.y, shield.center.y, 1f)
                assertEquals(health.right - spacing * (4 - index), shield.left, 1.5f)
                assertEquals(shields.first().width, shield.width, 1f)
                assertEquals(shields.first().height, shield.height, 1f)
                assertEquals(1.3f, shield.width / shield.height, .06f)
                assertTrue(spacing - shield.width * .78f >= spacing * .12f)
                assertTrue(shield.top < health.top && shield.bottom > health.bottom)
                assertTrue(shield.bottom <= lives.top + 1f)
            }
        }
        ui.runOnIdle { portrait = false }
        ui.onNodeWithTag("battle-status").assertHeightIsEqualTo(72.6.dp)
        statusNode("game-score").assertHeightIsEqualTo(24.dp)
        statusNode("battle-shield-0").assertHeightIsEqualTo(39.2.dp)
        ui.onNodeWithTag("compact-battle-band").assertHeightIsEqualTo(18.dp)
        compactNode("game-score").assertHeightIsEqualTo(13.dp)
        val bar = compactNode("game-score").fetchSemanticsNode().boundsInRoot
        val shield = compactNode("battle-shield-0").fetchSemanticsNode().boundsInRoot
        assertEquals(bar.top, shield.top, 1f)
    }
}
