package com.example.citygame.session

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.R
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.localization.*
import com.example.citygame.ui.menu.MenuDesignTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class GameLocalizationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun parameterizedRussianResourcesIgnoreDeviceLocaleWithoutChangingGlobalLocale() {
        val original = Locale.getDefault()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val foreign = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.US) })
        val strings = GameStrings(foreign, GameLanguage.Russian)
        assertEquals("Может это 'Москва'?", strings.text(R.string.city_hint, "Москва"))
        assertEquals("Город на 'а'", strings.text(R.string.city_on_letter, "а"))
        assertEquals("Очки: 9223372036854775807", strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
        assertEquals("Легкая", strings.difficulty(com.example.citygame.domain.model.Difficulty.Easy))
        assertEquals(original, Locale.getDefault())
        assertEquals(listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian), GamePresentationProfiles.production.languages)
    }

    @Test fun scopedLanguageAndTypographyCanBeReplacedWithoutMutatingRussianProfile() {
        var profile by mutableStateOf(GamePresentationProfiles.russian)
        var seenLanguage: GameLanguage? = null
        var seenFont: FontFamily? = null
        ui.setContent {
            CompositionLocalProvider(LocalGamePresentation provides profile, LocalGameLanguage provides profile.language) {
                val strings = gameStrings()
                MenuDesignTheme {
                    val font = MaterialTheme.typography.headlineSmall.fontFamily
                    SideEffect { seenLanguage = strings.language; seenFont = font }
                }
            }
        }
        ui.runOnIdle {
            assertEquals(GameLanguage.Russian, seenLanguage)
            assertEquals(GamePresentationProfiles.russian.fontFamily, seenFont)
            profile = GamePresentationProfile(GameLanguage.English, R.string.language_english, FontFamily.SansSerif)
        }
        ui.runOnIdle {
            assertEquals(GameLanguage.English, seenLanguage)
            assertEquals(FontFamily.SansSerif, seenFont)
            assertEquals(listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian), GamePresentationProfiles.production.languages)
        }
    }
}
