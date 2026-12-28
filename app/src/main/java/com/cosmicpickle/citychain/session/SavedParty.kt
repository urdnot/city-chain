package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.statistics.*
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
    val finishConfirmed: Boolean = false,
    val message: SavedMessage? = null,
    val obsoleteTimedParty: Boolean = false,
    val rewards: PartyRewards? = null,
    val modeStatistics: ModePartyStatistics? = null,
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
    private const val VERSION = 10

    fun encode(party: SavedParty): ByteArray = ByteArrayOutputStream().use { buffer ->
        DataOutputStream(buffer).use { out ->
            with(out) {
                writeInt(when {
                    party.modeStatistics == null -> 7
                    party.modeStatistics.achievements == null -> 9
                    else -> VERSION
                })
                val s = party.engine
                writeUTF(s.sessionId)
                with(s.config) {
                    writeUTF(language.code)
                    writeUTF(difficulty.name)
                    writeUTF(rulesVersion)
                    writeUTF(catalogVersion)
                    writeInt(scoringVersion)
                    writeInt(hintCostPoints)
                    writeBoolean(battle)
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
                    // Version 7 adds the doubled-award bit to the existing one-byte hint field.
                    writeByte(if (m.battleDoubled) 2 else if (m.hinted) 1 else 0)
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
                writeBoolean(party.finishConfirmed)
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
                        writeUTF(event.origin.name)
                    }
                    writeInt(letters.size)
                    letters.forEach { writeChar(it.code) }
                    writeBoolean(jokerActive)
                    writeBoolean(textHint != null)
                    textHint?.let { writeUTF(it.cityId); writeUTF(it.name); writeUTF(it.input) }
                }
                s.survival?.let { writeInt(it.lives); writeInt(it.slots); writeInt(it.maxLives) }
                writeBoolean(s.battle != null)
                s.battle?.let { battle ->
                    writeInt(battle.maximumHealth); writeInt(battle.health); writeInt(battle.shieldValue)
                    writeInt(battle.initialEndings); writeInt(battle.extraEndings)
                    writeInt(battle.shields.size)
                    for (shield in battle.shields) {
                        when (shield) {
                            is BattleShield.Ending -> { writeByte(0); writeChar(shield.letter.code) }
                            is BattleShield.Length -> { writeByte(1); writeInt(shield.minimum) }
                            is BattleShield.Country -> writeByte(2)
                        }
                        writeInt(shield.required)
                    }
                    writeInt(battle.removed); writeInt(battle.progress); writeUTF(battle.country.orEmpty())
                    writeInt(battle.attackEndings.size); battle.attackEndings.forEach { writeChar(it.code) }
                }
                writeBoolean(party.rewards != null)
                party.rewards?.let { writePartyRewards(it) }
                party.modeStatistics?.let {
                    writeLong(it.generation)
                    writeLong(it.activeNanos)
                    writeLong(it.attacks)
                    writeLong(it.matches)
                    writeLong(it.lastShieldRemovedAtNanos ?: -1)
                    it.achievements?.let { state -> writeAchievements(state) }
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
                Difficulty.valueOf(readUTF()), readUTF(), readUTF(), readInt(), readInt(), version >= 5 && readBoolean())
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
                "lost" -> GameStatus.Finished(GameResult.AppWon(
                    if (completion == CompletionReason.LivesExhausted) HumanDefeatReason.LivesExhausted else HumanDefeatReason.HumanSurrendered))
                "abandoned" -> GameStatus.Finished(GameResult.Abandoned)
                else -> throw IOException("Unknown saved game phase")
            }
            val spend = readLong()
            val hint = if (readBoolean()) PaidCityHint(readUTF(), readUTF()) else null
            fun count(minBytes: Int) = readInt().also { size -> require(size in 0..available() / minBytes) }
            val moves = List(count(15)) {
                val player = Player.valueOf(readUTF())
                val city = readUTF()
                val spelling = readUTF()
                val points = readLong()
                val flags = readUnsignedByte()
                require(flags in 0..if (version >= 7) 2 else 1)
                SessionCheckpoint.AcceptedMove(player, city, spelling, points, flags == 1, flags == 2)
            }
            val kind = readUTF().takeIf(String::isNotEmpty)?.let(MatchKind::valueOf)
            val candidates = List(count(8)) { SessionCheckpoint.Candidate(readUTF(), readUTF(), readInt()) }
            val engine = SessionCheckpoint(id, config, revision, status, moves, victory, continued, completion,
                hint, spend, kind, candidates)
            val draft = buildString { repeat(count(2)) { append(readChar()) } }
            fun readFinishConfirmation(): Boolean {
                val confirmed = readBoolean()
                if (version < 3 && confirmed) readUTF() // Consume the retired nickname field.
                return confirmed
            }
            val party = SavedParty(engine, draft, readInt(), readInt(), readBoolean(), readLong(), readLong(),
                readLong().takeUnless { n -> n == -1L }, readLong().takeUnless { n -> n == -1L },
                readUTF().takeIf(String::isNotEmpty), readBoolean(), readFinishConfirmation(),
                if (available() > 0 && readBoolean()) SavedMessage(readUTF(), readUTF()) else null)
            val actions = if (version == 1) GameActions() else {
                val stock = ActionStock(readInt(), readInt(), readInt(), readInt())
                val earned = readLong()
                val answers = readInt()
                val history = List(count(12)) {
                    PlayedAction(GameAction.valueOf(readUTF()), readInt(), readChar(), readChar().takeUnless { it.code == 0 },
                        if (version >= 4) HistoryActionOrigin.valueOf(readUTF()) else HistoryActionOrigin.Resource)
                }
                val letters = List(count(2)) { readChar() }
                val jokerActive = readBoolean()
                val textHint = if (readBoolean()) TextCityHint(readUTF(), readUTF(), readUTF()) else null
                GameActions(stock, earned, answers, history, letters, jokerActive, textHint)
            }
            val survival = if (!config.timed) null else if (version >= 4)
                SurvivalState(readInt(), readInt(), readInt()) else SurvivalRules().start()
            val battle = if (version >= 5 && readBoolean()) {
                val maximum = readInt(); val health = readInt(); val value = readInt()
                val initial = readInt(); val extra = readInt()
                val shields = List(readInt().also { require(it in 1..4) }) {
                    when (readByte().toInt()) {
                        0 -> BattleShield.Ending(readChar(), readInt())
                        1 -> BattleShield.Length(readInt(), readInt())
                        2 -> BattleShield.Country(readInt())
                        else -> throw IOException("Unknown battle shield")
                    }
                }
                val removed = readInt(); val progress = readInt(); val country = readUTF().takeIf(String::isNotEmpty)
                val endings = List(readInt().also { require(it in 1..5) }) { readChar() }
                BattleState(maximum, health, shields, removed, progress, country, endings, value, initial, extra)
                    .also { it.validateLanguage(config.language) }
            } else null
            val rewards = if (version >= 6 && readBoolean()) readPartyRewards(revision) else null
            // Version 8 only recorded the timestamp when the last shield was removed.
            val modeStatistics = if (version >= 8) ModePartyStatistics(
                readLong(), readLong(), readLong(), readLong(), readLong().takeUnless { it == -1L },
                if (version >= 10) readAchievements(revision) else null) else null
            require(available() == 0)
            require(if (config.battle) battle != null || revision == 0L && moves.isEmpty() else battle == null)
            party.copy(engine = engine.copy(actions = actions, survival = survival, battle = battle),
                obsoleteTimedParty = version < 5 && config.difficulty != Difficulty.Easy && status !is GameStatus.Finished && !party.finishConfirmed,
                rewards = rewards, modeStatistics = modeStatistics)
        }
    }
}

