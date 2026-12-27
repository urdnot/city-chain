package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.BattleShield
import com.cosmicpickle.citychain.domain.model.BattleState
import com.cosmicpickle.citychain.domain.model.SurvivalState
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.scoreTrackColor
import com.cosmicpickle.citychain.ui.theme.survivalRed
import kotlin.math.roundToInt

internal val CompactBattleBarHeight = 13.dp
private val CompactBattleShieldHeight = 18.dp
private val CompactShieldSlant = 3.dp
private val CompactShieldPadding = 1.dp
private val CompactShieldFlagSize = 8.dp
private val CompactShieldGap = 3.dp
private const val ShieldDotsWeight = .52f
private const val ShieldDotHeightRadius = .28f
private const val ShieldDotSpacingRadius = .38f
private val PortraitShieldOverhang = 3.dp
private val PortraitShieldMaxWidth = 37.4.dp
private val PortraitShieldMaxHeight = 34.dp
private const val PortraitShieldAspect = 1.1f
private const val PortraitShieldSlant = .22f
private const val PortraitShieldWidthExtension = .08f
private const val OrdinaryShieldEnlargement = 1.4f

internal enum class BattleStatusMetrics(val scoreHeight: Dp, val barHeight: Dp) {
    Ordinary(20.dp, 24.dp),
    Portrait(16.dp, 16.dp);

    val bandHeight get() = maxOf(barHeight * 2, PortraitShieldMaxHeight)
}

internal data class OrdinaryBattleBand(
    val trackWidth: Dp,
    val shieldWidth: Dp,
    val shieldHeight: Dp,
    val bandHeight: Dp,
    val scoreHeight: Dp,
    val heartsTop: Dp,
    val contentScale: Float,
) {
    val height get() = heartsTop + SurvivalHeartSize
}

internal fun ordinaryBattleBand(
    battle: BattleState,
    width: Dp,
    metrics: BattleStatusMetrics,
): OrdinaryBattleBand {
    val portrait = metrics == BattleStatusMetrics.Portrait
    val overhang = if (portrait) PortraitShieldOverhang else 0.dp
    val trackWidth = (width - overhang).coerceAtLeast(if (portrait) 1.dp else 0.dp)
    val slot = trackWidth * (battle.shieldValue.toFloat() / battle.maximumHealth)
    val livesWidth = SurvivalHeartSize * 5 + SurvivalHeartSpacing * 4
    val leftGate = trackWidth - slot * battle.shields.size
    val aboveHearts = leftGate < livesWidth
    val heightLimit = if (aboveHearts) metrics.barHeight + SurvivalHeartsGap * 2 else metrics.bandHeight
    val widthLimit = heightLimit * PortraitShieldAspect
    val originalWidth = if (portrait) {
        minOf(slot + minOf(slot * PortraitShieldWidthExtension, PortraitShieldOverhang), PortraitShieldMaxWidth, widthLimit)
    } else minOf(slot, widthLimit)
    val originalHeight = if (portrait) {
        (originalWidth / PortraitShieldAspect).coerceIn(metrics.barHeight + 2.dp, minOf(heightLimit, PortraitShieldMaxHeight))
    } else heightLimit
    val scale = if (originalWidth > 0.dp) {
        val slant = if (portrait) PortraitShieldSlant else .17f
        val gap = minOf(2.dp, slot * .12f)
        val maximumWidth = minOf(slot + overhang, (slot - gap) / (1f - slant))
        (maximumWidth / originalWidth).coerceIn(1f, OrdinaryShieldEnlargement)
    } else 1f
    val shieldHeight = originalHeight * scale
    val bandHeight = maxOf(metrics.bandHeight, shieldHeight)
    val protrusion = ((shieldHeight - metrics.barHeight) / 2).coerceAtLeast(0.dp)
    val heartsGap = if (aboveHearts) maxOf(SurvivalHeartsGap, protrusion + 1.dp) else SurvivalHeartsGap
    // Use vertical room above the track before growing the portrait status section.
    val scoreHeight = when {
        portrait -> maxOf(11.dp, protrusion, metrics.scoreHeight - (heartsGap - SurvivalHeartsGap))
        else -> maxOf(metrics.scoreHeight, protrusion)
    }
    return OrdinaryBattleBand(trackWidth, originalWidth * scale, shieldHeight, bandHeight,
        scoreHeight, scoreHeight + metrics.barHeight + heartsGap, scale)
}

