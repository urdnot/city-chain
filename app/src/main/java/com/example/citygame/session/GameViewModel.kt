package com.example.citygame.session

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.citygame.data.scores.HighScoresRepository
import com.example.citygame.data.scores.HighScoresStorage
import com.example.citygame.data.settings.LastGameSettingsRepository
import com.example.citygame.data.settings.SettingsStorage
import kotlinx.coroutines.CoroutineScope

class GameViewModel(createCoordinator: (CoroutineScope) -> GameCoordinator) : ViewModel() {
    val coordinator = createCoordinator(viewModelScope)
    val state = coordinator.state
    override fun onCleared() { coordinator.close() }
}

class GameViewModelFactory(
    private val settings: LastGameSettingsRepository,
    private val scores: HighScoresRepository,
    private val runtime: () -> GameRuntimeFactory,
) : ViewModelProvider.Factory {
    constructor(context: Context) : this(SettingsStorage.get(context.applicationContext),
        HighScoresStorage.get(context.applicationContext), productionRuntime(context))

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == GameViewModel::class.java)
        @Suppress("UNCHECKED_CAST")
        return GameViewModel { scope -> GameCoordinator(scope, settings, scores, runtime()) } as T
    }
}

private fun productionRuntime(context: Context): () -> GameRuntimeFactory {
    val application = context.applicationContext
    return { AndroidGameRuntimeFactory(application) }
}
