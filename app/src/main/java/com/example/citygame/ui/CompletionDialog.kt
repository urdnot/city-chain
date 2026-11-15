package com.example.citygame.ui

import androidx.compose.runtime.Composable
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.session.CompletionState
import com.example.citygame.ui.completion.*

/** Production adapter; the coordinator owns all dialog decisions and record operations. */
@Composable
internal fun CompletionDialog(modal: CompletionState, difficulty: Difficulty?, onName: (String) -> Unit,
    onConfirm: () -> Unit, onDismiss: () -> Unit, onRetry: () -> Unit, onExitAfterFailure: () -> Unit, monitor: CompletionImeMonitor) {
    CompletionDialogHost(modal.id, monitor) {
        CompletionDialogPresentation(modal, difficulty, onName, onConfirm, onDismiss, onRetry, onExitAfterFailure)
    }
}
