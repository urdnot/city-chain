package com.cosmicpickle.citychain.data.statistics

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty
import kotlinx.coroutines.flow.*

interface ChainStatistics {
    fun history(): Flow<List<Int>>
    val countries: Flow<Map<String, Long>>
    val milestones: Flow<Milestones>
    val progress: Flow<PlayerProgress> get() = flowOf(PlayerProgress())
    suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones = Milestones(chain = length))
}

internal object RemoveLanguageQueues : DataMigration<Preferences> {
    private val obsolete = listOf("ru", "uk", "en", "es").flatMap { code ->
        listOf(stringPreferencesKey("lengths_$code"), stringPreferencesKey("last_$code"))
    }

    override suspend fun shouldMigrate(currentData: Preferences) = obsolete.any { it in currentData }

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        removeFrom(this)
    }

    fun removeFrom(prefs: MutablePreferences) { obsolete.forEach { prefs.remove(it) } }

    override suspend fun cleanUp() = Unit
}

private val Context.chainStore by preferencesDataStore(
    name = "chain_statistics",
    produceMigrations = { context ->
        listOf(RemoveLanguageQueues, RemoveTestAchievements, RestoreEarnedOrder(ExperienceRules.from(context.resources)))
    },
)

internal fun chainStatistics(context: Context): ChainStatistics = StoredChains(
    context.applicationContext.chainStore, context.resources.getInteger(R.integer.statistics_capacity),
    SessionXpRules.from(context.resources),
)

private val lastSession = stringPreferencesKey("processed_session_v2")
private val lastReward = stringPreferencesKey("session_reward_v1")
private val lastAchievements = stringPreferencesKey("session_achievements_v1")

private fun Preferences.lastAwards(sessionId: String): List<AchievementDefinition> {
    val ids = this[lastAchievements]?.takeIf { it.substringBeforeLast(':', "") == sessionId }
        ?.substringAfterLast(':')?.split(',')?.toSet() ?: return emptyList()
    return achievementCatalog.filter { it.id in ids }
}

internal data class RewardBaseline(
    val generation: Long,
    val milestones: Milestones,
    val startingRewards: List<StartingReward>,
)

