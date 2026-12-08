package com.cosmicpickle.citychain.ui.game

import androidx.compose.ui.graphics.Color
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.theme.citiesColors
import com.cosmicpickle.citychain.ui.theme.citiesSemanticColors
import org.junit.Assert.*
import org.junit.Test

class ScoreGainColorsTest {
    @Test fun sameYellowTokenInBothThemesDoesNotChangePrimaryOrError() {
        for (mode in AppThemeMode.entries) {
            val scheme = citiesColors(mode)
            val token = citiesSemanticColors(mode).scoreGain
            // The explicitly chosen decorative yellow is not an AA text color on white.
            assertEquals(Color(0xFFFFD54F), token)
            val penalty = citiesSemanticColors(mode).hintPenalty
            assertTrue(penalty.red > penalty.green && penalty.red > penalty.blue)
            assertNotEquals(token, penalty)
            assertNotEquals(scheme.primary, token)
            assertNotEquals(scheme.error, token)
        }
    }
}
