package com.example.citygame.ui.localization

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.citygame.R
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import java.util.Locale

val LocalGameLanguage = staticCompositionLocalOf { GameLanguage.Russian }

/** The local resource context never changes the process-wide locale or the core rules. */
class GameStrings(context: Context, val language: GameLanguage) {
    private val resources = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
        setLocale(Locale.forLanguageTag(language.code))
    }).resources

    fun text(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

    fun difficulty(value: Difficulty): String = text(when (value) {
        Difficulty.Easy -> R.string.difficulty_easy
        Difficulty.Medium -> R.string.difficulty_medium
        Difficulty.Hard -> R.string.difficulty_hard
        Difficulty.Expert -> R.string.difficulty_expert
    })
}

@Composable
fun gameStrings(): GameStrings {
    val context = LocalContext.current
    val language = LocalGameLanguage.current
    return remember(context, language) { GameStrings(context, language) }
}
