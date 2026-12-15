package com.cosmicpickle.citychain.session

import android.content.Context
import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.scoring.BoosterRules
import com.cosmicpickle.citychain.diagnostics.StartupProfiling
import android.os.CancellationSignal
import com.cosmicpickle.citychain.data.catalog.AndroidCatalogProvider
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.ai.KotlinRandomSource
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.engine.EngineCommand
import com.cosmicpickle.citychain.domain.engine.EngineResult
import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import com.cosmicpickle.citychain.domain.model.ActionReward
import com.cosmicpickle.citychain.domain.model.ActionRewards

internal fun android.content.res.Resources.scoreTargets() = ScoreTargets(
    getInteger(R.integer.victory_easy_score).toLong(),
    getInteger(R.integer.victory_medium_score).toLong(),
    getInteger(R.integer.victory_hard_score).toLong(),
)

class AndroidGameRuntimeFactory internal constructor(
    private val provider: AndroidCatalogProvider,
    internal val targets: ScoreTargets,
    private val hintCostPoints: Int = 0,
    private val rules: BoosterRules = BoosterRules(),
    private val actionRewards: ActionRewards? = null,
    private val random: () -> RandomSource = { KotlinRandomSource() },
) : GameRuntimeFactory {
    constructor(context: Context, random: () -> RandomSource = { KotlinRandomSource() }) : this(
        AndroidCatalogProvider(context.applicationContext),
        context.resources.scoreTargets(),
        context.resources.getInteger(R.integer.city_hint_cost_points),
        with(context.resources) { BoosterRules(
            bonus = getInteger(R.integer.booster_bonus), hintPenalty = getInteger(R.integer.booster_hint_penalty),
            capacities = getIntArray(R.array.booster_capacities),
            decayRates = getIntArray(R.array.booster_decay_rates),
            transitionMs = getInteger(R.integer.booster_transition_ms),
        ) }, with(context.resources) {
            ActionRewards(
                skip = ActionReward(getInteger(R.integer.action_skip_points), getInteger(R.integer.action_skip_limit)),
                textHint = ActionReward(getInteger(R.integer.action_text_hint_answers), getInteger(R.integer.action_text_hint_limit)),
                changeLetter = ActionReward(getInteger(R.integer.action_change_letter_points), getInteger(R.integer.action_change_letter_limit)),
                joker = ActionReward(getInteger(R.integer.action_joker_points), getInteger(R.integer.action_joker_limit)),
            )
        }, random)

    override fun boosterRules() = rules

    override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
        val signal = cancellation.signal()
        val bundle = StartupProfiling.measure("runtime.catalog_open", settings.language.code) { provider.getOrOpen(settings.language,signal) }
        try {
            return bundle.read(signal) {
                require(settings.language == bundle.playerLookup.language) { "Unsupported game language" }
                val sessionConfig = StartupProfiling.measure("runtime.session_config") { bundle.sessionConfig(settings.difficulty).copy(hintCostPoints = hintCostPoints) }
                val engine = StartupProfiling.measure("runtime.engine_create") { bundle.newEngine(targets, random(), actionRewards) }
                object : GameRuntime {
                    override val config = sessionConfig
                    override fun restore(saved: com.cosmicpickle.citychain.domain.engine.SessionCheckpoint, cancellation: OperationCancellation) =
                        bundle.read(cancellation.signal()) { engine.restore(saved) }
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
