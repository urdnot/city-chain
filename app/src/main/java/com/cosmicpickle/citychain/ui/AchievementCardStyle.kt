package com.cosmicpickle.citychain.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.scores.achievementCardShape
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme

internal val AwardGold = Color(0xFFD58D00)

internal data class AwardCardColors(
    val background: Color,
    val ink: Color,
    val description: Color,
    val fill: Color,
    val track: Color,
)

private val lightAwards = AwardCardColors(
    background = Color(0xFFFFF9E5),
    ink = Color(0xFF173F66),
    description = Color(0xFF50647B),
    fill = Color(0xFF2E7856),
    track = Color(0xFFD5E4D2),
)

private val darkAwards = AwardCardColors(
    background = Color(0xFF38332A),
    ink = Color(0xFFF5E9CE),
    description = Color(0xFFD1C8B9),
    fill = Color(0xFF78C99A),
    track = Color(0xFF48584D),
)

@Composable
internal fun awardCardColors() = if (LocalAppTheme.current == AppThemeMode.Dark) darkAwards else lightAwards

internal fun Modifier.awardCardFrame(colors: AwardCardColors) =
    border(1.dp, AwardGold, achievementCardShape)
        .clip(achievementCardShape)
        .background(colors.background)