internal class StoredChains(
    private val store: DataStore<Preferences>,
    private val capacity: Int,
    val xpRules: SessionXpRules? = null,
) : ChainStatistics {
    init { require(capacity > 0) }

    private val key = stringPreferencesKey("results_history_v2")
    private val pending = booleanPreferencesKey("achievements_reset_pending")
    private val resetVersion = longPreferencesKey("achievements_reset_generation")

    suspend fun rewardBaseline(): RewardBaseline {
        val prefs = store.data.first()
        val level = xpRules?.levels?.at(ProgressKeys.xp(prefs))?.level ?: 1
        return RewardBaseline(prefs[resetVersion] ?: 0L, MilestoneKeys.read(prefs),
            startingRewards(ProgressKeys.readAchievements(prefs), level))
    }

    // Caller serializes this with session writes. Consume any pending reset from older versions.
    suspend fun reset(requested: Boolean) {
        store.edit { prefs ->
            if (!requested && prefs[pending] != true) return@edit
            val keys = prefs.asMap().keys.filter { it == key || it == lastSession || it == pending || it == lastReward || it == lastAchievements ||
                it in MilestoneKeys.all || it.name.startsWith(countryPrefix) || ProgressKeys.owns(it) ||
                ModeKeys.owns(it) || AchievementLedger.owns(it) }
            keys.forEach { prefs.remove(it) }
            prefs[resetVersion] = Math.incrementExact(prefs[resetVersion] ?: 0L)
            RemoveLanguageQueues.removeFrom(prefs)
        }
    }

    // Only nonnegative integers are written. Preserve order and repeated values.
    private fun decode(raw: String?): List<Int> {
        if (raw == null || raw == "[]") return emptyList()
        require(raw.startsWith("[") && raw.endsWith("]"))
        return raw.substring(1, raw.lastIndex).split(',').map { it.toInt().also { n -> require(n >= 0) } }
    }

    override fun history() =
        store.data.map { decode(it[key]) }.distinctUntilChanged()

    private val countryPrefix = "country_"
    override val countries = store.data.map { prefs ->
        prefs.asMap().entries.filter { it.key.name.startsWith(countryPrefix) }.associate {
            it.key.name.removePrefix(countryPrefix) to (it.value as Long)
        }
    }.distinctUntilChanged()

    override val milestones = store.data.map { MilestoneKeys.read(it) }.distinctUntilChanged()

    override val progress = store.data.map(ProgressKeys::read).distinctUntilChanged()

    suspend fun writeProgress(value: PlayerProgress) {
        store.edit { prefs ->
            ProgressKeys.write(prefs, value)
            value.modeStatistics.forEach { (mode, statistics) -> ModeKeys.write(prefs, mode, statistics) }
        }
    }

    suspend fun registerModeStart(sessionId: String, mode: Difficulty, generation: Long) {
        store.edit { prefs ->
            if ((prefs[resetVersion] ?: 0L) != generation || prefs[ModeKeys.started] == sessionId ||
                prefs[lastSession] == sessionId) return@edit
            val current = ModeKeys.read(prefs, mode) ?: ModeStatistics()
            ModeKeys.write(prefs, mode, current.copy(starts = Math.incrementExact(current.starts)))
            prefs[ModeKeys.started] = sessionId
        }
    }

    override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) {
        require(length >= 0)
        store.edit { prefs ->
            if (prefs[lastSession] == sessionId) return@edit
            appendStatistics(prefs, length, countries, records)
            prefs.remove(lastReward)
            prefs.remove(lastAchievements)
            prefs[lastSession] = sessionId
        }
    }

    suspend fun complete(
        sessionId: String,
        generation: Long,
        reward: SessionReward,
        length: Int?,
        countries: Map<String, Int>,
        records: Milestones,
        modeResult: ModeSessionResult? = null,
        achievements: AchievementResult? = null,
    ): SessionResults {
        val saved = store.edit { prefs ->
            if ((prefs[resetVersion] ?: 0L) != generation || prefs[lastSession] == sessionId) return@edit
            val previousXp = ProgressKeys.xp(prefs)
            val currentXp = Math.addExact(previousXp, reward.totalXp)
            val previous = ProgressKeys.readAchievements(prefs)
            var currentAchievements = previous
            if (length != null) appendStatistics(prefs, length, countries, records)
            ProgressKeys.writeXp(prefs, currentXp)
            if (modeResult != null && modeResult.generation == generation && prefs[ModeKeys.started] == sessionId) {
                val mode = modeResult.mode
                val current = requireNotNull(ModeKeys.read(prefs, mode))
                ModeKeys.write(prefs, mode, current.addFinalized(modeResult, reward))
                if (achievements != null) {
                    currentAchievements = AchievementLedger.merge(prefs, previous, achievements, modeResult, reward)
                    ProgressKeys.writeAchievements(prefs, currentAchievements)
                }
            }
            // Level milestones also apply to resumed games without per-move achievement data.
            val levels = xpRules?.levels
            val earned = newlyEarnedAchievementIds(
                previous, levels?.at(previousXp)?.level ?: 1,
                currentAchievements, levels?.at(currentXp)?.level ?: 1,
            )
            if (earned.isEmpty()) {
                prefs.remove(lastAchievements)
            } else {
                prefs[lastAchievements] = earned.joinToString(",", prefix = "$sessionId:")
                ProgressKeys.writeOrder(prefs, earned + ProgressKeys.readOrder(prefs))
            }
            prefs[lastReward] = encodeReward(reward, previousXp)
            prefs[lastSession] = sessionId
        }
        return readResult(saved, sessionId) ?: SessionResults(sessionId, reward.score, reward.outcome)
    }

    suspend fun completedReward(sessionId: String): SessionResults? = readResult(store.data.first(), sessionId)

    private fun readResult(prefs: Preferences, sessionId: String): SessionResults? {
        if (prefs[lastSession] != sessionId) return null
        val reward = prefs[lastReward] ?: return null
        return decodeReward(sessionId, reward, prefs.lastAwards(sessionId).map { it.id })
    }

    private fun appendStatistics(prefs: MutablePreferences, length: Int, countries: Map<String, Int>, records: Milestones) {
        prefs[key] = (decode(prefs[key]) + length).takeLast(capacity).joinToString(",", "[", "]")
        for ((code, count) in countries) {
            require(code.length == 2 && code.all { it in 'A'..'Z' } && count > 0)
            val total = longPreferencesKey(countryPrefix + code)
            prefs[total] = Math.addExact(prefs[total] ?: 0L, count.toLong())
        }
        MilestoneKeys.update(prefs, records)
    }
}

