package com.cosmicpickle.citychain.benchmark

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.search.*
import kotlin.math.ceil
import kotlin.random.Random

data class Statistics(val medianNs: Double, val p95Ns: Long, val minNs: Long, val maxNs: Long, val count: Int) {
    companion object {
        fun of(samples: List<Long>): Statistics {
            require(samples.isNotEmpty() && samples.all { it >= 0 })
            val sorted = samples.sorted()
            val n = sorted.size
            val median = if (n % 2 == 1) sorted[n/2].toDouble() else sorted[n/2-1]/2.0 + sorted[n/2]/2.0
            return Statistics(median,sorted[ceil(.95*n).toInt()-1],sorted.first(),sorted.last(),n)
        }
    }
}

data class Outcome(val status: String, val candidates: List<CityNameMatch>, val targetRank: Int?,
    val fuzzyExecuted: Boolean, val note: String) {
    val targetFound: Boolean get() = targetRank != null
    companion object {
        fun of(query: Query, result: NameResolution): Outcome {
            val candidates = when(result) { is NameResolution.Exact -> result.candidates; is NameResolution.Fuzzy -> result.candidates; else -> emptyList() }
            val index = candidates.indexOfFirst { it.name.cityId == query.cityId }
            val key = (RussianCityNameNormalizer().normalize(query.input) as? NameNormalizationResult.Success)?.key
            val status = when(result) { is NameResolution.Exact -> "Exact"; is NameResolution.Fuzzy -> "Fuzzy"; is NameResolution.Invalid -> "Invalid"; NameResolution.NoMatch -> "NoMatch" }
            val fuzzyExecuted = result !is NameResolution.Exact && result !is NameResolution.Invalid && key != null && key.length >= 4
            val note = when {
                result is NameResolution.Invalid -> result.reason.toString()
                result !is NameResolution.Exact && key != null && key.length <= 3 -> "short-key: fuzzy not run"
                else -> "-"
            }
            return Outcome(status,candidates,if(index >= 0) index+1 else null,fuzzyExecuted,note)
        }
    }
}

data class Measurement(val query: Query, val samples: List<Long>, val outcome: Outcome) {
    val statistics: Statistics get() = Statistics.of(samples)
}
data class RunResult(val measurements: List<Measurement>, val checksum: Long)

class MeasurementRunner(private val resolve: (String) -> NameResolution, private val clock: () -> Long = System::nanoTime) {
    fun run(queries: List<Query>, seed: Long, warmup: Int, iterations: Int): RunResult {
        require(warmup >= 0 && iterations >= 1)
        val random = Random(seed xor 0x610AL)
        var checksum = 0L
        fun consume(result: NameResolution): Long = when(result) {
            is NameResolution.Exact -> result.candidates.fold(1L) { acc,m -> acc*31 + m.name.cityId.hashCode() + m.distance }
            is NameResolution.Fuzzy -> result.candidates.fold(2L) { acc,m -> acc*31 + m.name.cityId.hashCode() + m.distance }
            is NameResolution.Invalid -> result.reason.hashCode().toLong()
            NameResolution.NoMatch -> 3L
        }
        repeat(warmup) { queries.indices.shuffled(random).forEach { checksum = checksum*31 + consume(resolve(queries[it].input)) } }
        val results = mutableListOf<Measurement>()
        Phase.entries.forEach { phase ->
            val group = queries.filter { it.phase == phase }
            val samples = List(group.size) { mutableListOf<Long>() }
            val outcomes = arrayOfNulls<Outcome>(group.size)
            repeat(iterations) {
                group.indices.shuffled(random).forEach { index ->
                    val query = group[index]
                    val start = clock()
                    val result = resolve(query.input)
                    val end = clock()
                    samples[index].add(end-start)
                    checksum = checksum*31 + consume(result)
                    val outcome = Outcome.of(query,result)
                    check(outcomes[index] == null || outcomes[index] == outcome) { "Nondeterministic search result for ${query.cityId}" }
                    outcomes[index] = outcome
                }
            }
            group.forEachIndexed { index,query -> results.add(Measurement(query,samples[index].toList(),requireNotNull(outcomes[index]))) }
        }
        return RunResult(results,checksum)
    }
}
