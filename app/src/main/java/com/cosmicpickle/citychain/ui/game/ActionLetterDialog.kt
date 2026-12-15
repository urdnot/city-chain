package com.cosmicpickle.citychain.ui.game

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance

@Composable
@OptIn(ExperimentalComposeUiApi::class)
internal fun ActionLetterDialog(letters: List<Char>, width: Dp, height: Dp, ime: Boolean, captionTop: Dp?,
    canRestoreIme: Boolean, paused: Boolean,
    onHideIme: () -> Unit, onRestoreIme: () -> Unit, onLetter: (Char) -> Unit, onDismiss: () -> Unit) {
    val visible = letters.isNotEmpty()
    var hidIme by rememberSaveable { mutableStateOf(false) }
    val padding = 12.dp
    val gap = 8.dp
    val margin = 8.dp
    val minButtonSize = 48.dp
    val preferredWidth = width * (2f / 3f)
    val buttonSize = minOf(
        (preferredWidth - padding * 2 - gap * 2) / 3,
        height - (margin + padding) * 2,
    ).coerceAtLeast(minButtonSize)
    val panelHeight = buttonSize + padding * 2
    val waitingForIme = visible && ime && (hidIme || height < minButtonSize + (margin + padding) * 2)
    LaunchedEffect(visible, waitingForIme, canRestoreIme, paused) {
        when {
            paused -> hidIme = false
            waitingForIme -> {
                hidIme = true
                onHideIme()
            }
            !visible && hidIme && canRestoreIme -> {
                hidIme = false
                withFrameNanos { }
                onRestoreIme()
            }
        }
    }
    BackHandler(enabled = waitingForIme, onBack = onDismiss)
    if (!visible || waitingForIme) return

    val title = gameStrings().text(R.string.action_change_letter_title)
    val top = captionTop?.takeIf { it <= height }?.minus(panelHeight + margin)?.takeIf { it >= margin }
    Popup(
        alignment = if (top != null) Alignment.TopCenter else Alignment.Center,
        offset = with(LocalDensity.current) { IntOffset(0, top?.roundToPx() ?: 0) },
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            flags = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            excludeFromSystemGesture = false,
        ),
    ) {
        Surface(Modifier.testTag("action-letter-dialog").semantics {
            paneTitle = title
            testTagsAsResourceId = true
        },
            shape = LocalCitiesAppearance.current.dialogShape,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.padding(padding), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for ((index, letter) in letters.withIndex()) {
                    OutlinedButton(onClick = { onLetter(letter) },
                        modifier = Modifier.size(buttonSize).testTag("action-letter-$index"),
                        shape = RectangleShape, contentPadding = PaddingValues(4.dp)) {
                        Text(letter.uppercaseChar().toString(), style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        }
    }
}
