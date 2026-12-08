package com.cosmicpickle.citychain.data.statistics

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.cosmicpickle.citychain.R
import kotlinx.coroutines.flow.*

interface ChainStatistics {
    fun history(): Flow<List<Int>>
    val countries: Flow<Map<String, Long>>
    val milestones: Flow<Milestones>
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
    produceMigrations = { listOf(RemoveLanguageQueues) },
)

internal fun chainStatistics(context: Context): ChainStatistics = StoredChains(
    context.applicationContext.chainStore, context.resources.getInteger(R.integer.statistics_capacity)
)

internal class StoredChains(private val store: DataStore<Preferences>, private val capacity: Int) : ChainStatistics {
    init { require(capacity > 0) }

    private val key = stringPreferencesKey("results_history_v2")
    private val last = stringPreferencesKey("processed_session_v2")
    private val pending = booleanPreferencesKey("achievements_reset_pending")

    // Caller serializes this with session writes. Keep the marker until both stores are clean.
    suspend fun reset(requested: Boolean, clearBoards: suspend () -> Unit) {
        if (requested) store.edit { it[pending] = true }
        else if (store.data.first()[pending] != true) return
        clearBoards()
        store.edit { prefs ->
            val keys = prefs.asMap().keys.filter { it == key || it == last || it == pending ||
                it in MilestoneKeys.all || it.name.startsWith(countryPrefix) }
            keys.forEach { prefs.remove(it) }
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

    override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) {
        require(length >= 0)
        store.edit { prefs ->
            if (prefs[last] == sessionId) return@edit
            prefs[key] = (decode(prefs[key]) + length).takeLast(capacity).joinToString(",", "[", "]")
            for ((code, count) in countries) {
                require(code.length == 2 && code.all { it in 'A'..'Z' } && count > 0)
                val total = longPreferencesKey(countryPrefix + code)
                prefs[total] = Math.addExact(prefs[total] ?: 0L, count.toLong())
            }
            MilestoneKeys.update(prefs, records)
            prefs[last] = sessionId
        }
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
