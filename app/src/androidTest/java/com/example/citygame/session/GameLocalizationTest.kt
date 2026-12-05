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
        assertEquals("Может, ты имел в виду «Москва»?", strings.text(R.string.city_hint, "Москва"))
        assertEquals("Город на 'а'", strings.text(R.string.city_on_letter, "а"))
        assertEquals("Очки: 9223372036854775807", strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
        assertEquals("Легкая", strings.difficulty(com.example.citygame.domain.model.Difficulty.Easy))
        assertEquals(original, Locale.getDefault())
        assertEquals(listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian), GamePresentationProfiles.production.languages)
    }

    @Test fun allMoveMessagesUseTheSessionLanguageAndPreserveArguments() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ru = GameStrings(context, GameLanguage.Russian)
        val en = GameStrings(context, GameLanguage.English)
        val uk = GameStrings(context, GameLanguage.Ukrainian)
        fun check(id: Int, russian: String, english: String, ukrainian: String, vararg args: Any) {
            assertEquals(russian, ru.text(id, *args))
            assertEquals(english, en.text(id, *args))
            assertEquals(ukrainian, uk.text(id, *args))
        }
        check(R.string.praise, "Молодец!", "Well done!", "Молодець!")
        check(R.string.praise_excellent, "Отлично!", "Excellent!", "Чудово!")
        check(R.string.praise_keep_going, "Так держать!", "Keep it up!", "Так тримати!")
        check(R.string.praise_correct, "Верно!", "Correct!", "Правильно!")
        check(R.string.no_city, "Не удалось найти такой город", "We couldn’t find that city", "Не вдалося знайти таке місто")
        check(R.string.no_city_database, "Такого города нет в нашей базе", "That city isn’t in our database", "Такого міста немає в нашій базі")
        check(R.string.no_city_unknown, "Не знаем такого города", "We don’t know that city", "Не знаємо такого міста")
        check(R.string.wrong_letter, "Нужен город на «ї»", "Name a city starting with “ї”", "Потрібне місто на «ї»", "ї")
        check(R.string.already_used, "Этот город уже называли", "That city has already been named", "Це місто вже називали")
        check(R.string.already_used_before, "Такой город уже был", "We’ve already had that city", "Таке місто вже було")
        check(R.string.already_used_game, "Этот город уже в игре", "That city is already in the game", "Це місто вже у грі")
        check(R.string.already_used_another, "Уже было! Назови другой город", "Already used! Name another city", "Уже було! Назви інше місто")
        check(R.string.city_hint, "Может, ты имел в виду «Нью-Йорк»?", "Did you mean “Нью-Йорк”?", "Може, ти мав на увазі «Нью-Йорк»?", "Нью-Йорк")
        check(R.string.enter_city, "Введи название города", "Enter a city name", "Введи назву міста")
        check(R.string.name_city, "Назови город", "Name a city", "Назви місто")
        check(R.string.type_city, "Напиши название города", "Type a city name", "Напиши назву міста")
        check(R.string.choose_city, "Какой город назовёшь?", "Which city will you name?", "Яке місто назвеш?")
        check(R.string.invalid_city, "Использованы недопустимые символы", "The name contains invalid characters", "Використано недопустимі символи")
        check(R.string.name_too_long, "Название слишком длинное: максимум 17 символов", "The name is too long: maximum 17 characters", "Назва задовга: максимум 17 символів", 17)
        check(R.string.city_rejected, "Не удалось принять город", "We couldn’t accept that city", "Не вдалося прийняти місто")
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
