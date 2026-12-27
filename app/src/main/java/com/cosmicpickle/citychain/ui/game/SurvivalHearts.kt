package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.SurvivalState
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors

internal val SurvivalHeartSize = 20.dp
internal val CompactSurvivalHeartSize = 17.dp
internal val SurvivalHeartsGap = 2.dp
internal val SurvivalHeartSpacing = 3.dp

@Composable
internal fun SurvivalHearts(state: SurvivalState, modifier: Modifier = Modifier, compact: Boolean = false) {
    val label = gameStrings().text(R.string.survival_lives, state.lives)
    val size = if (compact) CompactSurvivalHeartSize else SurvivalHeartSize
    Row(modifier.height(size).testTag("survival-lives").clearAndSetSemantics {
        contentDescription = label
        liveRegion = LiveRegionMode.Polite
    }, horizontalArrangement = Arrangement.spacedBy(SurvivalHeartSpacing), verticalAlignment = Alignment.CenterVertically) {
        repeat(state.slots) { index ->
            SurvivalHeart(Modifier.size(size), filled = index < state.lives)
        }
    }
}

@Composable
internal fun SurvivalHeart(modifier: Modifier = Modifier, filled: Boolean = true, broken: Boolean = false) {
    val accents = LocalCitiesSemanticColors.current
    val fill = if (LocalAppTheme.current == AppThemeMode.Dark) accents.hintPenalty else accents.historyLetter
    val border = MaterialTheme.colorScheme.onSurface
    Box(modifier) {
        if (filled) {
            Icon(painterResource(if (broken) R.drawable.ic_survival_broken_heart else R.drawable.ic_survival_heart),
                null, Modifier.fillMaxSize(), tint = fill)
        }
        Icon(painterResource(if (broken) R.drawable.ic_survival_broken_heart_outline else R.drawable.ic_survival_heart_outline),
            null, Modifier.fillMaxSize(), tint = if (filled) border else border.copy(alpha = .65f))
    }
}
