package com.example.citygame.ui.completion

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso
import android.os.ParcelFileDescriptor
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
        val args = InstrumentationRegistry.getArguments()
        val withIme = args.getString("qaOpenIme") == "true"
        fun imeShown() = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("dumpsys input_method"))
            .bufferedReader().use { it.readText().contains("mInputShown=true") }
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
                CompletionKind.LevelWin -> strings.text(R.string.level_win, strings.difficulty(Difficulty.Expert))
                CompletionKind.FullWin -> strings.text(R.string.full_win)
            }
            ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
            ui.onNodeWithContentDescription(strings.text(R.string.score_description, Long.MAX_VALUE.toString()))
                .performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("record-name", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("completion-confirm")
                .performScrollTo().assertIsDisplayed().assertTextEquals(strings.text(R.string.save_exit))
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