private fun encodeReward(reward: SessionReward, previousXp: Long): String = buildString {
    append(previousXp).append(',').append(reward.score).append(',').append(reward.outcome.name)
    append(',').append(reward.baseXp).append(',').append(reward.victoryXp ?: -1).append(',').append(reward.totalXp)
    for (bonus in reward.bonuses) {
        append(',').append(bonus.type.name).append(':').append(bonus.count).append(':').append(bonus.xp)
    }
}

private fun decodeReward(sessionId: String, raw: String, ids: List<String>): SessionResults {
    val fields = raw.split(',')
    val previousXp = fields[0].toLong()
    val score = fields[1].toLong()
    val outcome = SessionOutcome.valueOf(fields[2])
    val bonuses = fields.drop(6).map { row ->
        val (type, count, xp) = row.split(':')
        XpBonusAward(XpBonus.valueOf(type), count.toInt(), xp.toLong())
    }
    val total = fields[5].toLong()
    val reward = SessionReward(score, outcome, fields[3].toLong(), bonuses, fields[4].toLong().takeIf { it >= 0 }, total)
    return SessionResults(sessionId, score, outcome, reward, previousXp, Math.addExact(previousXp, total), ids)
}

internal object RemoveTestAchievements : DataMigration<Preferences> {
    private val obsolete = (1..10).map { "test_" + it.toString().padStart(2, '0') }.toSet()
    override suspend fun shouldMigrate(currentData: Preferences) =
        ProgressKeys.readAchievements(currentData).keys.any { it in obsolete }

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        ProgressKeys.writeAchievements(this, ProgressKeys.readAchievements(currentData) - obsolete)
    }

    override suspend fun cleanUp() = Unit
}

/** Preserve the only known batch before a new session can replace the last result. */
internal class RestoreEarnedOrder(private val levels: ExperienceRules) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) =
        ProgressKeys.order !in currentData && !currentData[lastSession].isNullOrEmpty() &&
            !currentData[lastReward].isNullOrEmpty() && lastAchievements in currentData

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        val awards = lastAwards(requireNotNull(this[lastSession]))
        val level = levels.at(ProgressKeys.xp(this)).level
        val achievements = ProgressKeys.readAchievements(this)
        val earned = awards.filter { it.progressAt(achievements, level).earned }
        ProgressKeys.writeOrder(this, earned.map { it.id })
    }

    override suspend fun cleanUp() = Unit
}

private object ProgressKeys {
    private const val prefix = "progress_v1_"
    private val xp = longPreferencesKey(prefix + "xp")
    private val ids = stringSetPreferencesKey(prefix + "achievement_ids")
    val order = stringPreferencesKey(prefix + "earned_order")
    private val knownIds = achievementCatalog.mapTo(hashSetOf()) { it.id }
    private fun sessions(difficulty: Difficulty) = longPreferencesKey(prefix + "sessions_" + difficulty.name)
    private fun amount(id: String) = longPreferencesKey(prefix + "amount_" + id)
    private fun earned(id: String) = booleanPreferencesKey(prefix + "earned_" + id)

    fun owns(key: Preferences.Key<*>) = key.name.startsWith(prefix)
    fun xp(prefs: Preferences) = prefs[xp] ?: 0L
    fun writeXp(prefs: MutablePreferences, value: Long) { prefs[xp] = value }

    fun readOrder(prefs: Preferences) = prefs[order]?.split(',').orEmpty().filter { it in knownIds }.distinct()

    fun writeOrder(prefs: MutablePreferences, ids: List<String>) {
        prefs[order] = ids.filter { it in knownIds }.distinct().joinToString(",")
    }

    fun read(prefs: Preferences) = PlayerProgress(
        totalXp = prefs[xp] ?: 0L,
        sessions = Difficulty.entries.mapNotNull { difficulty ->
            prefs[sessions(difficulty)]?.let { difficulty to it }
        }.toMap(),
        achievements = readAchievements(prefs),
        modeStatistics = Difficulty.entries.mapNotNull { mode -> ModeKeys.read(prefs, mode)?.let { mode to it } }.toMap(),
        earnedOrder = readOrder(prefs),
    )

