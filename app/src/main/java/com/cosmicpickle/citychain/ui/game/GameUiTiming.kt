package com.cosmicpickle.citychain.ui.game

import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay

internal object GameUiTiming {
    const val DimDelay = 200L
    const val FadeDuration = 150L
    const val WaitDelay = 300L
    const val WaitMinimum = 500L
    const val ReadingMinimum = 2500L

    fun readingTime(text: String): Long {
        val extra = (text.codePointCount(0, text.length) - 60).coerceAtLeast(0)
        return ReadingMinimum + ((extra + 29) / 30) * 500L
    }
}

internal enum class ControlAppearance { Ready, TemporarilyBlocked, Unavailable }

internal data class ControlFade(
    val target: ControlAppearance = ControlAppearance.Ready,
    val from: Float = 0f,
    val start: Long = 0L,
) {
    private val to get() = if (target == ControlAppearance.Ready) 0f else 1f
    val end get() = if (from == to) start else start + GameUiTiming.FadeDuration

    fun at(now: Long): Float {
        val fraction = ((now - start).toFloat() / GameUiTiming.FadeDuration).coerceIn(0f, 1f)
        return from + (to - from) * fraction
    }

    fun update(next: ControlAppearance, now: Long, reset: Boolean = false): ControlFade {
        if (reset || next == ControlAppearance.Unavailable) {
            return ControlFade(next, if (next == ControlAppearance.Ready) 0f else 1f, 0)
        }
        if (next == target) return this
        val value = at(now)
        val delay = if (next == ControlAppearance.TemporarilyBlocked && value == 0f) GameUiTiming.DimDelay else 0L
        return ControlFade(next, value, now + delay)
    }

    companion object {
        val Saver = listSaver(
            save = { fade: ControlFade -> listOf(fade.target.ordinal, fade.from, fade.start) },
            restore = { ControlFade(ControlAppearance.entries[it[0] as Int], it[1] as Float, it[2] as Long) },
        )
    }
}

@Composable
internal fun controlDim(sessionId: String, target: ControlAppearance, reset: Boolean = false): Float {
    var fade by rememberSaveable(sessionId, stateSaver = ControlFade.Saver) { mutableStateOf(ControlFade()) }
    var frameTime by remember { mutableLongStateOf(0L) }
    val now = maxOf(frameTime, SystemClock.elapsedRealtime())
    val current = fade.update(target, now, reset)
    SideEffect { fade = current }
    LaunchedEffect(current) {
        val untilStart = current.start - SystemClock.elapsedRealtime()
        if (untilStart > 0) delay(untilStart)
        while (SystemClock.elapsedRealtime() < current.end) {
            withFrameNanos { frameTime = SystemClock.elapsedRealtime() }
        }
        val finished = SystemClock.elapsedRealtime()
        if (finished >= current.end) frameTime = finished
    }
    return current.at(now)
}
