package com.example.citygame.session

import android.content.Context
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
    private val random: () -> RandomSource = { KotlinRandomSource() },
) : GameRuntimeFactory {
    constructor(context: Context) : this(AndroidCatalogProvider(context.applicationContext))

    override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
        val signal = cancellation.signal()
        val bundle = provider.getOrOpen(settings.language,signal)
        try {
            return bundle.read(signal) {
                require(settings.language == bundle.playerLookup.language) { "Unsupported game language" }
                val sessionConfig = bundle.sessionConfig(settings.difficulty)
                val engine = bundle.newEngine(random())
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
                        bundle.execute(engine, command, cancellation.signal())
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