@Composable
internal fun battleHealthProgress(state: BattleState?): State<Float> = animateFloatAsState(
    targetValue = state?.let { it.health.toFloat() / it.maximumHealth } ?: 0f,
    animationSpec = tween(400), label = "battle-health")

@Composable
internal fun BattleText(value: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface,
    preferredSp: Int = 16, alignment: Alignment = Alignment.CenterStart) {
    BoxWithConstraints(modifier, contentAlignment = alignment) {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.titleMedium.copy(fontSize = preferredSp.sp, lineHeight = (preferredSp + 2).sp)
        val width = constraints.maxWidth.coerceAtLeast(1)
        val height = constraints.maxHeight.coerceAtLeast(1)
        val fitted = remember(value, width, height, style, measurer) {
            fun scaled(scale: Float) = style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale)
            fun fits(scale: Float): Boolean {
                val layout = measurer.measure(value, scaled(scale), maxLines = 1, softWrap = false,
                    constraints = Constraints(maxWidth = (width - 2).coerceAtLeast(1), maxHeight = height))
                return !layout.hasVisualOverflow
            }
            if (fits(1f)) style else {
                var low = .05f
                var high = 1f
                repeat(9) { val mid = (low + high) / 2; if (fits(mid)) low = mid else high = mid }
                scaled(low)
            }
        }
        Text(value, color = color, style = fitted, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun BattleAttackTitle(battle: BattleState, modifier: Modifier = Modifier, compact: Boolean = false) {
    val letters = battle.attackEndings.joinToString(", ")
    val visible = battle.attackEndings.joinToString(", ") { if (compact) "$it" else "...$it" }
    val description = gameStrings().text(R.string.battle_attack_endings, letters)
    Row(modifier.height(if (compact) 20.dp else 32.dp).testTag("battle-attack").clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(painterResource(R.drawable.ic_battle_swords), null, Modifier.size(if (compact) 16.dp else 24.dp))
        Spacer(Modifier.width(4.dp))
        val preferred = if (compact) 14 else if (battle.attackEndings.size >= 4) 15 else 19
        BattleText(visible, Modifier.weight(1f, fill = false).fillMaxHeight(), preferredSp = preferred,
            alignment = Alignment.Center)
    }
}

@Composable
internal fun BattleStatus(battle: BattleState, lives: SurvivalState, score: Long, progress: () -> Float,
    modifier: Modifier = Modifier, portrait: Boolean = true,
    metrics: BattleStatusMetrics = if (portrait) BattleStatusMetrics.Portrait else BattleStatusMetrics.Ordinary) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val band = ordinaryBattleBand(battle, maxWidth, metrics)
        val barTop = (band.bandHeight - metrics.barHeight) / 2
        Box(Modifier.fillMaxWidth().height(band.height).testTag("battle-status")) {
            BattleHealthBar(battle, progress, Modifier.fillMaxWidth().offset(y = band.scoreHeight - barTop),
                metrics = metrics, ordinaryBand = band)
            val scoreWidth = minOf(.55f, 1f - battle.floor.toFloat() / battle.maximumHealth)
            BattleScoreText(score, Modifier.fillMaxWidth(scoreWidth).height(band.scoreHeight))
            SurvivalHearts(lives, Modifier.offset(y = band.heartsTop))
        }
    }
}

@Composable
internal fun BattleScoreText(score: Long, modifier: Modifier = Modifier, compact: Boolean = false) {
    BattleText("${gameStrings().text(R.string.score_bar_title)} ${groupedScore(score)}",
        modifier.testTag("battle-score"), preferredSp = if (compact) 13 else 16)
}

