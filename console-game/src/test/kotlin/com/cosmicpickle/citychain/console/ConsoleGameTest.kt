package com.cosmicpickle.citychain.console


import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.GameEngine
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.PlayerScoreCalculator
import com.cosmicpickle.citychain.domain.search.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*

private fun city(id: String, name: String, vararg aliases: String) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases.toList())))

private class FlushedWriter : StringWriter() {
    var flushedLength = 0
    override fun flush() { flushedLength = buffer.length }
}

private class Dialogue(cities: List<City> = listOf(city("1", "Москва"), city("2", "Астрахань"), city("3", "Нижний Новгород"), city("4", "Дубна")),
    difficulty: Difficulty = Difficulty.Hard, rank: Double = 0.2, failAiAfterStart: Boolean = false) {
    private val memory = InMemoryPlayerCitiesLookup(cities, "fixture")
    val lookup = object : PlayerCitiesLookup by memory {
        override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> = error("Fuzzy must never run")
    }
    private val ai = InMemoryAICitiesStore(cities.map { AICandidate(it, CityGameplayData(it.id, GameLanguage.Russian, 1, rank)) }, "fixture")
    var visits = 0
    private val source = object : AICitiesStore by ai {
        override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
            visits++
            if (failAiAfterStart && visits > 1) throw IOException("injected SQL failure")
            ai.visitCandidates(query, consume)
        }
    }
    val engine = GameEngine(consoleScoreTargets, lookup, ai, source, RandomSource { 0.999999 }, com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.RUSSIAN_VERSION)
    val config = SessionConfig(GameLanguage.Russian, difficulty, com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.RUSSIAN_VERSION, "fixture", PlayerScoreCalculator.VERSION)
    val snapshots = mutableListOf<GameSession>()
    val output = FlushedWriter()
    val error = StringWriter()

    fun run(vararg lines: String): Int {
        var index = 0
        val reader = object : BufferedReader(StringReader("")) {
            override fun readLine(): String? {
                check(index < 100) { "Infinite input loop" }
                assertTrue(output.toString().endsWith(": "))
                assertEquals(output.buffer.length, output.flushedLength)
                snapshots.add(requireNotNull(engine.snapshot()))
                return if (index < lines.size) lines[index++] else null
            }
        }
        return runApplication(emptyArray(), output, error) { ConsoleGame(engine, lookup, config, reader, output, "test").run() }
    }
}

class ConsoleGameTest {
    @Test fun normalExchangeAndFlush() {
        val dialogue = Dialogue()
        assertEquals(0, dialogue.run("Астрахань", "/exit"))
        val text = dialogue.output.toString()
        assertTrue(text.startsWith("Компьютер: Москва\nВаш город на «а»: "))
        assertTrue(text.contains("Город принят. Очки: ${PlayerScoreCalculator.calculatePoints(0.2)}\nКомпьютер: Нижний Новгород\nВаш город на «д»: "))
        assertEquals(2, dialogue.visits)
        assertEquals(3, dialogue.snapshots.last().history.moves.size)
        assertEquals("", dialogue.error.toString())
    }

    @Test fun noExactTypoAndInvalidMovesKeepAcceptedState() {
        val dialogue = Dialogue()
        assertEquals(0, dialogue.run("Абракадабра", "Астрахан", "Москва", "Нижний Новгород", "", "а".repeat(101), "/exit"))
        assertTrue(dialogue.output.toString().contains("Такого города нет. Попробуйте ещё раз."))
        assertTrue(dialogue.output.toString().contains("Этот город уже использован"))
        assertTrue(dialogue.output.toString().contains("Нужен город на «а»"))
        assertTrue(dialogue.output.toString().contains("Некорректное название"))
        assertTrue(dialogue.output.toString().contains("Слишком длинное название"))
        assertTrue(dialogue.snapshots.all { it === dialogue.snapshots.first() })
        assertEquals(1, dialogue.visits)
        assertEquals(0L, dialogue.snapshots.last().humanScore)
    }

    @Test fun exactAliasControlsChain() {
        val dialogue = Dialogue(listOf(city("1", "Москва"), city("2", "Алматы", "Алма-Ата"), city("3", "Анапа")))
        assertEquals(0, dialogue.run("Алма-Ата", "/exit"))
        val human = dialogue.snapshots.last().history.moves[1]
        assertEquals("Алма-Ата", human.playedName)
        assertEquals('а', human.gameLetter)
        assertEquals(LetterRange(7,8), human.letterRange)
        assertTrue(dialogue.output.toString().contains("Компьютер: Анапа"))
    }

    @Test fun ambiguousFirstUsesEngineOrderAndOneReply() {
        val dialogue = Dialogue(listOf(city("1", "Москва"), city("2", "Астрахань"), city("10", "Астрахань"), city("3", "Нижний Новгород")))
        assertEquals(0, dialogue.run("Астрахань", "/exit"))
        val after = dialogue.snapshots.last()
        assertEquals("10", after.history.moves[1].cityId) // string order from the resolver, not numeric/SQL order
        assertEquals(4L, after.revision)
        assertEquals(1, after.humanCorrectMoves)
        assertEquals(2, dialogue.visits)
        assertFalse(dialogue.output.toString().contains("Выберите"))
    }

