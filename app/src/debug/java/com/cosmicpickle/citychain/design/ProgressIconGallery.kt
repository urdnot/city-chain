package com.cosmicpickle.citychain.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.modeIcons
import com.cosmicpickle.citychain.data.statistics.rankIcons
import com.cosmicpickle.citychain.ui.theme.citiesScreenBackground

@Composable
internal fun ProgressIconGallery() {
    val icons = rankIcons + modeIcons + R.drawable.ic_achievement_locked
    val labels = listOf("1–9", "10", "20", "30", "40", "50", "60", "70", "80", "90", "100",
        "Free Play", "Survival", "Battle", "Locked")
    Column(Modifier.fillMaxSize().citiesScreenBackground().safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(12.dp)) {
        icons.chunked(3).forEachIndexed { row, ids ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ids.forEachIndexed { column, icon ->
                    Column(Modifier.weight(1f).padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(icon), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.onSurface)
                        Text(labels[row * 3 + column], style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
