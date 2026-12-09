package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.completion.DialogAction
import com.cosmicpickle.citychain.ui.completion.GamePromptDialog
import com.cosmicpickle.citychain.ui.completion.GameDialogTitle
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme

@Composable
internal fun ConfirmAchievementReset(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val strings = gameStrings()
    GamePromptDialog("achievement-reset", onDismiss) {
        GameDialogTitle(strings.text(R.string.clear_achievements_question))
        DialogAction(strings.text(R.string.clear_achievements_yes), true, onConfirm, "achievement-reset-yes")
        DialogAction(strings.text(R.string.clear_achievements_no), true, onDismiss, "achievement-reset-no", secondary = true)
    }
}

@Composable
internal fun AchievementResetStatus(failed: Boolean, retry: () -> Unit) {
    val strings = gameStrings()
    MenuDesignTheme {
        GamePromptDialog("achievement-reset", onDismiss = {}) {
            if (failed) {
                GameDialogTitle(strings.text(R.string.clear_achievements_error))
                DialogAction(strings.text(R.string.retry), true, retry, "achievement-reset-retry")
            } else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
