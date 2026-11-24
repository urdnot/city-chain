package com.example.citygame.ui.about

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.example.citygame.R
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.ui.components.CitiesTopAppBar
import com.example.citygame.ui.localization.gameStrings
import com.example.citygame.ui.theme.CityGameTheme

/** Intentionally empty: information content will be designed separately. */
@Composable
internal fun AboutContent(onBack: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier.fillMaxSize().safeDrawingPadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CitiesTopAppBar(gameStrings().text(R.string.about), onClose, onBack = onBack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).testTag("about-body"))
    }
}

@Preview(showBackground = true)
@Composable
private fun AboutLightPreview() { CityGameTheme { AboutContent({}, {}) } }

@Preview(showBackground = true)
@Composable
private fun AboutDarkPreview() { CityGameTheme(AppThemeMode.Dark) { AboutContent({}, {}) } }
