package com.cosmicpickle.citychain.session

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cosmicpickle.citychain.data.settings.LastGameSettingsRepository
import com.cosmicpickle.citychain.data.settings.SettingsStorage
import com.cosmicpickle.citychain.data.settings.ImeLayoutCachePort
import com.cosmicpickle.citychain.data.settings.MemoryImeLayoutCache
import kotlinx.coroutines.CoroutineScope
import com.cosmicpickle.citychain.data.settings.AppearanceSettingsPort
import com.cosmicpickle.citychain.data.settings.MemoryAppearanceSettings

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
    private val runtime: () -> GameRuntimeFactory,
    private val availableLanguages: List<com.cosmicpickle.citychain.domain.model.GameLanguage> =
        com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles.production.languages,
    private val statistics: com.cosmicpickle.citychain.data.statistics.ChainStatistics? = null,
    private val removeLegacyRecords: () -> Unit = {},
) : ViewModelProvider.Factory {
    private var savedGames: SavedPartyStore? = null
    constructor(context: Context) : this(SettingsStorage.get(context.applicationContext),
        productionRuntime(context), productionLanguages(),
        com.cosmicpickle.citychain.data.statistics.chainStatistics(context),
        { deleteLegacyLeaderboard(context.applicationContext) }) {
        savedGames = SavedPartyStore(context)
    }

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == GameViewModel::class.java)
        @Suppress("UNCHECKED_CAST")
        return GameViewModel(settings as? ImeLayoutCachePort ?: MemoryImeLayoutCache(),
            settings as? AppearanceSettingsPort ?: MemoryAppearanceSettings()) {
            scope -> GameCoordinator(scope, settings, runtime(), availableLanguages = availableLanguages,
                statistics = statistics, removeLegacyRecords = removeLegacyRecords).also { coordinator -> savedGames?.let(coordinator::attachSavedGames) } } as T
    }
}

internal fun deleteLegacyLeaderboard(context: Context) {
    val name = "high_scores.sqlite"
    val database = context.getDatabasePath(name)
    val files = listOf(database, java.io.File(database.path + "-journal"),
        java.io.File(database.path + "-wal"), java.io.File(database.path + "-shm"))
    if (files.any { it.exists() }) {
        context.deleteDatabase(name)
        check(files.none { it.exists() }) { "Could not delete the retired leaderboard" }
    }
}

// Build-time declarations come from the asset pair checked by verifyCatalogAsset.
// Full runtime validation remains on the catalog worker; menu creation performs no catalog IO.
private fun productionLanguages(): List<com.cosmicpickle.citychain.domain.model.GameLanguage> =
    runCatching {
        com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles.qualifiedLanguages(
            com.cosmicpickle.citychain.BuildConfig.CATALOG_GAME_PROFILES.split(',').map { declaration ->
                val fields = declaration.split(':')
                require(fields.size == 3)
                com.cosmicpickle.citychain.domain.catalog.CatalogLanguageDescriptor(
                    requireNotNull(com.cosmicpickle.citychain.domain.model.GameLanguage.fromCode(fields[0])),
                    mapOf("letter_rules_version" to fields[1], "normalization_version" to fields[2]))
            })
    }.getOrDefault(emptyList()).takeIf { com.cosmicpickle.citychain.domain.model.GameLanguage.Russian in it }
        ?: listOf(com.cosmicpickle.citychain.domain.model.GameLanguage.Russian)

private fun productionRuntime(context: Context): () -> GameRuntimeFactory {
    val application = context.applicationContext
    return { AndroidGameRuntimeFactory(application) }
}