@Composable
internal fun BattleHealthBar(battle: BattleState, progress: () -> Float, modifier: Modifier = Modifier,
    compact: Boolean = false, metrics: BattleStatusMetrics = BattleStatusMetrics.Ordinary,
    ordinaryBand: OrdinaryBattleBand? = null) {
    val barHeight = if (compact) CompactBattleBarHeight else metrics.barHeight
    val bandHeight = ordinaryBand?.bandHeight ?: CompactBattleShieldHeight
    val barTop = if (compact) 0.dp else (bandHeight - barHeight) / 2
    val theme = LocalAppTheme.current
    val colors = MaterialTheme.colorScheme
    val fill = survivalRed(theme)
    val filledInk = if (theme == AppThemeMode.Dark) Color(0xFF262626) else Color.White
    val track = colors.scoreTrackColor(theme)
    val shape = if (theme == AppThemeMode.Notebook) RoundedCornerShape(12.dp) else RectangleShape
    val amount = "${groupedScore(battle.health.toLong())} / ${groupedScore(battle.maximumHealth.toLong())}"
    val description = gameStrings().text(R.string.battle_health, groupedScore(battle.health.toLong()), groupedScore(battle.maximumHealth.toLong()))
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val destruction = LocalShieldDestruction.current
    val compactPortrait = !compact && metrics == BattleStatusMetrics.Portrait
    val baseStyle = MaterialTheme.typography.titleMedium.copy(fontSize = if (compact) 13.sp else 16.sp)
    val style = if (compactPortrait) baseStyle.copy(lineHeight = 18.sp) else baseStyle
    BoxWithConstraints(modifier.height(bandHeight)) {
        val width = ordinaryBand?.trackWidth ?: maxWidth
        val slot = width * (battle.shieldValue.toFloat() / battle.maximumHealth)
        val shieldHeight = ordinaryBand?.shieldHeight ?: bandHeight
        val shieldTop = (bandHeight - shieldHeight) / 2
        val slant = if (!compact && metrics == BattleStatusMetrics.Portrait) PortraitShieldSlant else .17f
        val contentScale = ordinaryBand?.contentScale ?: 1f
        val activeShields = battle.shields.drop(battle.removed)
        val gap = minOf(CompactShieldGap, slot * .15f)
        val badgeWidths = activeShields.map { shield ->
            if (compact) {
                val labelSize = shield.labelSize
                val labelStyle = MaterialTheme.typography.titleMedium.copy(
                    fontSize = labelSize.sp, lineHeight = (labelSize + 2).sp)
                val label = measurer.measure(shield.label, labelStyle, maxLines = 1, softWrap = false).size
                val contentWidth = with(density) {
                    val available = (shieldHeight / (1 + ShieldDotsWeight)).toPx()
                    (label.width * minOf(1f, available / label.height.coerceAtLeast(1)) + 2).toDp()
                } + if (shield is BattleShield.Country) CompactShieldFlagSize + CompactShieldPadding else 0.dp
                val dotHeight = shieldHeight * (ShieldDotsWeight / (1 + ShieldDotsWeight))
                val dotsWidth = dotHeight * (ShieldDotHeightRadius / ShieldDotSpacingRadius) * (shield.required + 1)
                minOf(slot - gap, maxOf(contentWidth, dotsWidth) + (CompactShieldSlant + CompactShieldPadding) * 2)
            } else requireNotNull(ordinaryBand).shieldWidth
        }
        val shieldsStart = width - slot * battle.remaining
        val textWidth = with(density) { (shieldsStart - 12.dp).toPx().coerceAtLeast(1f) }
        val textHeight = with(density) { (barHeight - 2.dp).toPx() }
        val measured = remember(amount, textWidth, textHeight, style, measurer) {
            val raw = measurer.measure(amount, style, maxLines = 1, softWrap = false)
            val scale = minOf(1f, textWidth / raw.size.width.coerceAtLeast(1), textHeight / raw.size.height.coerceAtLeast(1))
            val fitted = style.copy(fontSize = style.fontSize * scale,
                lineHeight = if (compactPortrait) style.lineHeight * scale else style.lineHeight)
            measurer.measure(amount, fitted, maxLines = 1, softWrap = false)
        }
        Canvas(Modifier.offset(y = barTop).width(width).height(barHeight)
            .border(1.dp, colors.outline, shape).clip(shape).clearAndSetSemantics {
                testTag = "game-score"
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(battle.health.toFloat(), 0f..battle.maximumHealth.toFloat())
            }) {
            val edge = size.width * (1f - progress().coerceIn(0f, 1f))
            drawRect(track)
            drawRect(fill, topLeft = Offset(edge, 0f), size = Size(size.width - edge, size.height))
            val location = Offset(6.dp.toPx(), (size.height - measured.size.height) / 2f)
            clipRect(right = edge) { drawText(measured, colors.onSurface, location) }
            clipRect(left = edge) { drawText(measured, filledInk, location) }
        }
        activeShields.forEachIndexed { order, shield ->
            val index = battle.removed + order
            val badgeWidth = badgeWidths[order]
            val x = width * (1f - battle.threshold(index).toFloat() / battle.maximumHealth)
            val bounds = if (destruction == null) Modifier else Modifier.onGloballyPositioned { coordinates ->
                if (coordinates.boundsInRoot().isEmpty) destruction.visible.remove(index)
                else destruction.visible[index] = VisibleBattleShield(shield,
                    coordinates.positionInRoot(), coordinates.size, slant, compact, contentScale)
            }
            BattleShieldBadge(shield, if (order == 0) battle.progress else 0,
                Modifier.offset(x = x, y = shieldTop).width(badgeWidth).height(shieldHeight)
                    .testTag("battle-shield-$index").then(bounds),
                slant, compact, contentScale = contentScale)
        }
    }
}