    fun write(prefs: MutablePreferences, progress: PlayerProgress) {
        prefs.asMap().keys.filter(::owns).forEach { prefs.remove(it) }
        prefs[xp] = progress.totalXp
        progress.sessions.forEach { (difficulty, count) -> prefs[sessions(difficulty)] = count }
        writeAchievements(prefs, progress.achievements)
        writeOrder(prefs, progress.earnedOrder)
    }

    fun readAchievements(prefs: Preferences) = prefs[ids].orEmpty().associateWith { id ->
        AchievementProgress(prefs[amount(id)] ?: 0L, prefs[earned(id)] ?: false)
    }

    fun writeAchievements(prefs: MutablePreferences, achievements: Map<String, AchievementProgress>) {
        (prefs[ids].orEmpty() - achievements.keys).forEach { id ->
            prefs.remove(amount(id))
            prefs.remove(earned(id))
        }
        prefs[ids] = achievements.keys
        achievements.forEach { (id, value) ->
            prefs[amount(id)] = value.amount
            prefs[earned(id)] = value.earned
        }
    }
}

private object ModeKeys {
    private const val prefix = "mode_statistics_v1_"
    val started = stringPreferencesKey(prefix + "started")
    fun owns(key: Preferences.Key<*>) = key.name.startsWith(prefix)
    private fun key(mode: Difficulty) = stringPreferencesKey(prefix + mode.name)

    fun read(prefs: Preferences, mode: Difficulty): ModeStatistics? {
        val values = prefs[key(mode)]?.split(',')?.map(String::toLong) ?: return null
        require(values.size == 14 || values.size == 15)
        // The previous format stored three minima, which cannot recover totals.
        val hasRemovalTotals = values.size == 14
        return ModeStatistics(
            starts = values[0], wins = values[1], points = values[2], activeNanos = values[3],
            cities = values[4], noLifeLossWins = values[5], damage = values[6], attacks = values[7],
            matches = values[8], endingShields = values[9], lengthShields = values[10], countryShields = values[11],
            shieldRemovalNanos = if (hasRemovalTotals) values[12] else 0,
            timedShieldCount = if (hasRemovalTotals) values[13] else 0,
        )
    }

    fun write(prefs: MutablePreferences, mode: Difficulty, stats: ModeStatistics) {
        prefs[key(mode)] = listOf(stats.starts, stats.wins, stats.points, stats.activeNanos, stats.cities,
            stats.noLifeLossWins, stats.damage, stats.attacks, stats.matches, stats.endingShields, stats.lengthShields,
            stats.countryShields, stats.shieldRemovalNanos, stats.timedShieldCount).joinToString(",")
    }
}

private object MilestoneKeys {
    val chain = intPreferencesKey("best_chain")
    val fastest = longPreferencesKey("best_answer_ns")
    val countries = intPreferencesKey("best_countries")
    val score = longPreferencesKey("best_score")
    val distance = doublePreferencesKey("best_distance_km")
    val city = stringPreferencesKey("longest_city_id")
    val language = stringPreferencesKey("longest_language")
    val spelling = stringPreferencesKey("longest_spelling")
    val letters = intPreferencesKey("longest_letters")
    val all = setOf<Preferences.Key<*>>(chain, fastest, countries, score, distance, city, language, spelling, letters)

    fun read(p: Preferences) = Milestones(
        p[chain], p[fastest], p[countries],
        p[city]?.let { LongestName(it, requireNotNull(p[language]), requireNotNull(p[spelling]), requireNotNull(p[letters])) },
        p[score], p[distance]
    )

    fun update(p: MutablePreferences, candidate: Milestones) {
        val best = read(p).improvedBy(candidate)
        best.chain?.let { p[chain] = it }
        best.fastestNanos?.let { p[fastest] = it }
        best.countries?.let { p[countries] = it }
        best.score?.let { p[score] = it }
        best.kilometers?.let { p[distance] = it }
        best.name?.let {
            p[city] = it.cityId
            p[language] = it.language
            p[spelling] = it.spelling
            p[letters] = it.letters
        }
    }
}
