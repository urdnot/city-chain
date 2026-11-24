package com.example.citygame.ui.game

import androidx.compose.ui.graphics.Color
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.ui.theme.citiesColors
import com.example.citygame.ui.theme.citiesSemanticColors
import org.junit.Assert.*
import org.junit.Test

class ScoreGainColorsTest {
    @Test fun sameYellowTokenInBothThemesDoesNotChangePrimaryOrError() {
        for (mode in AppThemeMode.entries) {
            val scheme = citiesColors(mode)
            val token = citiesSemanticColors(mode).scoreGain
            // The explicitly chosen decorative yellow is not an AA text color on white.
            assertEquals(Color(0xFFFFD54F), token)
            assertNotEquals(scheme.primary, token)
            assertNotEquals(scheme.error, token)
        }
    }
}
