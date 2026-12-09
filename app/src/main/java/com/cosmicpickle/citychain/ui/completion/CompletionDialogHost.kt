package com.cosmicpickle.citychain.ui.completion

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/** The caller blocks gameplay while the shared gate waits for stable window insets. */
@Composable
internal fun CompletionDialogHost(id: String, monitor: CompletionImeMonitor, content: @Composable () -> Unit) {
    if (dialogReadyAfterIme(id, monitor)) content()
}

@Composable
internal fun dialogReadyAfterIme(id: String, monitor: CompletionImeMonitor): Boolean {
    var shownId by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val shown = shownId == id
    val gate = remember(id) { DialogOpeningGate(id, shown) }
    val focus = LocalFocusManager.current
    val owner = LocalLifecycleOwner.current
    if (!shown) BackHandler { CompletionHandoffTrace.emit("waiting-back id=$id"); monitor.hideIme() }
    DisposableEffect(gate) { onDispose { gate.cancel() } }
    DisposableEffect(owner, gate) {
        var subscribed = false
        val listener = LifecycleEventObserver { _, event ->
            if (subscribed && event == Lifecycle.Event.ON_RESUME && gate.phase == DialogOpeningPhase.WaitingForIme) {
                focus.clearFocus(force = true); monitor.hideIme()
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
        monitor.hideIme()
        monitor.state.first { gate.observe(id, it) }
        currentCoroutineContext().ensureActive()
        CompletionHandoffTrace.emit("visible id=$id")
        shownId = id
    }
    return shown
}
