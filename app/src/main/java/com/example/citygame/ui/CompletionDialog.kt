package com.example.citygame.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.session.*

@Composable
fun CompletionDialog(modal: CompletionState, difficulty: Difficulty?, onName: (String) -> Unit,
    onConfirm: () -> Unit, onDismiss: () -> Unit, onRetry: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnBackPress = false)) {
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        BackHandler(enabled = !imeVisible, onBack = onDismiss)
        Surface(shape = MaterialTheme.shapes.medium, modifier = Modifier.testTag("completion-dialog")) {
            Column(Modifier.padding(20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (modal.kind) {
                    CompletionKind.Exit -> "Закончить игру?"
                    CompletionKind.LevelWin -> "Победа на уровне «${difficulty?.label().orEmpty()}»! Можно продолжить игру на счёт."
                    CompletionKind.FullWin -> "Полная победа! Города закончились!"
                })
                Text("Очки: ${modal.score}", Modifier.testTag("completion-score"))
                TextField(value = modal.name, onValueChange = onName, enabled = modal.canDecide,
                    singleLine = true, placeholder = { Text("Введите имя") }, modifier = Modifier.testTag("record-name"),
                    trailingIcon = { if (modal.name.isNotEmpty()) TextButton(onClick = { onName("") },
                        enabled = modal.canDecide, modifier = Modifier.semantics { contentDescription = "Очистить имя" }) { Text("×") } })
                if (modal.recordSaved) Text("Рекорд сохранён")
                modal.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (modal.phase == CompletionPhase.Saving) Text("Сохранение рекорда…")
                if (modal.phase == CompletionPhase.Finalizing) Text("Завершение игры…")
                Button(onClick = onConfirm, enabled = modal.canDecide, modifier = Modifier.fillMaxWidth()) {
                    Text("Сохранить и выйти")
                }
                if (modal.phase == CompletionPhase.FinalizeFailed || modal.phase == CompletionPhase.SaveFailed)
                    Button(onClick = onRetry) { Text("Повторить") }
                if (modal.kind != CompletionKind.FullWin) TextButton(onClick = onDismiss, enabled = modal.canDecide) {
                    Text(if (modal.kind == CompletionKind.LevelWin) "Продолжить" else "Отмена")
                }
            }
        }
    }
}
