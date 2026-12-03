package com.example.citygame.session

import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.engine.EngineCommand
import com.example.citygame.domain.engine.EngineResult
import com.example.citygame.domain.model.SessionConfig
import com.example.citygame.domain.catalog.CityGameplayData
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
    val config: SessionConfig
    fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData>
    fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult
    fun close()
}
fun interface GameRuntimeFactory {
    fun boosterRules() = com.example.citygame.domain.scoring.BoosterRules()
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
