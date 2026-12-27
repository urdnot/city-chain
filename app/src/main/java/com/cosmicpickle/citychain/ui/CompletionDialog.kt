package com.cosmicpickle.citychain.ui

import androidx.compose.runtime.Composable
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.CompletionState
import com.cosmicpickle.citychain.ui.completion.*

/** Production adapter; the coordinator owns all dialog decisions and completion operations. */
@Composable
internal fun CompletionDialog(modal: CompletionState, difficulty: Difficulty?, onConfirm: () -> Unit, onDismiss: () -> Unit, onRetry: () -> Unit, onExitAfterFailure: () -> Unit) {
    CompletionDialogPresentation(modal, difficulty, onConfirm, onDismiss, onRetry, onExitAfterFailure)
}