private fun DataOutputStream.writeAchievements(state: PartyAchievements) {
    writeLong(state.revision)
    for (counts in listOf(state.runs, state.best)) {
        writeInt(counts.size)
        counts.forEach { (key, value) -> writeUTF(key.name); writeInt(value) }
    }
    writeInt(state.countries.size)
    state.countries.forEach(::writeUTF)
    writeChar(state.lastLetter?.code ?: 0)
    writeInt(state.lastLength)
    writeLong(state.peak)
    writeBoolean(state.paid)
    writeBoolean(state.assisted)
    writeBoolean(state.hintThisTurn)
    writeBoolean(state.changeThisTurn)
    writeChar(state.replacement?.code ?: 0)
    writeByte(state.answeredChanges)
}

private fun DataInputStream.readAchievements(engineRevision: Long): PartyAchievements {
    fun counts() = buildMap {
        repeat(readInt().also { require(it in 0..Metric.entries.size) }) {
            put(Metric.valueOf(readUTF()), readInt().also { require(it > 0) })
        }
    }
    fun letter() = readChar().takeIf { it.code != 0 }
    return PartyAchievements(
        revision = readLong().also { require(it in 0..engineRevision) },
        runs = counts(), best = counts(),
        countries = List(readInt().also { require(it in 0..676) }) { readUTF().also { require(it.length == 2) } },
        lastLetter = letter(), lastLength = readInt().also { require(it >= 0) },
        peak = readLong().also { require(it >= 0) },
        paid = readBoolean(), assisted = readBoolean(), hintThisTurn = readBoolean(),
        changeThisTurn = readBoolean(), replacement = letter(),
        answeredChanges = readUnsignedByte().also { require(it <= AchievementLimits.ANSWERED_CHANGES) },
    )
}

