package com.example.citygame.ui.game

import androidx.compose.runtime.*
import com.example.citygame.data.settings.ImeLayoutCachePort

/** Owned by the screen host, outside the editor's composition. */
internal class ImeResizeController(val cache: ImeLayoutCachePort) {
    var closedHeight by mutableIntStateOf(0)
    var placement by mutableStateOf<ImePlacement?>(null)
    var observations by mutableIntStateOf(0)
    var observationsEnabled by mutableStateOf(true)
    fun settled(height: Int, scenario: ImeScenario) {
        if (scenario == ImeScenario.Baseline || !cache.imeCache.value.ready) return
        cache.observeImeHeight(height, scenario == ImeScenario.A)
        observations++
    }
}
