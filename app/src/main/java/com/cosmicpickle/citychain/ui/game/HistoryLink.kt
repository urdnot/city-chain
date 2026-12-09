package com.cosmicpickle.citychain.ui.game

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.cosmicpickle.citychain.ui.completion.CompletionImeMonitor
import com.cosmicpickle.citychain.ui.completion.dialogReadyAfterIme
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.cosmicpickle.citychain.session.HistoryLinks
import com.cosmicpickle.citychain.session.LinkPhase
import com.cosmicpickle.citychain.ui.completion.DialogAction
import com.cosmicpickle.citychain.ui.completion.GameDialogTitle
import com.cosmicpickle.citychain.ui.completion.GamePromptDialog
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings

internal fun openHistoryLink(url: String, open: (String) -> Unit, failed: () -> Unit) {
    try {
        open(url)
    } catch (_: ActivityNotFoundException) {
        failed()
    } catch (_: IllegalArgumentException) {
        failed()
    } catch (_: SecurityException) {
        failed()
    }
}

internal val LocalHistoryLinkRequest = staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun HistoryLinkHost(
    links: HistoryLinks,
    monitor: CompletionImeMonitor,
    content: @Composable (pending: Boolean, visible: Boolean) -> Unit,
) {
    val select = remember(links) { links::select }
    val request by links.request.collectAsState()
    val prompt = request?.takeIf { it.phase == LinkPhase.Asking || it.phase == LinkPhase.Saving }
    val visible = prompt != null && dialogReadyAfterIme("history-${prompt.id}", monitor)
    // Keep the game mounted and its draft intact while the window settles.
    val guard = if (prompt == null) Modifier else Modifier
        .clearAndSetSemantics {}
        .focusProperties { canFocus = false }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    Box(guard, propagateMinConstraints = true) {
        CompositionLocalProvider(LocalHistoryLinkRequest provides select) { content(prompt != null, visible) }
    }
    val link = request ?: return
    val strings = gameStrings()
    when (link.phase) {
        LinkPhase.Reading -> Unit
        LinkPhase.Opening -> {
            val owner = LocalLifecycleOwner.current
            val handler = LocalUriHandler.current
            val context = LocalContext.current
            LaunchedEffect(links, link.id, owner) {
                owner.lifecycle.withResumed {
                    val target = links.takeOpening(link.id) ?: return@withResumed
                    fun notify(message: Int) = Toast.makeText(context, strings.text(message), Toast.LENGTH_SHORT).show()
                    if (target.writeFailed) notify(R.string.history_link_save_failed)
                    openHistoryLink(target.url, handler::openUri) { notify(R.string.operation_failed) }
                }
            }
        }
        LinkPhase.Asking, LinkPhase.Saving -> if (visible) MenuDesignTheme {
            val enabled = link.phase == LinkPhase.Asking
            val dismiss = { links.dismiss(link.id) }
            GamePromptDialog("history-link", dismiss) {
                val message = strings.text(R.string.history_link_message, link.url)
                val start = message.indexOf(link.url)
                GameDialogTitle(buildAnnotatedString {
                    append(message)
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + link.url.length)
                })
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("history-link-remember")
                    .toggleable(link.checked, enabled, Role.Checkbox) { links.toggle(link.id) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(link.checked, onCheckedChange = null, enabled = enabled,
                        modifier = Modifier.padding(end = 12.dp))
                    Text(strings.text(R.string.history_link_remember), style = MaterialTheme.typography.titleMedium)
                }
                DialogAction(strings.text(R.string.history_link_open), enabled,
                    { links.confirm(link.id) }, "history-link-open")
                DialogAction(strings.text(R.string.cancel), enabled, dismiss, "history-link-cancel", secondary = true)
            }
        }
    }
}

@Composable
internal fun Modifier.historyLongPress(cityId: String?, open: (() -> Unit)?): Modifier {
    if (open == null) return this
    val currentOpen by rememberUpdatedState(open)
    return pointerInput(cityId) {
        awaitEachGesture {
            // Leave the down event available to the scrolling history until the hold wins.
            val down = awaitFirstDown()
            if (awaitLongPressOrCancellation(down.id) != null) currentOpen()
        }
    }
}