private fun DataOutputStream.writePartyRewards(rewards: PartyRewards) {
    writeLong(rewards.resetVersion)
    writeLong(rewards.revision)
    writeUTF(rewards.textHintCityId.orEmpty())
    writeUTF(rewards.finishOutcome?.name.orEmpty())
    val baseline = rewards.baseline
    writeBoolean(baseline != null)
    if (baseline != null) {
        writeInt(baseline.chain ?: -1)
        writeLong(baseline.fastestNanos ?: -1)
        writeInt(baseline.countries ?: -1)
        writeLong(baseline.score ?: -1)
        writeDouble(baseline.kilometers ?: -1.0)
        writeBoolean(baseline.name != null)
        baseline.name?.let { name ->
            writeUTF(name.cityId)
            writeUTF(name.language)
            writeUTF(name.spelling)
            writeInt(name.letters)
        }
    }
    with(rewards.bonuses) {
        writeInt(counts.size)
        counts.forEach { (type, count) -> writeUTF(type.name); writeInt(count) }
        writeInt(continents.size)
        continents.forEach { (continent, count) -> writeUTF(continent.name); writeInt(count) }
        writeInt(initialLetters.size)
        initialLetters.forEach { writeChar(it.code) }
        writeInt(streaks.size)
        streaks.forEach { (type, streak) -> writeUTF(type.name); writeUTF(streak.key); writeInt(streak.size) }
    }
}

private fun DataInputStream.readPartyRewards(engineRevision: Long): PartyRewards {
    val generation = readLong().also { require(it >= 0) }
    val revision = readLong().also { require(it in 0..engineRevision) }
    val textHint = readUTF().ifEmpty { null }
    val outcome = readUTF().ifEmpty { null }?.let(SessionOutcome::valueOf)
    val baseline = if (readBoolean()) {
        val chain = readInt().takeIf { it >= 0 }
        val fastest = readLong().takeIf { it >= 0 }
        val countries = readInt().takeIf { it >= 0 }
        val score = readLong().takeIf { it >= 0 }
        val kilometers = readDouble().takeIf { it >= 0 && it.isFinite() }
        val name = if (readBoolean()) LongestName(readUTF(), readUTF(), readUTF(), readInt()) else null
        Milestones(chain, fastest, countries, name, score, kilometers)
    } else null
    fun size(max: Int) = readInt().also { require(it in 0..max) }
    fun positive() = readInt().also { require(it > 0) }
    val counts = buildMap {
        repeat(size(XpBonus.entries.size)) { put(XpBonus.valueOf(readUTF()), positive()) }
    }
    val continents = buildMap {
        repeat(size(XpContinent.entries.size)) { put(XpContinent.valueOf(readUTF()), positive()) }
    }
    val letters = buildSet {
        repeat(size(Char.MAX_VALUE.code)) { add(readChar()) }
    }
    val streaks = buildMap {
        repeat(size(XpBonus.entries.size)) { put(XpBonus.valueOf(readUTF()), XpStreak(readUTF(), positive())) }
    }
    return PartyRewards(generation, baseline, revision, SessionBonusProgress(counts, continents, letters, streaks),
        textHint, outcome)
}
