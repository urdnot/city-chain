package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.engine.SessionCheckpoint
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.MatchKind
import java.io.*

internal data class SavedParty(
    val engine: SessionCheckpoint,
    val draft: String = "",
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
    val keyboardOpen: Boolean = false,
    val boosterUnits: Long = 0,
    val boosterCarry: Long = 0,
    val answerNanos: Long? = null,
    val fastestNanos: Long? = null,
    val correctedId: String? = null,
    val silentReply: Boolean = false,
    val confirmedName: String? = null,
    val message: SavedMessage? = null,
) {
    val menuSummary get() = SavedGameSummary(engine.config.language, engine.moves.lastOrNull()?.spelling)

    init {
        require(selectionStart in 0..draft.length && selectionEnd in 0..draft.length)
        require(boosterUnits >= 0 && boosterCarry in 0..999999)
        require(answerNanos == null || answerNanos >= 0)
        require(fastestNanos == null || fastestNanos >= 0)
    }
}

internal object PartyCodec {
    private const val VERSION = 2

    fun encode(party: SavedParty): ByteArray = ByteArrayOutputStream().use { buffer ->
        DataOutputStream(buffer).use { out ->
            with(out) {
                writeInt(VERSION)
                val s = party.engine
                writeUTF(s.sessionId)
                with(s.config) {
                    writeUTF(language.code)
                    writeUTF(difficulty.name)
                    writeUTF(rulesVersion)
                    writeUTF(catalogVersion)
                    writeInt(scoringVersion)
                    writeInt(hintCostPoints)
                }
                writeLong(s.revision)
                writeUTF(when (val status = s.status) {
                    GameStatus.AppTurn -> "app"
                    GameStatus.HumanTurn -> "human"
                    GameStatus.AwaitingChoice -> "choice"
                    GameStatus.AwaitingFinishOrContinue -> "decision"
                    is GameStatus.Finished -> when (status.result) {
                        is GameResult.HumanWon -> "won"
                        is GameResult.AppWon -> "lost"
                        GameResult.Abandoned -> "abandoned"
                    }
                })
                writeUTF(s.victory?.name.orEmpty())
                writeBoolean(s.continued)
                writeUTF(s.completion?.name.orEmpty())
                writeLong(s.hintSpend)
                writeBoolean(s.hint != null)
                s.hint?.let { writeUTF(it.cityId); writeUTF(it.name) }
                writeInt(s.moves.size)
                for (m in s.moves) {
                    writeUTF(m.player.name)
                    writeUTF(m.cityId)
                    writeUTF(m.spelling)
                    writeLong(m.points)
                    writeBoolean(m.hinted)
                }
                writeUTF(s.choiceKind?.name.orEmpty())
                writeInt(s.candidates.size)
                for (c in s.candidates) { writeUTF(c.cityId); writeUTF(c.spelling); writeInt(c.distance) }
                // A draft is unrestricted before validation and can exceed writeUTF's size limit.
                writeInt(party.draft.length)
                writeChars(party.draft)
                writeInt(party.selectionStart)
                writeInt(party.selectionEnd)
                writeBoolean(party.keyboardOpen)
                writeLong(party.boosterUnits)
                writeLong(party.boosterCarry)
                writeLong(party.answerNanos ?: -1)
                writeLong(party.fastestNanos ?: -1)
                writeUTF(party.correctedId.orEmpty())
                writeBoolean(party.silentReply)
                writeBoolean(party.confirmedName != null)
                party.confirmedName?.let(::writeUTF)
                writeBoolean(party.message != null)
                party.message?.let { writeUTF(it.key); writeUTF(it.argument) }
                with(s.actions) {
                    for (action in GameAction.entries) writeInt(stock[action])
                    writeLong(earned)
                    writeInt(answers)
                    writeInt(history.size)
                    for (event in history) {
                        writeUTF(event.action.name)
                        writeInt(event.afterCities)
                        writeChar(event.letter.code)
                        writeChar(event.replacement?.code ?: 0)
                    }
                    writeInt(letters.size)
                    letters.forEach { writeChar(it.code) }
                    writeBoolean(jokerActive)
                    writeBoolean(textHint != null)
                    textHint?.let { writeUTF(it.cityId); writeUTF(it.name); writeUTF(it.input) }
                }
            }
        }
        buffer.toByteArray()
    }

    fun decode(bytes: ByteArray): SavedParty = DataInputStream(bytes.inputStream()).use {
        with(it) {
            val version = readInt()
            require(version in 1..VERSION) { "Unsupported saved game version" }
            val id = readUTF()
            val config = SessionConfig(requireNotNull(GameLanguage.fromCode(readUTF())),
                Difficulty.valueOf(readUTF()), readUTF(), readUTF(), readInt(), readInt())
            val revision = readLong()
            val phase = readUTF()
            val victory = readUTF().takeIf(String::isNotEmpty)?.let(HumanVictoryReason::valueOf)
            val continued = readBoolean()
            val completion = readUTF().takeIf(String::isNotEmpty)?.let(CompletionReason::valueOf)
            val status = when (phase) {
                "app" -> GameStatus.AppTurn
                "human" -> GameStatus.HumanTurn
                "choice" -> GameStatus.AwaitingChoice
                "decision" -> GameStatus.AwaitingFinishOrContinue
                "won" -> GameStatus.Finished(GameResult.HumanWon(requireNotNull(victory)))
                "lost" -> GameStatus.Finished(GameResult.AppWon())
                "abandoned" -> GameStatus.Finished(GameResult.Abandoned)
                else -> throw IOException("Unknown saved game phase")
            }
            val spend = readLong()
            val hint = if (readBoolean()) PaidCityHint(readUTF(), readUTF()) else null
            fun count(minBytes: Int) = readInt().also { size -> require(size in 0..available() / minBytes) }
            val moves = List(count(15)) {
                SessionCheckpoint.AcceptedMove(Player.valueOf(readUTF()), readUTF(), readUTF(), readLong(), readBoolean())
            }
            val kind = readUTF().takeIf(String::isNotEmpty)?.let(MatchKind::valueOf)
            val candidates = List(count(8)) { SessionCheckpoint.Candidate(readUTF(), readUTF(), readInt()) }
            val engine = SessionCheckpoint(id, config, revision, status, moves, victory, continued, completion,
                hint, spend, kind, candidates)
            val draft = buildString { repeat(count(2)) { append(readChar()) } }
            val party = SavedParty(engine, draft, readInt(), readInt(), readBoolean(), readLong(), readLong(),
                readLong().takeUnless { n -> n == -1L }, readLong().takeUnless { n -> n == -1L },
                readUTF().takeIf(String::isNotEmpty), readBoolean(), if (readBoolean()) readUTF() else null,
                if (available() > 0 && readBoolean()) SavedMessage(readUTF(), readUTF()) else null)
            val actions = if (version == 1) GameActions() else {
                val stock = ActionStock(readInt(), readInt(), readInt(), readInt())
                val earned = readLong()
                val answers = readInt()
                val history = List(count(12)) {
                    PlayedAction(GameAction.valueOf(readUTF()), readInt(), readChar(), readChar().takeUnless { it.code == 0 })
                }
                val letters = List(count(2)) { readChar() }
                val jokerActive = readBoolean()
                val textHint = if (readBoolean()) TextCityHint(readUTF(), readUTF(), readUTF()) else null
                GameActions(stock, earned, answers, history, letters, jokerActive, textHint)
            }
            require(available() == 0)
            party.copy(engine = engine.copy(actions = actions))
        }
    }
}
