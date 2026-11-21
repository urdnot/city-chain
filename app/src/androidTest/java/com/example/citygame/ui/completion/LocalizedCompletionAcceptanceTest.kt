package com.example.citygame.ui.completion

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.R
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.session.*
import com.example.citygame.ui.localization.*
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
                CompletionDialogPresentation(
                    CompletionState("${language.code}-$kind", kind, ExitTarget.Menu, Long.MAX_VALUE),
                    Difficulty.Expert, {}, {}, {}, {}, {},
                )
            }
        }
        val evidence = File(instrumentation.targetContext.getExternalFilesDir(null), "stage_24/localized-dialogs")
        check(evidence.mkdirs() || evidence.isDirectory)
        for (selected in GamePresentationProfiles.production.languages) for (completion in CompletionKind.entries) {
            ui.runOnIdle { language = selected; kind = completion }
            val strings = GameStrings(instrumentation.targetContext, selected)
            val title = when (completion) {
                CompletionKind.Exit -> strings.text(R.string.finish_question)
                CompletionKind.LevelWin -> strings.text(R.string.level_win, strings.difficulty(Difficulty.Expert))
                CompletionKind.FullWin -> strings.text(R.string.full_win)
            }
            ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
            ui.onNodeWithContentDescription(strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
                .performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("record-name", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("completion-confirm")
                .performScrollTo().assertIsDisplayed().assertTextEquals(strings.text(R.string.save_exit))
            ui.waitForIdle()
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            File(evidence, "${selected.code}-${completion.name}.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            screenshot.recycle()
        }
    }
}
