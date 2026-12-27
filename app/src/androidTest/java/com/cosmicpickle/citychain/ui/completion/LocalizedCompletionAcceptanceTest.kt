package com.cosmicpickle.citychain.ui.completion

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso
import android.os.ParcelFileDescriptor
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.localization.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Covers the multilingual/large-font combination absent from the older RU prototype checks. */
class LocalizedCompletionAcceptanceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun allLocalizedCompletionKindsKeepLongScoreAndActionsReachable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var language by mutableStateOf(GameLanguage.Russian)
        var kind by mutableStateOf(CompletionKind.Exit)
        ui.setContent {
            CompositionLocalProvider(
                LocalGameLanguage provides language,
                LocalGamePresentation provides GamePresentationProfiles.production.require(language),
            ) {
                CompletionDialogPresentation(CompletionState("${language.code}-$kind", kind, Long.MAX_VALUE),
                    Difficulty.Hard, {}, {}, {}, {})
            }
        }
        for (selected in GamePresentationProfiles.production.languages) for (completion in CompletionKind.entries.filter { it != CompletionKind.Defeat }) {
            ui.runOnIdle { language = selected; kind = completion }
            val strings = GameStrings(instrumentation.targetContext, selected)
            val title = when (completion) {
                CompletionKind.Exit -> strings.text(R.string.finish_question)
                CompletionKind.LevelWin -> strings.text(R.string.level_win, strings.difficulty(Difficulty.Hard))
                CompletionKind.FullWin -> strings.text(R.string.full_win)
                CompletionKind.Defeat -> error("Automatic defeat has no decision dialog")
            }
            ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
            ui.onNodeWithContentDescription(strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
                .performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("record-name", useUnmergedTree = true).assertDoesNotExist()
            ui.onNodeWithTag("completion-confirm").performScrollTo().assertIsDisplayed().assertTextEquals(strings.text(R.string.exit))
            if (completion == CompletionKind.FullWin) ui.onNodeWithTag("completion-dismiss").assertDoesNotExist()
            else ui.onNodeWithTag("completion-dismiss").performScrollTo().assertIsDisplayed().assertTextEquals(
                strings.text(if (completion == CompletionKind.LevelWin) R.string.continue_after_victory else R.string.cancel))
        }
    }
}
