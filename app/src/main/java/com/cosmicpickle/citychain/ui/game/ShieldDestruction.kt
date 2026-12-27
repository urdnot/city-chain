package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.cosmicpickle.citychain.domain.model.BattleShield
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

internal const val ShieldDestructionDurationMillis = 500
private const val ShieldDestructionMaxScale = 10f

internal data class VisibleBattleShield(
    val shield: BattleShield,
    val origin: Offset,
    val size: IntSize,
    val slant: Float,
    val compact: Boolean,
    val contentScale: Float = 1f,
)

internal class ShieldDestruction(initialRemoved: Int) {
    val visible = mutableMapOf<Int, VisibleBattleShield>()
    private var removed = initialRemoved
    var effects by mutableStateOf<Map<Int, VisibleBattleShield>>(emptyMap())
        private set

    fun applyRemoval(count: Int) {
        if (count <= removed) return
        val destroyed = (removed until count).mapNotNull { index -> visible.remove(index)?.let { index to it } }
        removed = count
        if (destroyed.isNotEmpty()) effects = effects + destroyed
    }

    fun finish(index: Int) {
        effects = effects - index
    }
}

internal val LocalShieldDestruction = compositionLocalOf<ShieldDestruction?> { null }

@Composable
internal fun ShieldDestructionHost(state: ShieldDestruction?, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (state == null) {
        Column(modifier, content = content)
        return
    }
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        CompositionLocalProvider(LocalShieldDestruction provides state) {
            Column(Modifier.fillMaxSize(), content = content)
        }
        if (origin != Offset.Unspecified) state.effects.forEach { (index, badge) ->
            key(index) {
                ShieldDestructionPulse(badge, origin) { state.finish(index) }
            }
        }
    }
}

@Composable
private fun ShieldDestructionPulse(badge: VisibleBattleShield, origin: Offset, onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(badge) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor != 0f) {
            visible = true
            progress.animateTo(1f, tween(ShieldDestructionDurationMillis, easing = LinearEasing))
        }
        onFinished()
    }
    if (visible) {
        val density = LocalDensity.current
        val position = badge.origin - origin
        Box(Modifier
            .offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
            .requiredSize(with(density) { badge.size.width.toDp() }, with(density) { badge.size.height.toDp() })
            .graphicsLayer {
                val fraction = progress.value
                val scale = 1f + (ShieldDestructionMaxScale - 1f) * fraction * fraction
                scaleX = scale
                scaleY = scale
                alpha = 1f - fraction
            }
            .testTag("shield-destruction")
            .clearAndSetSemantics { hideFromAccessibility() }) {
            BattleShieldBadge(badge.shield, badge.shield.required, Modifier.matchParentSize(),
                badge.slant, badge.compact, decorative = true, contentScale = badge.contentScale)
        }
    }
}
