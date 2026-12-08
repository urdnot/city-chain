package com.cosmicpickle.citychain.catalog

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class RankingTest {
    private val snapshot = ModelSnapshot.load(Path.of("catalog-tool/model.properties"), Path.of("catalog-tool/cultural-centers.tsv"))
    private val model = snapshot.model
    private fun city(code: String = "PPL", population: Long = 5000, lat: Double = 55.7558, lon: Double = 37.6173) = SourceCity(1,"RU",code,lat,lon,population)

    @Test fun statusesAndUnknownCode() {
        mapOf("PPLC" to 1.0, "PPLA" to .75, "PPLA2" to .5, "PPLA3" to .35, "PPLA4" to .3, "PPL" to .25, "PPLA5" to .25, "OTHER" to .25).forEach { (code, expected) ->
            assertEquals(expected, model.calculate(city(code)).status, 0.0)
        }
    }
    @Test fun populationClampsAndUsesFloatingDivision() {
        listOf(1L, 3066L, 5000L).forEach { assertEquals(0.0, model.calculate(city(population=it)).population, 0.0) }
        listOf(10000000L, Long.MAX_VALUE).forEach { assertEquals(1.0, model.calculate(city(population=it)).population, 0.0) }
        assertTrue(model.calculate(city(population=5001)).population > 0)
    }
    @Test fun distanceAndNearestCenter() {
        assertEquals(0.0, model.distanceKm(0.0,0.0,0.0,0.0),0.0)
        assertEquals(Math.PI*6371, model.distanceKm(0.0,0.0,0.0,180.0),1e-8)
        assertTrue(model.distanceKm(90.0,0.0,-90.0,180.0).isFinite())
        assertEquals(1.0, model.calculate(city()).distance,0.0)
        val onlyFar = RankingModel(model.values, listOf(Center("ru","far","Far",0.0,0.0)))
        assertTrue(model.calculate(city()).rank >= onlyFar.calculate(city()).rank)
    }
    @Test fun exactFormulaHasIndependentComponents() {
        val r = model.calculate(city("PPLC", 10000000))
        assertEquals(1.0, r.rank, 1e-15)
        assertEquals(.2875, model.calculate(city()).rank, 1e-15)
    }
    @Test fun allDifficultyBoundariesAndNeighbors() {
        listOf(0.0 to 3, Math.nextDown(.288127) to 3, .288127 to 3, Math.nextUp(.288127) to 3,
            Math.nextDown(.4585) to 3, .4585 to 2, Math.nextUp(.4585) to 2,
            .1 to 3, .4 to 3,
            Math.nextDown(.675) to 2, .675 to 1, Math.nextUp(.675) to 1, 1.0 to 1).forEach { (f,d) -> assertEquals("F=$f",d,model.difficulty(f)) }
        listOf(Double.NaN, Double.POSITIVE_INFINITY, -.1, 1.1).forEach { value -> assertThrows(IllegalArgumentException::class.java) { model.difficulty(value) } }
    }
    @Test fun invalidParametersFail() {
        listOf("unknown" to 2.0, "weight.status" to -.1, "weight.status" to .5, "distance.scale.km" to 0.0,
            "earth.radius.km" to Double.NaN, "population.max" to 4000.0, "status.PPL" to 2.0,
            "bonus.pplc" to -.1, "bonus.pplc" to 1.1, "bonus.pplc" to Double.NaN,
            "difficulty.easy" to .2).forEach { (key,value) -> assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values + (key to value), model.centers) } }
        assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values, emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values, model.centers + model.centers.first()) }
        assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values, listOf(Center("ru","bad","Bad",91.0,0.0))) }
    }
    @Test fun strictConfigAndFrozenSnapshot() {
        assertThrows(IllegalArgumentException::class.java) { ModelSnapshot.fromBytes(snapshot.modelBytes + "weight.status=0.35\n".toByteArray(), snapshot.centerBytes) }
        assertThrows(IllegalArgumentException::class.java) { ModelSnapshot.fromBytes(snapshot.modelBytes, "language\tcenterId\tname\tlatitude\tlongitude\n".toByteArray()) }
        val temp = Files.createTempFile("model", ".properties")
        try {
            Files.write(temp,snapshot.modelBytes)
            val loaded = ModelSnapshot.load(temp,Path.of("catalog-tool/cultural-centers.tsv"))
            Files.writeString(temp,"invalid")
            assertArrayEquals(snapshot.modelBytes,loaded.modelBytes)
        } finally { Files.deleteIfExists(temp) }
    }

    @Test fun capitalBonusIsExclusiveBoundedAndVersioned() {
        val legacy = RankingModel(model.values - "bonus.pplc", model.centers, LEGACY_ALGORITHM_VERSION)
        for (code in listOf("PPLC", "PPLA", "PPLA2", "PPLA3", "PPLA4", "PPLA5", "PPL", "OTHER")) {
            val c = city(code, 100000, 0.0, 0.0)
            val base = legacy.calculate(c).rank
            assertEquals(if (code == "PPLC") base + .5 * (1 - base) else base, model.calculate(c).rank, 0.0)
            assertEquals(base, RankingModel(model.values + ("bonus.pplc" to 0.0), model.centers).calculate(c).rank, 0.0)
            assertEquals(if (code == "PPLC") 1.0 else base,
                RankingModel(model.values + ("bonus.pplc" to 1.0), model.centers).calculate(c).rank, 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values - "bonus.pplc", model.centers) }
        assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values, model.centers, LEGACY_ALGORITHM_VERSION) }
        assertThrows(IllegalArgumentException::class.java) { RankingModel(model.values, model.centers, "fr-unknown") }
        val oldBytes = snapshot.modelBytes.toString(Charsets.UTF_8).lineSequence().filterNot { it.startsWith("bonus.pplc=") }
            .joinToString("\n").toByteArray()
        assertEquals(LEGACY_ALGORITHM_VERSION, ModelSnapshot.fromBytes(oldBytes, snapshot.centerBytes, LEGACY_ALGORITHM_VERSION).model.algorithmVersion)
        assertThrows(IllegalArgumentException::class.java) { ModelSnapshot.fromBytes(oldBytes, snapshot.centerBytes) }
    }
}
