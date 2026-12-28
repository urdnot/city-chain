package com.cosmicpickle.citychain.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.ExperienceRules
import com.cosmicpickle.citychain.data.statistics.SessionResults
import com.cosmicpickle.citychain.data.statistics.SessionReward
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlin.math.PI
import kotlin.math.sin

internal data class RewardFrame(
    val rows: Int = 0,
    val cardScale: Float = 1f,
    val dealingCards: Boolean = false,
    val cumulativeXp: Long,
    val trackFull: Boolean = false,
    val levelPulse: Float? = null,
    val rankPulse: Boolean = false,
    val complete: Boolean = false,
)

internal const val REWARD_CARD_PULSE_AMPLITUDE = .2f

internal val SessionReward.bonusRowCount: Int
    get() = 1 + bonuses.size + if (victoryXp != null) 1 else 0

internal fun rewardPulse(fraction: Float): Float = sin(PI * fraction).toFloat().coerceIn(0f, 1f)

@Composable
internal fun rememberRewardPresentation(
    result: SessionResults,
    achievementCount: Int,
    levels: ExperienceRules,
    enabled: Boolean,
): Triple<RewardFrame, () -> Unit, () -> Unit> {
    val context = LocalContext.current
    val reward = result.reward
    val animationOn = enabled && reward != null && remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    // Both sections share one reveal sequence, one skip action and one delay before the XP track.
    val rows = reward?.let { it.bonusRowCount + achievementCount } ?: 0
    val end = remember(result) { RewardFrame(rows = rows, cumulativeXp = result.currentXp, complete = true) }
    var started by rememberSaveable(result.sessionId) { mutableStateOf(false) }
    var interrupted by rememberSaveable(result.sessionId) { mutableStateOf(false) }
    val advance = remember(result.sessionId) { CompletableDeferred<Unit>() }
    var frame by remember(result.sessionId) {
        mutableStateOf(if (animationOn && !started) RewardFrame(
            dealingCards = true, cumulativeXp = result.previousXp,
        ) else end)
    }
    val skip: () -> Unit = remember(advance) { { advance.complete(Unit) } }
    val stop: () -> Unit = remember(result.sessionId) { { interrupted = true } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (started && !frame.complete) stop() }
    LaunchedEffect(result.sessionId, animationOn, interrupted) {
        if (!animationOn || interrupted || started) {
            frame = end
            return@LaunchedEffect
        }
        started = true
        fun ms(id: Int) = context.resources.getInteger(id)
        coroutineScope {
            val deal = launch {
                // Give the empty list a frame before revealing the first card.
                withFrameNanos { }
                for (row in 1..rows) {
                    if (advance.isCompleted) break
                    frame = frame.copy(rows = row)
                    animate(0f, 1f, animationSpec = tween(ms(R.integer.results_card_ms), easing = LinearEasing)) { part, _ ->
                        frame = frame.copy(cardScale = 1f + REWARD_CARD_PULSE_AMPLITUDE * rewardPulse(part))
                    }
                }
                delay(ms(R.integer.results_track_delay_ms).toLong())
            }
            select<Unit> {
                advance.onAwait { deal.cancelAndJoin() }
                deal.onJoin { }
            }
        }
        frame = frame.copy(rows = rows, cardScale = 1f, dealingCards = false)

        var current = result.previousXp
        while (current < result.currentXp) {
            val before = levels.at(current)
            val threshold = before.remainingXp?.let { current + it }
            if (threshold == null) break
            val target = minOf(threshold, result.currentXp)
            animate(0f, 1f, animationSpec = tween(ms(R.integer.results_track_ms))) { fraction, _ ->
                val xp = interpolateXp(current, target, fraction)
                frame = frame.copy(cumulativeXp = if (xp == threshold) xp - 1 else xp, trackFull = xp == threshold)
            }
            current = target
            if (current == threshold) {
                // Present the full bar and its matching XP count before switching levels.
                withFrameNanos { }
                val level = levels.at(current)
                val newRank = before.rankIndex != level.rankIndex
                frame = frame.copy(cumulativeXp = current, trackFull = false, levelPulse = 0f, rankPulse = newRank)
                val pulseDuration = ms(if (newRank) R.integer.results_rank_ms else R.integer.results_level_ms)
                animate(0f, 1f, animationSpec = tween(pulseDuration, easing = LinearEasing)) { fraction, _ ->
                    frame = frame.copy(levelPulse = fraction)
                }
                frame = frame.copy(levelPulse = null, rankPulse = false)
            }
        }
        frame = end
    }
    return Triple(if (animationOn && !interrupted) frame else end, skip, stop)
}

private fun interpolateXp(from: Long, to: Long, fraction: Float): Long =
    if (fraction >= 1f) to else from + ((to - from) * fraction.toDouble()).toLong().coerceIn(0, to - from)
