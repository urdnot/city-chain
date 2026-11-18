package com.example.citygame.console

import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import java.io.Writer
import java.nio.file.Path

const val DEFAULT_DATABASE = "app/src/main/assets/catalog/cities-ru.sqlite"
const val USAGE = """Города — консольная игра
Запуск из корня проекта: console-game.bat [--db <путь>] [--difficulty <уровень>] [--language ru|en]
Уровни: easy, medium, hard, expert (по умолчанию expert).
База по умолчанию: app/src/main/assets/catalog/cities-ru.sqlite
--help — справка. /exit или конец ввода — выход из игры.
"""

data class ConsoleOptions(val database: Path, val difficulty: Difficulty, val help: Boolean = false, val language: GameLanguage = GameLanguage.Russian)

fun parseOptions(args: Array<String>): ConsoleOptions {
    var database = Path.of(DEFAULT_DATABASE)
    var difficulty = Difficulty.Expert
    var help = false
    var language = GameLanguage.Russian
    val seen = HashSet<String>()
    var index = 0
    while (index < args.size) {
        val option = args[index++]
        require(seen.add(option)) { "Параметр повторяется: $option" }
        fun value(): String {
            require(index < args.size && args[index].isNotBlank() && !args[index].startsWith("--")) { "Не указано значение $option" }
            return args[index++]
        }
        when (option) {
            "--help" -> help = true
            "--db" -> database = Path.of(value())
            "--language" -> language = requireNotNull(GameLanguage.fromCode(value())) { "Unknown language" }
            "--difficulty" -> difficulty = when (val level = value()) {
                "easy" -> Difficulty.Easy
                "medium" -> Difficulty.Medium
                "hard" -> Difficulty.Hard
                "expert" -> Difficulty.Expert
                else -> throw IllegalArgumentException("Неизвестная сложность: $level. Допустимы easy, medium, hard, expert.")
            }
            else -> throw IllegalArgumentException("Неизвестный параметр: $option")
        }
    }
    return ConsoleOptions(database, difficulty, help, language)
}

/** Separates argument failures from catalog/game failures; help never invokes [play]. */
internal fun runApplication(args: Array<String>, output: Writer, error: Writer, play: (ConsoleOptions) -> Int): Int {
    val options = try { parseOptions(args) } catch (failure: IllegalArgumentException) {
        error.write("Ошибка параметров: ${failure.message}\n$USAGE"); error.flush()
        return 2
    }
    if (options.help) { output.write(USAGE); output.flush(); return 0 }
    return try { play(options) } catch (failure: Exception) {
        error.write("Ошибка: ${failure.message ?: failure.javaClass.simpleName}\n"); error.flush()
        1
    }
}
