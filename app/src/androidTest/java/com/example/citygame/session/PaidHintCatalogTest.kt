package com.example.citygame.session

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.R
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.localization.GameStrings
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PaidHintCatalogTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun bundledCatalogsProvideEditableHintsUsingConfiguredPrice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val price = context.resources.getInteger(R.integer.city_hint_cost_points)
        for (language in listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian)) {
            val selection = LastGameSettings(language = language)
            val settings = object : com.example.citygame.data.settings.LastGameSettingsRepository by TestSettings {
                override val settings = flowOf(selection)
                override suspend fun read() = selection
            }
            MenuTestHost.factory = GameViewModelFactory(settings, TestScores, { AndroidGameRuntimeFactory(context) {
                com.example.citygame.domain.ai.KotlinRandomSource(kotlin.random.Random(42))
            } })
            try {
                ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                    lateinit var model: GameViewModel
                    activity.onActivity { model = it.model }
                    ui.waitUntil(30000) { model.state.value.canStart }
                    ui.onNodeWithTag("menu-start").performScrollTo().performClick()
                    ui.waitUntil(60000) { model.state.value.canSubmit }
                    val before = model.state.value.session!!
                    assertEquals(language, before.config.language)
                    assertEquals(price, before.config.hintCostPoints)
                    val description = GameStrings(context, language).text(R.string.city_hint_cost, price)
                    ui.onNodeWithTag("city-hint").assertContentDescriptionEquals(description).performClick()
                    ui.waitUntil(30000) { model.state.value.session?.paidHint != null }
                    val hint = model.state.value.session!!.paidHint!!
                    assertFalse(hint.cityId in before.usedCityIds)
                    assertEquals(hint.name, model.state.value.draft)
                    assertSame(before.history, model.state.value.session!!.history)
                    ui.onNodeWithTag("city-submit").performClick()
                    ui.waitUntil(30000) { model.state.value.session!!.humanCorrectMoves == 1 }
                    val move = model.state.value.session!!.history.moves[1]
                    assertEquals(hint.name, move.playedName)
                    assertEquals(hint.cityId == move.cityId, move.points == 0L)
                }
            } finally { MenuTestHost.factory = null }
        }
    }
}
