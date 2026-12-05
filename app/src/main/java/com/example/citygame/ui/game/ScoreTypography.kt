package com.example.citygame.ui.game

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

internal fun scoreTextStyle(base: TextStyle) = base.copy(fontSize = 44.8.sp, lineHeight = 56.sp)

internal fun scoreGainTextStyle(score: TextStyle) = score.copy(
    fontSize = score.fontSize * .4f,
    lineHeight = score.lineHeight * .4f,
)
