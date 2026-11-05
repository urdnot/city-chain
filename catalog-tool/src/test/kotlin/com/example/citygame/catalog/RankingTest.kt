package com.example.citygame.catalog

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
        listOf(0.0 to 4, Math.nextDown(.288127) to 4, .288127 to 3, Math.nextUp(.288127) to 3,
            Math.nextDown(.4585) to 3, .4585 to 2, Math.nextUp(.4585) to 2,
            .1 to 4, .4 to 3,
            Math.nextDown(.6) to 2, .6 to 1, Math.nextUp(.6) to 1, 1.0 to 1).forEach { (f,d) -> assertEquals("F=$f",d,model.difficulty(f)) }
        listOf(Double.NaN, Double.POSITIVE_INFINITY, -.1, 1.1).forEach { value -> assertThrows(IllegalArgumentException::class.java) { model.difficulty(value) } }
    }
    @Test fun invalidParametersFail() {
        listOf("unknown" to 2.0, "weight.status" to -.1, "weight.status" to .5, "distance.scale.km" to 0.0,
            "earth.radius.km" to Double.NaN, "population.max" to 4000.0, "status.PPL" to 2.0,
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
}
