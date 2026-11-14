package com.example.citygame.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.session.*
import com.example.citygame.ui.completion.CompletionDialogPresentation

@Preview(showBackground = true)
@Composable
private fun CompletionDialogPreview() {
    CompletionDialogPresentation(CompletionState("preview", CompletionKind.Exit, ExitTarget.Menu, 2500),
        Difficulty.Easy, {}, {}, {}, {}, {})
}
