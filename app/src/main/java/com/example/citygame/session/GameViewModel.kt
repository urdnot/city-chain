package com.example.citygame.session

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.citygame.data.scores.HighScoresRepository
import com.example.citygame.data.scores.HighScoresStorage
import com.example.citygame.data.settings.LastGameSettingsRepository
import com.example.citygame.data.settings.SettingsStorage
import com.example.citygame.data.settings.ImeLayoutCachePort
import com.example.citygame.data.settings.MemoryImeLayoutCache
import kotlinx.coroutines.CoroutineScope
import com.example.citygame.data.settings.AppearanceSettingsPort
import com.example.citygame.data.settings.MemoryAppearanceSettings

class GameViewModel(val imeLayoutCache: ImeLayoutCachePort = MemoryImeLayoutCache(),
    private val appearance: AppearanceSettingsPort = MemoryAppearanceSettings(),
    createCoordinator: (CoroutineScope) -> GameCoordinator) : ViewModel() {
    val coordinator = createCoordinator(viewModelScope)
    val state = coordinator.state
    val theme = appearance.theme
    fun toggleTheme() = appearance.toggleTheme()
    override fun onCleared() { coordinator.close() }
}

class GameViewModelFactory(
    private val settings: LastGameSettingsRepository,
    private val scores: HighScoresRepository,
    private val runtime: () -> GameRuntimeFactory,
    private val availableLanguages: List<com.example.citygame.domain.model.GameLanguage> =
        com.example.citygame.ui.localization.GamePresentationProfiles.production.languages,
    private val statistics: com.example.citygame.data.statistics.ChainStatistics? = null,
) : ViewModelProvider.Factory {
    constructor(context: Context) : this(SettingsStorage.get(context.applicationContext),
        HighScoresStorage.get(context.applicationContext), productionRuntime(context), productionLanguages(),
        com.example.citygame.data.statistics.chainStatistics(context))

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == GameViewModel::class.java)
        @Suppress("UNCHECKED_CAST")
        return GameViewModel(settings as? ImeLayoutCachePort ?: MemoryImeLayoutCache(),
            settings as? AppearanceSettingsPort ?: MemoryAppearanceSettings()) {
            scope -> GameCoordinator(scope, settings, scores, runtime(), availableLanguages = availableLanguages,
                statistics = statistics) } as T
    }
}

// Build-time declarations come from the asset pair checked by verifyCatalogAsset.
// Full runtime validation remains on the catalog worker; menu creation performs no catalog IO.
private fun productionLanguages(): List<com.example.citygame.domain.model.GameLanguage> =
    runCatching {
        com.example.citygame.ui.localization.GamePresentationProfiles.qualifiedLanguages(
            com.example.citygame.BuildConfig.CATALOG_GAME_PROFILES.split(',').map { declaration ->
                val fields = declaration.split(':')
                require(fields.size == 3)
                com.example.citygame.domain.catalog.CatalogLanguageDescriptor(
                    requireNotNull(com.example.citygame.domain.model.GameLanguage.fromCode(fields[0])),
                    mapOf("letter_rules_version" to fields[1], "normalization_version" to fields[2]))
            })
    }.getOrDefault(emptyList()).takeIf { com.example.citygame.domain.model.GameLanguage.Russian in it }
        ?: listOf(com.example.citygame.domain.model.GameLanguage.Russian)

private fun productionRuntime(context: Context): () -> GameRuntimeFactory {
    val application = context.applicationContext
    return { AndroidGameRuntimeFactory(application) }
}
