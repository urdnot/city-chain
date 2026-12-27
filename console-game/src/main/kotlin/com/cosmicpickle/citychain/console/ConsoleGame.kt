package com.cosmicpickle.citychain.console

import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import java.io.Reader
import java.io.Writer
import java.util.UUID

/** Terminal policy only. The engine owns accepted history, score and every game transition. */
class ConsoleGame(
    private val engine: GameEngine,
    private val lookup: PlayerCitiesLookup,
    private val config: SessionConfig,
    input: Reader,
    private val output: Writer,
    private val sessionId: String = UUID.randomUUID().toString(),
) {
    private val input = input.buffered()
    private val normalizer = RussianCityNameNormalizer()
    private var sequence = 0L

    private fun header() = CommandHeader("console-${++sequence}", sessionId, engine.snapshot()?.revision ?: 0L)
    private fun line(text: String) { output.write("$text\n"); output.flush() }

    fun run(): Int {
        render(applied(engine.execute(EngineCommand.Start(header(), config))))
        while (true) {
            val snapshot = requireNotNull(engine.snapshot())
            when (snapshot.status) {
                GameStatus.HumanTurn -> {
                    output.write("Ваш город на «${snapshot.requiredFirstLetter}»: "); output.flush()
                    val text = input.readLine()
                    if (text == null || text.trim() == "/exit") {
                        applied(engine.execute(EngineCommand.Abandon(header())))
                        line("Игра завершена. Итоговый счёт: ${engine.snapshot()!!.humanScore}")
                        return 0
                    }
                    submit(text)
                }
                GameStatus.AppTurn -> render(applied(engine.execute(EngineCommand.MakeAiMove(header()))))
                GameStatus.AwaitingFinishOrContinue -> render(applied(engine.execute(EngineCommand.Finish(header()))))
                is GameStatus.Finished -> {
                    val result = when (snapshot.result) {
                        is GameResult.HumanWon -> "Вы победили."
                        is GameResult.AppWon -> "Победил компьютер."
                        GameResult.Abandoned -> "Игра завершена."
                        null -> error("Отсутствует результат завершённой партии")
                    }
                    line("$result Итоговый счёт: ${snapshot.humanScore}")
                    return 0
                }
                GameStatus.AwaitingChoice -> error("Не завершено автоматическое подтверждение города")
            }
        }
    }

    private fun submit(text: String) {
        // Invalid and overlong input goes to core, whose validation rejects it before fuzzy.
        if (text.length <= CityNameResolver.MAX_INPUT_LENGTH) {
            val normalized = normalizer.normalize(text)
            if (normalized is NameNormalizationResult.Success && lookup.findExact(normalized.key).isEmpty()) {
                line("Такого города нет. Попробуйте ещё раз.")
                return
            }
        }
        var result = engine.execute(EngineCommand.Submit(header(), text))
        if (result is EngineResult.Applied && result.snapshot.status == GameStatus.AwaitingChoice) {
            val choice = requireNotNull(result.snapshot.pendingChoice)
            check(choice.matchKind == MatchKind.Exact) { "Консоль не поддерживает нечёткий выбор" }
            val first = choice.candidates.first()
            result = engine.execute(EngineCommand.Confirm(header(), choice.token, first.cityId))
            if (result is EngineResult.Rejected) {
                rejected(result)
                applied(engine.execute(EngineCommand.CancelChoice(header(), choice.token)))
                return
            }
        }
        when (result) {
            is EngineResult.Rejected -> rejected(result)
            else -> render(applied(result))
        }
    }

    private fun rejected(result: EngineResult.Rejected) {
        val reason = (result.reason as? EngineRejection.InvalidMove)?.reason ?: error("Движок отклонил команду: ${result.reason}")
        line(when (reason) {
            RejectionReason.NoMatch -> "Такого города нет. Попробуйте ещё раз."
            is RejectionReason.CityAlreadyUsed -> "Этот город уже использован. Попробуйте другой."
            is RejectionReason.WrongFirstLetter -> "Нужен город на «${reason.expected}». Попробуйте ещё раз."
            is RejectionReason.InputTooLong -> "Слишком длинное название: максимум ${reason.maximum} символов."
            is RejectionReason.InvalidName -> "Некорректное название. Введите название города русскими буквами."
            else -> error("Не удалось проверить ход: $reason")
        })
    }

    private fun applied(result: EngineResult): EngineResult.Applied = when (result) {
        is EngineResult.Applied -> result
        is EngineResult.Failed -> error(when (val failure = result.failure) {
            EngineFailure.InitialCatalogEmpty -> "В каталоге нет городов для начала партии."
            is EngineFailure.IncompatibleConfiguration -> "Несовместимая конфигурация партии: ${failure.detail}"
            is EngineFailure.CatalogInconsistent -> "Несогласованные данные каталога: ${failure.detail}"
            is EngineFailure.OperationFailed -> "Ошибка движка: ${failure.cause.message ?: failure.operation}"
        })
        else -> error("Неожиданный ответ движка: $result")
    }

    private fun render(result: EngineResult.Applied) {
        for (event in result.events) when (event) {
            is EngineEvent.MoveAccepted -> if (event.move.player == Player.App) line("Компьютер: ${event.move.playedName}")
                else line("Город принят. Очки: ${result.snapshot.humanScore}")
            is EngineEvent.HumanVictoryAchieved -> line(when (event.reason) {
                HumanVictoryReason.AiNoMoves -> "У компьютера нет ходов."
                HumanVictoryReason.ScoreTargetReached, HumanVictoryReason.BattleScoreTargetReached -> "Достигнута цель по очкам."
                HumanVictoryReason.OpponentHealthDepleted -> "Здоровье противника исчерпано."
            })
            else -> Unit
        }
    }
}
