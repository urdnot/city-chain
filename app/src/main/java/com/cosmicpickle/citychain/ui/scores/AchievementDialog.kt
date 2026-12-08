package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.completion.DialogAction
import com.cosmicpickle.citychain.ui.completion.GameDialogPanel
import com.cosmicpickle.citychain.ui.completion.GameDialogTitle
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.ThemeSystemBars

@Composable
private fun AchievementDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        ThemeSystemBars(LocalAppTheme.current)
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            GameDialogPanel("achievement-reset", content = content)
        }
    }
}

@Composable
internal fun ConfirmAchievementReset(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val strings = gameStrings()
    AchievementDialog(onDismiss) {
        GameDialogTitle(strings.text(R.string.clear_achievements_question))
        DialogAction(strings.text(R.string.clear_achievements_yes), true, onConfirm, "achievement-reset-yes")
        DialogAction(strings.text(R.string.clear_achievements_no), true, onDismiss, "achievement-reset-no", secondary = true)
    }
}

@Composable
internal fun AchievementResetStatus(failed: Boolean, retry: () -> Unit) {
    val strings = gameStrings()
    MenuDesignTheme {
        AchievementDialog(onDismiss = {}) {
            if (failed) {
                GameDialogTitle(strings.text(R.string.clear_achievements_error))
                DialogAction(strings.text(R.string.retry), true, retry, "achievement-reset-retry")
            } else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
