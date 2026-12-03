package com.example.citygame.session

import android.content.Context
import com.example.citygame.diagnostics.StartupProfiling
import android.os.CancellationSignal
import com.example.citygame.data.catalog.AndroidCatalogProvider
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.ai.KotlinRandomSource
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.engine.EngineCommand
import com.example.citygame.domain.engine.EngineResult
import com.example.citygame.domain.catalog.CityGameplayData

class AndroidGameRuntimeFactory internal constructor(
    private val provider: AndroidCatalogProvider,
    private val hintCostPoints: Int = 0,
    private val random: () -> RandomSource = { KotlinRandomSource() },
) : GameRuntimeFactory {
    constructor(context: Context, random: () -> RandomSource = { KotlinRandomSource() }) : this(
        AndroidCatalogProvider(context.applicationContext), context.resources.getInteger(com.example.citygame.R.integer.city_hint_cost_points), random)

    override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
        val signal = cancellation.signal()
        val bundle = StartupProfiling.measure("runtime.catalog_open", settings.language.code) { provider.getOrOpen(settings.language,signal) }
        try {
            return bundle.read(signal) {
                require(settings.language == bundle.playerLookup.language) { "Unsupported game language" }
                val sessionConfig = StartupProfiling.measure("runtime.session_config") { bundle.sessionConfig(settings.difficulty).copy(hintCostPoints = hintCostPoints) }
                val engine = StartupProfiling.measure("runtime.engine_create") { bundle.newEngine(random()) }
                object : GameRuntime {
                    override val config = sessionConfig
                    override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData> =
                        bundle.read(cancellation.signal()) {
                            cityIds.map { id ->
                                cancellation.throwIfCancelled()
                                requireNotNull(bundle.gameplayLookup.find(id)) { "Missing gameplay data: $id" }.also {
                                    check(it.cityId == id && it.language == config.language) { "Incompatible gameplay data: $id" }
                                }
                            }
                        }
                    override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult =
                        if (command is EngineCommand.Start || command is EngineCommand.MakeAiMove) StartupProfiling.measure(
                            if (command is EngineCommand.Start) "runtime.engine_start" else "runtime.ai_move") {
                            bundle.execute(engine, command, cancellation.signal())
                        } else bundle.execute(engine, command, cancellation.signal())
                    override fun close() = bundle.close()
                }
            }
        } catch (failure: Exception) {
            try { bundle.close() } catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    private fun OperationCancellation.signal() = CancellationSignal().also { signal -> onCancel { signal.cancel() } }
}
