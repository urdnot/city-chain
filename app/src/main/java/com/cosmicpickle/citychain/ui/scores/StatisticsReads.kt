package com.cosmicpickle.citychain.ui.scores

import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.data.statistics.PlayerProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal data class CountryMapData(val shapes: List<CountryShape>, val counts: Map<String, Long>)

internal data class StatisticsReadResult<T : Any>(val value: T? = null, val failed: Boolean = false)

/** Retain the last success while a replacement read is in progress or has failed. */
internal class StatisticsRead<T : Any>(private val scope: CoroutineScope, private val read: () -> Flow<T>) {
    private val current = MutableStateFlow(StatisticsReadResult<T>())
    val state = current.asStateFlow()
    private var job: Job? = null

    fun retry() = observe(current.value.value)

    fun observe(previous: T?) {
        job?.cancel()
        current.value = StatisticsReadResult(previous)
        job = scope.launch {
            try {
                read().collect { current.value = StatisticsReadResult(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(failed = true)
            }
        }
    }
}

internal class StatisticsReads(
    scope: CoroutineScope,
    repository: ChainStatistics?,
    loadShapes: suspend () -> List<CountryShape>,
) {
    val history = StatisticsRead(scope) { repository?.history() ?: flowOf(emptyList()) }
    val milestones = StatisticsRead(scope) { repository?.milestones ?: flowOf(Milestones()) }
    val progress = StatisticsRead(scope) { repository?.progress ?: flowOf(PlayerProgress()) }
    val countries = StatisticsRead<CountryMapData>(scope) {
        flow {
            val shapes = loadShapes()
            val counts = repository?.countries ?: flowOf(emptyMap())
            emitAll(counts.map { CountryMapData(shapes, it) })
        }
    }
    private var started = false

    fun start() {
        if (started) return
        started = true
        history.retry()
        countries.retry()
        milestones.retry()
        progress.retry()
    }

    fun cleared() {
        if (!started) return
        history.observe(emptyList())
        countries.observe(countries.state.value.value?.copy(counts = emptyMap()))
        milestones.observe(Milestones())
        progress.observe(PlayerProgress())
    }
}
