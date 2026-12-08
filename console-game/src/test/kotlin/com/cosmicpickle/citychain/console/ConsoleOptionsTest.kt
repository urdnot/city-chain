package com.cosmicpickle.citychain.console

import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter
import java.nio.file.Path

class ConsoleOptionsTest {
    @Test fun defaultsAndProfiles() {
        assertEquals(ConsoleOptions(Path.of(DEFAULT_DATABASE), Difficulty.Hard), parseOptions(emptyArray()))
        for ((name, level) in listOf("easy" to Difficulty.Easy, "medium" to Difficulty.Medium, "hard" to Difficulty.Hard)) {
            assertEquals(level, parseOptions(arrayOf("--difficulty", name)).difficulty)
        }
        assertEquals(Path.of("C:/path with spaces/cities.sqlite"), parseOptions(arrayOf("--db", "C:/path with spaces/cities.sqlite")).database)
    }
    @Test fun badArguments() {
        for (args in listOf(arrayOf("--other"), arrayOf("--db"), arrayOf("--difficulty"), arrayOf("--db", "--help"),
            arrayOf("--difficulty", "expert"), arrayOf("--difficulty", "impossible"), arrayOf("--help", "--help"))) {
            val error = StringWriter()
            assertEquals(2, runApplication(args, StringWriter(), error) { fail("Started game with bad arguments"); 0 })
            assertTrue(error.toString().startsWith("Ошибка параметров:"))
        }
    }
    @Test fun helpNeverLoadsDatabase() {
        val output = StringWriter()
        val error = StringWriter()
        assertEquals(0, runApplication(arrayOf("--help", "--db", "does-not-exist.sqlite"), output, error) { fail("Help loaded database"); 0 })
        assertTrue(output.toString().contains("--difficulty"))
        assertEquals("", error.toString())
    }
}
