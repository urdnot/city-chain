package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.language.CitySymbolResult
import com.cosmicpickle.citychain.domain.language.RussianCityLetterRules
import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/** Toy policy experiments, intentionally not a game engine or a geographic benchmark. */
class Stage5PolicySimulationTest {
    private val names = listOf("Абакан", "Москва", "Тверь", "Ярославль")
    private val letters = listOf('а', 'м', 'т', 'я')
    private val ranks = listOf(
        listOf(0.95, 0.85, 0.75, 0.65),
        listOf(0.59, 0.55, 0.50, 0.47),
        listOf(0.45, 0.40, 0.35, 0.30),
        listOf(0.25, 0.15, 0.05, 0.00),
    )

    @Test fun seededPolicyExperimentsAreRepeatableAndNeverReuseACity() {
        val report = runExperiments()
        assertEquals(report, runExperiments())
        println(report)
    }

    private fun runExperiments(): String = buildString {
        appendLine("AI model: 16 synthetic IDs in level/name order; names A/M/T/Ya label Russian initial letters.")
        appendLine("Ranks per level in A/M/T/Ya order: $ranks")
        appendLine("100 runs/mode; Kotlin Random seeds 5005..5104 reset for each mode; letter=null at each choice.")
        appendLine("Used IDs accumulate until exhaustion; first-choice letters indicate initial selection bias.")
        appendLine("mode | cities/run | exhausted runs | first A/M/T/Ya | mean first F")
        val entries = ranks.flatMapIndexed { level, values ->
            values.mapIndexed { index, rank ->
                rankedCity("synthetic-${level + 1}-$index", names[index], minOf(3, level + 1), rank)
            }
        }
        val store = InMemoryAICitiesStore(entries, "synthetic-stage5-v1")
        val rules = RussianCityLetterRules()
        for (mode in Difficulty.entries) {
            val expectedCount = entries.count { it.data.difficulty <= DifficultyProfile.forDifficulty(mode).maxCityDifficulty }
            val firstLetters = IntArray(4)
            var firstRanks = 0.0
            var exhausted = 0
            repeat(100) { run ->
                val planner = AIMovePlanner(store, KotlinRandomSource(Random(5005 + run)))
                val used = HashSet<String>()
                repeat(expectedCount) { index ->
                    val candidate = planner.chooseMove(mode, null, used, SelectionMode.APP_MOVE)!!
                    assertTrue("Repeated cityId ${candidate.cityId}", used.add(candidate.cityId))
                    planner.recordAppMove(requireNotNull(candidate.lastLetter))
                    if (index == 0) {
                        val letter = (rules.firstSymbol(candidate.canonicalName) as CitySymbolResult.Found).letter
                        firstLetters[letters.indexOf(letter)]++
                        firstRanks += candidate.data.familiarityRank
                    }
                }
                assertEquals(expectedCount, used.size)
                assertNull(planner.chooseMove(mode, null, used, SelectionMode.APP_MOVE))
                exhausted++
            }
            assertEquals(100, firstLetters.sum())
            val average = String.format(Locale.ROOT, "%.4f", firstRanks / 100)
            appendLine("$mode | $expectedCount | $exhausted | ${firstLetters.joinToString("/")} | $average")
        }
    }.trimEnd()
}
