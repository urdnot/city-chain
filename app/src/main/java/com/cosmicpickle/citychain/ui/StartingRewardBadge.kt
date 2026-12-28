package com.cosmicpickle.citychain.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.StartingReward
import com.cosmicpickle.citychain.ui.game.SurvivalHeart
import com.cosmicpickle.citychain.ui.game.icon
import com.cosmicpickle.citychain.ui.localization.GameStrings

internal fun GameStrings.achievementState(status: String, reward: StartingReward?): String {
    val description = when (reward) {
        null -> return status
        StartingReward.Life -> R.string.starting_reward_life
        StartingReward.Skip -> R.string.starting_reward_skip
        StartingReward.TextHint -> R.string.starting_reward_text_hint
        StartingReward.ChangeLetter -> R.string.starting_reward_change_letter
        StartingReward.Joker -> R.string.starting_reward_joker
    }
    return "$status. ${text(description)}"
}

@Composable
internal fun StartingRewardBadge(reward: StartingReward, modifier: Modifier = Modifier) {
    val ink = awardCardColors().ink
    // The parent card announces the benefit together with its earned state.
    Row(modifier.testTag("starting-reward-${reward.name}").clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("+1", color = ink, fontSize = 15.sp, lineHeight = 20.sp, softWrap = false,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val action = reward.action
        if (action == null) SurvivalHeart(Modifier.size(20.dp))
        else Icon(painterResource(action.icon), null, Modifier.size(20.dp), tint = ink)
    }
}