    @Test fun unavailableFirstIsCancelledWithoutTryingSecond() {
        // First canonical key belongs to used Москва via alias; second alias belongs to unused Ялта.
        val dialogue = Dialogue(listOf(city("1", "Москва", "Астрахань"), city("2", "Ялта", "Астрахань"), city("3", "Анапа")))
        assertEquals(0, dialogue.run("Астрахань", "/exit"))
        val before = dialogue.snapshots.first()
        val after = dialogue.snapshots.last()
        assertEquals(GameStatus.HumanTurn, after.status)
        assertNull(after.pendingChoice)
        assertEquals(before.history.moves, after.history.moves)
        assertEquals(before.humanScore, after.humanScore)
        assertEquals(before.usedCityIds, after.usedCityIds)
        assertEquals(before.revision + 2, after.revision)
        assertEquals(1, dialogue.visits)
        assertTrue(dialogue.output.toString().contains("уже использован"))
    }

    @Test fun eofAndExitAreNormalAbandonment() {
        for (lines in listOf(emptyArray(), arrayOf(" /exit "))) {
            val dialogue = Dialogue()
            assertEquals(0, dialogue.run(*lines))
            assertEquals(GameResult.Abandoned, dialogue.engine.snapshot()!!.result)
            assertFalse(dialogue.output.toString().contains("победили"))
            assertEquals(1, dialogue.snapshots.size)
        }
    }

    @Test fun noAiMovesFinishesAndDoesNotAskForMoreInput() {
        val dialogue = Dialogue(listOf(city("1", "Москва"), city("2", "Астрахань")))
        assertEquals(0, dialogue.run("Астрахань"))
        assertEquals(1, dialogue.snapshots.size)
        assertEquals(GameResult.HumanWon(HumanVictoryReason.AiNoMoves), dialogue.engine.snapshot()!!.result)
        assertTrue(dialogue.output.toString().contains("У компьютера нет ходов."))
        assertTrue(dialogue.output.toString().contains("Вы победили. Итоговый счёт:"))
    }

    @Test fun scoreVictoryFinishesWithoutContinue() {
        val alphabet = "бвгджзклмнпрстфхцчшщ"
        val names = (0 until 140).map { "А${alphabet[it / alphabet.length]}${alphabet[it % alphabet.length]}а" }
        val cities = listOf(city("1", "Москва")) + names.mapIndexed { index, name -> city((index + 2).toString(), name) }
        val dialogue = Dialogue(cities, Difficulty.Easy, rank = 0.0)
        // AI selects the first unused entry, so human chooses even entries; 66 human moves reach the score target.
        assertEquals(0, dialogue.run(*(0 until 66).map { names[it * 2] }.toTypedArray()))
        val result = dialogue.engine.snapshot()!!
        assertEquals(GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached), result.result)
        assertFalse(result.continuedAfterVictory)
        assertEquals(66, result.humanCorrectMoves)
        assertEquals(6600L, result.humanScore)
        assertTrue(dialogue.output.toString().contains("Достигнута цель по очкам."))
    }

    @Test fun aiFailureDoesNotEraseHumanMoveOrDeclareVictory() {
        val dialogue = Dialogue(failAiAfterStart = true)
        assertEquals(1, dialogue.run("Астрахань"))
        assertEquals(GameStatus.AppTurn, dialogue.engine.snapshot()!!.status)
        assertEquals(1, dialogue.engine.snapshot()!!.humanCorrectMoves)
        assertTrue(dialogue.output.toString().contains("Город принят."))
        assertFalse(dialogue.output.toString().contains("победили"))
        assertTrue(dialogue.error.toString().contains("injected SQL failure"))
        assertEquals(1, dialogue.snapshots.size)
    }

    @Test fun inputIoAndInitialEngineFailuresHaveExitOne() {
        val output = StringWriter(); val error = StringWriter()
        val catalog = ConsoleCatalog(listOf(city("1", "Москва")), mapOf("1" to CityGameplayData("1", GameLanguage.Russian, 1, 0.5)), "v", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.RUSSIAN_VERSION)
        val brokenInput = object : Reader() {
            override fun read(cbuf: CharArray, off: Int, len: Int): Int = throw IOException("input failed")
            override fun close() = Unit
        }
        assertEquals(1, runApplication(emptyArray(), output, error) {
            ConsoleGame(catalog.newEngine(), catalog.playerLookup, catalog.config(Difficulty.Hard), brokenInput, output).run()
        })
        assertTrue(error.toString().contains("input failed"))
        val empty = ConsoleCatalog(emptyList(), emptyMap(), "v", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.RUSSIAN_VERSION)
        val initial = StringWriter()
        assertEquals(1, runApplication(emptyArray(), StringWriter(), initial) {
            ConsoleGame(empty.newEngine(), empty.playerLookup, empty.config(Difficulty.Hard), StringReader(""), StringWriter()).run()
        })
        assertTrue(initial.toString().contains("нет городов"))
    }
}
