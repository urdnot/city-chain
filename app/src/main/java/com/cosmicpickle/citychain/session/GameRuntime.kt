package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.engine.EngineCommand
import com.cosmicpickle.citychain.domain.engine.EngineResult
import com.cosmicpickle.citychain.domain.model.SessionConfig
import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

/** Cooperative cancellation for synchronous work, including native SQLite operations. */
class OperationCancellation {
    private var cancelled = false
    private val listeners = mutableListOf<() -> Unit>()
    fun onCancel(listener: () -> Unit) {
        val notify = synchronized(this) { if (cancelled) true else { listeners.add(listener); false } }
        if (notify) listener()
    }
    fun cancel() {
        val callbacks = synchronized(this) {
            if (cancelled) return
            cancelled = true
            listeners.toList().also { listeners.clear() }
        }
        callbacks.forEach { it() }
    }
    fun throwIfCancelled() { synchronized(this) { if (cancelled) throw CancellationException("Operation cancelled") } }
}

interface GameRuntime {
    fun restore(saved: com.cosmicpickle.citychain.domain.engine.SessionCheckpoint, cancellation: OperationCancellation):
        com.cosmicpickle.citychain.domain.model.GameSession = error("Runtime does not support session restoration")
    val config: SessionConfig
    fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData>
    fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult
    fun close()
}
fun interface GameRuntimeFactory {
    fun actionRewards(): com.cosmicpickle.citychain.domain.model.ActionRewards? = null
    fun boosterRules() = com.cosmicpickle.citychain.domain.scoring.BoosterRules()
    fun survivalRules() = com.cosmicpickle.citychain.domain.model.SurvivalRules()
    fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime
}

/** FIFO worker. Closing is scheduled behind active work, never awaited on Main. */
interface GameWorker {
    fun execute(action: () -> Unit)
    fun close()
}
class SerialGameWorker : GameWorker {
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "citygame-session") }
    override fun execute(action: () -> Unit) { executor.execute(action) }
    override fun close() { executor.shutdown() }
}
