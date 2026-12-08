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
        val args = InstrumentationRegistry.getArguments()
        val withIme = args.getString("qaOpenIme") == "true"
        fun imeShown() = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("dumpsys input_method"))
            .bufferedReader().use { it.readText().contains("mInputShown=true") }
        var language by mutableStateOf(GameLanguage.Russian)
        var kind by mutableStateOf(CompletionKind.Exit)
        var draft by mutableStateOf("")
        var issue by mutableStateOf<com.cosmicpickle.citychain.data.scores.ScoreInputIssue?>(null)
        ui.setContent {
            CompositionLocalProvider(
                LocalGameLanguage provides language,
                LocalGamePresentation provides GamePresentationProfiles.production.require(language),
            ) {
                CompletionDialogPresentation(
                    CompletionState("${language.code}-$kind", kind, Long.MAX_VALUE, name = draft, nameIssue = issue),
                    Difficulty.Hard, { draft = it; issue = null }, {
                        issue = com.cosmicpickle.citychain.data.scores.HighScoreValidation.validate(draft, Long.MAX_VALUE)
                    }, {}, {}, {},
                )
            }
        }
        val evidence = File(instrumentation.targetContext.getExternalFilesDir(null),
            if (withIme) "pre-release-dialogs-font${instrumentation.targetContext.resources.configuration.fontScale}" else "stage_24/localized-dialogs")
        check(evidence.mkdirs() || evidence.isDirectory)
        for (selected in GamePresentationProfiles.production.languages.filter {
            args.getString("qaLanguage").let { code -> code == null || code == it.code }
        }) for (completion in CompletionKind.entries) {
            ui.runOnIdle { language = selected; kind = completion }
            val strings = GameStrings(instrumentation.targetContext, selected)
            val title = when (completion) {
                CompletionKind.Exit -> strings.text(R.string.finish_question)
                CompletionKind.LevelWin -> strings.text(R.string.level_win, strings.difficulty(Difficulty.Hard))
                CompletionKind.FullWin -> strings.text(R.string.full_win)
            }
            ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
            ui.onNodeWithContentDescription(strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
                .performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("record-name", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("completion-confirm")
                .performScrollTo().assertIsDisplayed().assertTextEquals(strings.text(R.string.exit_without_saving))
            val field = ui.onNodeWithTag("record-name", useUnmergedTree = true)
            val button = ui.onNodeWithTag("completion-confirm")
            field.performTextReplacement("李")
            button.assertTextEquals(strings.text(R.string.save_exit))
            field.performTextClearance()
            button.assertTextEquals(strings.text(R.string.exit_without_saving))
            field.performTextReplacement(" ")
            button.performScrollTo().assertTextEquals(strings.text(R.string.save_exit))
            val top = button.fetchSemanticsNode().boundsInRoot.top
            button.performClick()
            field.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Error,
                strings.text(R.string.record_name_empty)))
            org.junit.Assert.assertEquals(top, button.fetchSemanticsNode().boundsInRoot.top, 1f)
            field.performTextReplacement("Анна 🌻")
            button.performScrollTo().performClick()
            field.assert(SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.Error))
            ui.onNodeWithTag("record-name-clear", useUnmergedTree = true).performScrollTo().performClick()
            button.assertTextEquals(strings.text(R.string.exit_without_saving))
            if (withIme) {
                ui.onNodeWithTag("record-name", useUnmergedTree = true).performScrollTo().performClick()
                ui.waitUntil(10000) { imeShown() }
                // The native flag precedes the final resized viewport on API24.
                android.os.SystemClock.sleep(800); ui.waitForIdle()
                ui.onNodeWithTag("record-name", useUnmergedTree = true).assertIsFocused()
                ui.onNodeWithTag("completion-confirm").performScrollTo().assertIsDisplayed()
            }
            ui.waitForIdle()
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            File(evidence, "${selected.code}-${completion.name}.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            screenshot.recycle()
            if (withIme) {
                Espresso.pressBack()
                ui.waitUntil(10000) { !imeShown() }
            }
        }
    }
}