private val BattleShield.label: String get() = when (this) {
    is BattleShield.Ending -> "...${letter.uppercaseChar()}"
    is BattleShield.Length -> "$minimum+"
    is BattleShield.Country -> "1"
}

private val BattleShield.labelSize: Int get() = if (this is BattleShield.Length) 17 else 15

@Composable
internal fun BattleShieldBadge(shield: BattleShield, progress: Int, modifier: Modifier, slantRatio: Float,
    fitCompact: Boolean, decorative: Boolean = false, contentScale: Float = 1f) {
    val strings = gameStrings()
    val description = when (shield) {
        is BattleShield.Ending -> strings.text(R.string.battle_ending_shield, shield.letter.uppercaseChar().toString(), progress, shield.required)
        is BattleShield.Length -> strings.text(R.string.battle_length_shield, shield.minimum, progress, shield.required)
        is BattleShield.Country -> strings.text(R.string.battle_country_shield, progress, shield.required)
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.surface
    val labelSize = (shield.labelSize * contentScale).roundToInt()
    BoxWithConstraints(modifier.clearAndSetSemantics { if (!decorative) contentDescription = description }) {
        val slantWidth = if (fitCompact) minOf(CompactShieldSlant, maxWidth * .22f) else maxWidth * slantRatio
        val inset = slantWidth + if (fitCompact) minOf(CompactShieldPadding, maxWidth * .08f) else 0.dp
        Canvas(Modifier.fillMaxSize()) {
            val slant = slantWidth.toPx()
            drawPath(Path().apply {
                moveTo(slant, 0f); lineTo(size.width, 0f); lineTo(size.width - slant, size.height); lineTo(0f, size.height); close()
            }, ink)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = inset), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when (shield) {
                    is BattleShield.Ending, is BattleShield.Length ->
                        BattleText(shield.label, Modifier.fillMaxSize(), paper, labelSize, Alignment.Center)
                    is BattleShield.Country -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        val flag = if (fitCompact) {
                            Modifier.width(CompactShieldFlagSize).fillMaxHeight()
                        } else Modifier.weight(1f).fillMaxHeight()
                        BattleText(shield.label, Modifier.weight(1f).fillMaxHeight(), paper, labelSize, Alignment.CenterEnd)
                        if (fitCompact) Spacer(Modifier.width(CompactShieldPadding))
                        Icon(painterResource(R.drawable.ic_battle_flag), null, flag, tint = paper)
                    }
                }
            }
            Canvas(Modifier.fillMaxWidth().weight(ShieldDotsWeight)) {
                val spacing = size.width / (shield.required + 1)
                val radius = minOf(spacing * ShieldDotSpacingRadius, size.height * ShieldDotHeightRadius)
                for (i in 0 until shield.required) {
                    val center = Offset(spacing * (i + 1), size.height * .45f)
                    drawCircle(paper, radius, center, style = if (i < progress) androidx.compose.ui.graphics.drawscope.Fill else Stroke((radius * .28f).coerceAtLeast(1f)))
                }
            }
        }
    }
}
