package com.example.citygame.data.statistics

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.citygame.R
import kotlinx.coroutines.flow.*

interface ChainStatistics {
    fun history(): Flow<List<Int>>
    val countries: Flow<Map<String, Long>>
    suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>)
}

internal object RemoveLanguageQueues : DataMigration<Preferences> {
    private val obsolete = listOf("ru", "uk", "en", "es").flatMap { code ->
        listOf(stringPreferencesKey("lengths_$code"), stringPreferencesKey("last_$code"))
    }

    override suspend fun shouldMigrate(currentData: Preferences) = obsolete.any { it in currentData }

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        obsolete.forEach { remove(it) }
    }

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

    override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>) {
        require(length >= 0)
        store.edit { prefs ->
            if (prefs[last] == sessionId) return@edit
            prefs[key] = (decode(prefs[key]) + length).takeLast(capacity).joinToString(",", "[", "]")
            for ((code, count) in countries) {
                require(code.length == 2 && code.all { it in 'A'..'Z' } && count > 0)
                val total = longPreferencesKey(countryPrefix + code)
                prefs[total] = Math.addExact(prefs[total] ?: 0L, count.toLong())
            }
            prefs[last] = sessionId
        }
    }
}
