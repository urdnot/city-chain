package com.cosmicpickle.citychain.design

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.cosmicpickle.citychain.data.scores.HighScoreValidation
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.completion.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.cosmicpickle.citychain.ui.game.GameContent

/** Isolated presentation fixtures. No game runtime, catalog, settings or records repository. */
class CompletionPrototypeActivity : ComponentActivity() {
    internal var snapshot by mutableStateOf(fixture("exit"))
    internal var lastEvent: String? = null
    internal var eventCount = 0
    internal var dialogVisible by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        snapshot = fixture(intent.getStringExtra("fixture") ?: "exit")
        dialogVisible = !intent.getBooleanExtra("deferDialog", false)
        setContent {
            var savedName by rememberSaveable { mutableStateOf(snapshot.name) }
            val modal = snapshot.copy(name = savedName)
            val ime = remember { CompletionImeMonitor() }
            Box(Modifier.fillMaxSize()) {
            CompletionImeObserver(ime, Modifier.matchParentSize())
            GameContent(GameFixtures.state("ready"), {}, {}, {}, {},
                { dialogVisible = true })
            if (dialogVisible) androidx.compose.runtime.DisposableEffect(modal.id) {
                onDispose { CompletionHandoffTrace.emit("host-disposed id=${modal.id}") }
            }
            if (dialogVisible) CompletionDialogHost(modal.id, ime) {
            CompletionDialogPresentation(modal, Difficulty.Easy,
                onName = { proposed ->
                    if (modal.canDecide) {
                        savedName = proposed
                        snapshot = snapshot.copy(name = proposed, nameIssue = null)
                        event("name")
                    }
                },
                onConfirm = {
                    if (modal.canDecide) {
                        val issue = if (modal.name.isEmpty()) null else HighScoreValidation.validate(modal.name, modal.score)
                        if (issue != null) snapshot = snapshot.copy(nameIssue = issue)
                        else { event("confirm"); dialogVisible = false }
                    }
                },
                onDismiss = { if (modal.canDecide) { event("dismiss"); dialogVisible = false } },
                onRetry = { event("retry") },
                onExitAfterFailure = {
                    if (modal.phase == CompletionPhase.SaveFailed || modal.phase == CompletionPhase.FinalizeFailed) {
                        event("exit-after-failure"); dialogVisible = false
                    }
                })
            }
            }
        }
    }
    private fun event(value: String) {
        lastEvent = value
        eventCount++
        Log.i("CompletionPrototype", "$value count=$eventCount kind=${snapshot.kind} phase=${snapshot.phase}")
    }

    companion object {
        internal fun fixture(name: String): CompletionState {
            val kind = when (name.substringBefore(':')) {
                "level" -> CompletionKind.LevelWin
                "full" -> CompletionKind.FullWin
                else -> CompletionKind.Exit
            }
            val base = CompletionState("prototype", kind, 2500)
            return when (name.substringAfter(':', "ready")) {
                "named" -> base.copy(name = "Alex")
                "long" -> base.copy(name = "AlexanderMax", score = Long.MAX_VALUE)
                "wide-score" -> base.copy(score = 9999999)
                "saving" -> base.copy(name = "Alex", phase = CompletionPhase.Saving)
                "save-failed" -> base.copy(name = "Alex", phase = CompletionPhase.SaveFailed, error = com.cosmicpickle.citychain.session.CompletionError.SaveRetry)
                "finalizing" -> base.copy(name = "Alex", phase = CompletionPhase.Finalizing, recordSaved = true)
                "finalize-failed" -> base.copy(name = "Alex", phase = CompletionPhase.FinalizeFailed, recordSaved = true,
                    error = com.cosmicpickle.citychain.session.CompletionError.FinalizeRetry)
                else -> base
            }
        }
    }
}
