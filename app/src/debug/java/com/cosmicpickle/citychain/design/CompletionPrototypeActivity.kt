package com.cosmicpickle.citychain.design

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.completion.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.cosmicpickle.citychain.ui.game.GameContent
import com.cosmicpickle.citychain.ui.SessionRewardScreen
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.statistics.SessionOutcome
import com.cosmicpickle.citychain.data.statistics.SessionResults
import com.cosmicpickle.citychain.data.statistics.SessionReward
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.theme.CityGameTheme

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
            val language = GameLanguage.fromCode(intent.getStringExtra("language") ?: "ru") ?: GameLanguage.Russian
            var theme by remember { mutableStateOf(AppThemeMode.entries.firstOrNull { it.code == intent.getStringExtra("theme") } ?: AppThemeMode.Default) }
            CompositionLocalProvider(LocalGameLanguage provides language,
                LocalGamePresentation provides GamePresentationProfiles.production.require(language)) {
            CityGameTheme(theme, { theme = theme.next() }) {
            if (intent.getStringExtra("fixture") == "results") {
                val reward = SessionReward(2_500, SessionOutcome.Completed, 500, emptyList(), null, 500)
                SessionRewardScreen(SessionResults("completion-preview", 2_500, SessionOutcome.Completed,
                    reward, currentXp = 500), Difficulty.Easy, onExit = { event("results-exit"); finish() }, animate = false)
            } else {
            val modal = snapshot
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
                onConfirm = {
                    if (modal.canDecide) {
                        event("confirm")
                        if (modal.kind == CompletionKind.Exit && intent.getBooleanExtra("holdFinalizing", false)) {
                            snapshot = modal.copy(phase = CompletionPhase.Finalizing)
                        } else dialogVisible = false
                    }
                },
                onDismiss = { if (modal.canDecide) { event("dismiss"); dialogVisible = false } },
                onRetry = { event("retry") },
                onExitAfterFailure = {
                    if (modal.phase == CompletionPhase.IntentFailed || modal.phase == CompletionPhase.FinalizeFailed) {
                        event("exit-after-failure"); dialogVisible = false
                    }
                })
            }
            }
            }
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
                "long" -> base.copy(score = Long.MAX_VALUE)
                "wide-score" -> base.copy(score = 9999999)
                "save-failed" -> base.copy(phase = CompletionPhase.IntentFailed, error = CompletionError.Intent)
                "finalizing" -> base.copy(phase = CompletionPhase.Finalizing)
                "finalize-failed" -> base.copy(phase = CompletionPhase.FinalizeFailed,
                    error = com.cosmicpickle.citychain.session.CompletionError.FinalizeRetry)
                else -> base
            }
        }
    }
}
