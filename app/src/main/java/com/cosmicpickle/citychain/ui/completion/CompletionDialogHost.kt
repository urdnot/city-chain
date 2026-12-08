package com.cosmicpickle.citychain.ui.completion

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/** Logical completion already blocks gameplay; this gate only delays creating its window. */
@Composable
internal fun CompletionDialogHost(id: String, monitor: CompletionImeMonitor, content: @Composable () -> Unit) {
    if (completionDialogVisible(id, monitor)) content()
}

@Composable
internal fun completionDialogVisible(id: String, monitor: CompletionImeMonitor): Boolean {
    var shown by rememberSaveable(id) { mutableStateOf(false) }
    val gate = remember(id) { DialogOpeningGate(id, shown) }
    val neutralFocus = remember(id) { FocusRequester() }
    if (!shown) Box(Modifier.size(1.dp).focusRequester(neutralFocus).focusTarget())
    val focus = LocalFocusManager.current
    val owner = LocalLifecycleOwner.current
    if (!shown) BackHandler { CompletionHandoffTrace.emit("waiting-back id=$id"); monitor.hideIme() }
    DisposableEffect(gate) { onDispose { gate.cancel() } }
    DisposableEffect(owner, gate) {
        var subscribed = false
        val listener = LifecycleEventObserver { _, event ->
            if (subscribed && event == Lifecycle.Event.ON_RESUME && gate.phase == DialogOpeningPhase.WaitingForIme) {
                focus.clearFocus(force = true); neutralFocus.requestFocus(); monitor.hideIme()
            }
        }
        owner.lifecycle.addObserver(listener)
        subscribed = true
        onDispose { owner.lifecycle.removeObserver(listener) }
    }
    LaunchedEffect(gate, monitor) {
        if (shown) return@LaunchedEffect
        CompletionHandoffTrace.emit("waiting id=$id")
        monitor.state.first { it.known }
        focus.clearFocus(force = true)
        neutralFocus.requestFocus()
        monitor.hideIme()
        monitor.state.first { gate.observe(id, it) }
        currentCoroutineContext().ensureActive()
        CompletionHandoffTrace.emit("visible id=$id")
        shown = true
    }
    return shown
}
