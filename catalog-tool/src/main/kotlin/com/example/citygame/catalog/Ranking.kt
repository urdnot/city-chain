package com.example.citygame.catalog

import java.nio.file.Path
import kotlin.io.path.readBytes
import kotlin.math.*

data class Center(val language: String, val id: String, val name: String, val latitude: Double, val longitude: Double)
data class Ranking(val status: Double, val distance: Double, val population: Double, val rank: Double, val difficulty: Int)

class RankingModel(val values: Map<String, Double>, val centers: List<Center>, val algorithmVersion: String = ALGORITHM_VERSION) {
    init {
        require(algorithmVersion in SUPPORTED_ALGORITHM_VERSIONS) { "Unsupported ranking algorithm: $algorithmVersion" }
        val required = setOf("weight.status", "weight.distance", "weight.population", "earth.radius.km",
            "distance.scale.km", "population.min", "population.max", "status.default",
            "difficulty.easy", "difficulty.medium", "difficulty.hard") +
            if (algorithmVersion == ALGORITHM_VERSION) setOf("bonus.pplc") else emptySet()
        require(values.keys.containsAll(required)) { "Missing model keys: ${required - values.keys}" }
        require(values.keys.all { it in required || it.matches(Regex("status\\.[A-Z][A-Z0-9]*")) }) { "Unknown model key" }
        require(values.values.all { it.isFinite() }) { "Non-finite model value" }
        if (algorithmVersion == ALGORITHM_VERSION) require(value("bonus.pplc") in 0.0..1.0) { "Invalid PPLC bonus" }
        val weights = listOf(value("weight.status"), value("weight.distance"), value("weight.population"))
        require(weights.all { it >= 0 } && abs(weights.sum() - 1) <= 1e-12) { "Weights must be nonnegative and sum to 1" }
        require(value("earth.radius.km") > 0 && value("distance.scale.km") > 0) { "Invalid distance parameters" }
        require(value("population.min") > 0 && value("population.max") > value("population.min")) { "Invalid population parameters" }
        require(values.filterKeys { it.startsWith("status.") }.values.all { it in 0.0..1.0 }) { "Invalid status value" }
        require(value("difficulty.hard") > 0 && value("difficulty.hard") < value("difficulty.medium") &&
            value("difficulty.medium") < value("difficulty.easy") && value("difficulty.easy") < 1) { "Invalid thresholds" }
        require(centers.isNotEmpty() && centers.map { it.language to it.id }.distinct().size == centers.size) { "Empty/duplicate centers" }
        require(centers.all { it.language.isNotBlank() && it.id.isNotBlank() && it.name.isNotBlank() && validCoordinates(it.latitude, it.longitude) }) { "Invalid center" }
    }

    private fun value(key: String) = values.getValue(key)
    fun difficulty(rank: Double): Int {
        require(rank.isFinite() && rank in 0.0..1.0) { "Invalid familiarityRank" }
        return when {
            rank >= value("difficulty.easy") -> 1
            rank >= value("difficulty.medium") -> 2
            rank >= value("difficulty.hard") -> 3
            else -> 4
        }
    }

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        require(validCoordinates(lat1, lon1) && validCoordinates(lat2, lon2))
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = (sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)).coerceIn(0.0, 1.0)
        return 2 * value("earth.radius.km") * atan2(sqrt(a), sqrt(1 - a))
    }

    fun calculate(city: SourceCity, language: String = "ru"): Ranking {
        require(city.population > 0)
        val relevant = centers.filter { it.language == language }
        require(relevant.isNotEmpty()) { "No centers for $language" }
        val s = values["status.${city.featureCode}"] ?: value("status.default")
        val dMin = relevant.minOf { distanceKm(city.latitude, city.longitude, it.latitude, it.longitude) }
        val d = exp(-dMin / value("distance.scale.km"))
        val p = (ln(city.population.toDouble() / value("population.min")) / ln(value("population.max") / value("population.min"))).coerceIn(0.0, 1.0)
        val base = (value("weight.status") * s + value("weight.distance") * d + value("weight.population") * p).coerceIn(0.0, 1.0)
        val rank = if (algorithmVersion == ALGORITHM_VERSION && city.featureCode == "PPLC")
            base + value("bonus.pplc") * (1 - base) else base
        return Ranking(s, d, p, rank, difficulty(rank))
    }
}

data class ModelSnapshot(val modelBytes: ByteArray, val centerBytes: ByteArray, val model: RankingModel) {
    companion object {
        fun load(modelPath: Path, centersPath: Path, algorithmVersion: String = ALGORITHM_VERSION): ModelSnapshot {
            return fromBytes(modelPath.readBytes(), centersPath.readBytes(), algorithmVersion)
        }
        fun fromBytes(modelBytes: ByteArray, centerBytes: ByteArray, algorithmVersion: String = ALGORITHM_VERSION): ModelSnapshot {
            val values = linkedMapOf<String, Double>()
            strictUtf8(modelBytes).lineSequence().forEachIndexed { index, raw ->
                val line = raw.trim()
                if (line.isNotEmpty() && !line.startsWith('#') && !line.startsWith('!')) {
                    val pair = line.split('=', limit = 2)
                    require(pair.size == 2) { "Invalid model line ${index + 1}" }
                    val key = pair[0].trim()
                    require(key !in values) { "Duplicate model key: $key" }
                    values[key] = pair[1].trim().toDoubleOrNull() ?: error("Invalid number: $key")
                }
            }
            val lines = strictUtf8(centerBytes).lineSequence().filter { it.isNotEmpty() }.toList()
            require(lines.firstOrNull() == "language\tcenterId\tname\tlatitude\tlongitude") { "Invalid centers header" }
            val centers = lines.drop(1).map {
                val fields = it.split('\t')
                require(fields.size == 5) { "Invalid center row" }
                Center(fields[0], fields[1], fields[2], fields[3].toDouble(), fields[4].toDouble())
            }
            require(centers.any { it.language == "ru" }) { "No Russian centers" }
            return ModelSnapshot(modelBytes, centerBytes, RankingModel(values, centers, algorithmVersion))
        }
    }
}

fun validCoordinates(latitude: Double, longitude: Double) = latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0
