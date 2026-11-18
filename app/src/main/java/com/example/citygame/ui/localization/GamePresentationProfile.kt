package com.example.citygame.ui.localization

import androidx.annotation.StringRes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.example.citygame.R
import com.example.citygame.domain.model.GameLanguage
import java.util.Collections

data class GamePresentationProfile(
    val language: GameLanguage,
    @StringRes val displayName: Int,
    val fontFamily: FontFamily,
)

class GamePresentationRegistry(profiles: List<GamePresentationProfile>) {
    private val values = profiles.associateBy { it.language }
    val languages: List<GameLanguage> = Collections.unmodifiableList(profiles.map { it.language })
    init { require(values.size == profiles.size) { "Duplicate presentation language" } }
    fun require(language: GameLanguage): GamePresentationProfile =
        requireNotNull(values[language]) { "Presentation not installed: ${language.code}" }
}

object GamePresentationProfiles {
    val russian = GamePresentationProfile(GameLanguage.Russian, R.string.language_russian,
        FontFamily(Font(R.font.russo_one_regular)))
    val english = GamePresentationProfile(GameLanguage.English, R.string.language_english,
        russian.fontFamily)
    val production = GamePresentationRegistry(listOf(russian, english))
}

val LocalGamePresentation = staticCompositionLocalOf { GamePresentationProfiles.russian }
