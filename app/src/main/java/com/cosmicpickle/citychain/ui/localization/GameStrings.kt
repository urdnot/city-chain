package com.cosmicpickle.citychain.ui.localization

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import java.util.Locale

val LocalGameLanguage = staticCompositionLocalOf { GameLanguage.Russian }

/** The local resource context never changes the process-wide locale or the core rules. */
class GameStrings(context: Context, val language: GameLanguage) {
    private val resources = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
        setLocale(Locale.forLanguageTag(language.code))
    }).resources

    fun text(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

    fun count(@androidx.annotation.PluralsRes id: Int, value: Long): String {
        // Preserve the last two digits for Slavic plurals even for scores above Int.MAX_VALUE.
        val quantity = if (value <= Int.MAX_VALUE) value.toInt() else 100 + (value % 100).toInt()
        val number = java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag(language.code)).format(value)
        return resources.getQuantityString(id, quantity, number)
    }

    fun difficulty(value: Difficulty): String = text(when (value) {
        Difficulty.Easy -> R.string.difficulty_easy
        Difficulty.Medium -> R.string.difficulty_medium
        Difficulty.Hard -> R.string.difficulty_hard
    })
}

@Composable
fun gameStrings(): GameStrings {
    val context = LocalContext.current
    val language = LocalGameLanguage.current
    return remember(context, language) { GameStrings(context, language) }
}
