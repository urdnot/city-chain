package com.cosmicpickle.citychain.ui.game

import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay

internal data class FeedbackNotice(val id: String, val text: String)

internal data class FeedbackTiming(
    val busySince: Long? = null,
    val waitSince: Long? = null,
    val result: FeedbackNotice? = null,
    val readUntil: Long = 0L,
    val showResult: Boolean = false,
) {
    fun update(now: Long, busy: Boolean, notice: FeedbackNotice?, clear: Boolean = false): FeedbackTiming {
        if (clear) return FeedbackTiming()
        val started = if (busy) busySince ?: now else null
        val fresh = notice != null && notice.id != result?.id
        val readingEnds = if (fresh) now + GameUiTiming.readingTime(requireNotNull(notice).text) else readUntil
        val latestResult = if (fresh) notice else result
        val visibleResult = latestResult != null && (now < readingEnds || notice != null && !busy)
        val waiting = when {
            visibleResult -> null
            started != null && now - started >= GameUiTiming.WaitDelay -> waitSince ?: now
            waitSince != null && now - waitSince < GameUiTiming.WaitMinimum -> waitSince
            else -> null
        }
        return FeedbackTiming(started, waiting, latestResult, readingEnds, visibleResult)
    }

    fun nextUpdate(now: Long, source: FeedbackNotice?): Long? = when {
        showResult && now < readUntil && (busySince != null || source == null) -> readUntil
        showResult -> null
        busySince != null && waitSince == null -> busySince + GameUiTiming.WaitDelay
        busySince == null && waitSince != null -> waitSince + GameUiTiming.WaitMinimum
        else -> null
    }

    companion object {
        val Saver = listSaver(
            save = { state: FeedbackTiming ->
                listOf(state.busySince ?: -1L, state.waitSince ?: -1L,
                    state.result?.id.orEmpty(), state.result?.text.orEmpty(), state.readUntil, state.showResult)
            },
            restore = {
                FeedbackTiming((it[0] as Long).takeIf { value -> value >= 0 },
                    (it[1] as Long).takeIf { value -> value >= 0 },
                    (it[2] as String).takeIf(String::isNotEmpty)?.let { id -> FeedbackNotice(id, it[3] as String) },
                    it[4] as Long, it[5] as Boolean)
            },
        )
    }
}

@Composable
internal fun gameFeedbackText(
    sessionId: String,
    busy: Boolean,
    notice: FeedbackNotice?,
    waitingText: String,
    clear: Boolean,
): String {
    var saved by rememberSaveable(sessionId, stateSaver = FeedbackTiming.Saver) { mutableStateOf(FeedbackTiming()) }
    var tick by remember { mutableLongStateOf(0L) }
    val now = maxOf(tick, SystemClock.elapsedRealtime())
    val visible = saved.update(now, busy, notice, clear)
    SideEffect { saved = visible }
    val next = visible.nextUpdate(now, notice)
    LaunchedEffect(next) {
        if (next != null) {
            delay((next - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            tick = maxOf(next, SystemClock.elapsedRealtime())
        }
    }
    return when {
        visible.showResult -> visible.result?.text.orEmpty()
        visible.waitSince != null -> waitingText
        else -> ""
    }
}
