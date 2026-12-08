package com.cosmicpickle.citychain.ui.game

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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

@Composable
internal fun historyLinkAction(url: String): () -> Unit {
    val handler = LocalUriHandler.current
    val context = LocalContext.current
    val strings = gameStrings()
    return {
        openHistoryLink(url, handler::openUri) {
            Toast.makeText(context, strings.text(R.string.operation_failed), Toast.LENGTH_SHORT).show()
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
