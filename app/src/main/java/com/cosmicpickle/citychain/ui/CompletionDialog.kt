package com.cosmicpickle.citychain.ui

import androidx.compose.runtime.Composable
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.CompletionState
import com.cosmicpickle.citychain.ui.completion.*

/** Production adapter; the coordinator owns all dialog decisions and record operations. */
@Composable
internal fun CompletionDialog(modal: CompletionState, difficulty: Difficulty?, onName: (String) -> Unit,
    onConfirm: () -> Unit, onDismiss: () -> Unit, onRetry: () -> Unit, onExitAfterFailure: () -> Unit) {
    CompletionDialogPresentation(modal, difficulty, onName, onConfirm, onDismiss, onRetry, onExitAfterFailure)
}
