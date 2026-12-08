package com.cosmicpickle.citychain.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.completion.CompletionDialogPresentation

@Preview(showBackground = true)
@Composable
private fun CompletionDialogPreview() {
    CompletionDialogPresentation(CompletionState("preview", CompletionKind.Exit, 2500),
        Difficulty.Easy, {}, {}, {}, {}, {})
}
