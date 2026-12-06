package com.example.citygame.data.statistics

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.citygame.R
import com.example.citygame.domain.model.GameLanguage
import kotlinx.coroutines.flow.*

interface ChainStatistics {
    fun history(language: GameLanguage): Flow<List<Int>>
    suspend fun append(language: GameLanguage, sessionId: String, length: Int)
}

private val Context.chainStore by preferencesDataStore("chain_statistics")

internal fun chainStatistics(context: Context): ChainStatistics = StoredChains(
    context.applicationContext.chainStore, context.resources.getInteger(R.integer.statistics_capacity)
)

internal class StoredChains(private val store: DataStore<Preferences>, private val capacity: Int) : ChainStatistics {
    init { require(capacity > 0) }

    private fun key(language: GameLanguage) = stringPreferencesKey("lengths_" + language.code)

    // Only nonnegative integers are written. Preserve order and repeated values.
    private fun decode(raw: String?): List<Int> {
        if (raw == null || raw == "[]") return emptyList()
        require(raw.startsWith("[") && raw.endsWith("]"))
        return raw.substring(1, raw.lastIndex).split(',').map { it.toInt().also { n -> require(n >= 0) } }
    }

    override fun history(language: GameLanguage) =
        store.data.map { decode(it[key(language)]) }.distinctUntilChanged()

    override suspend fun append(language: GameLanguage, sessionId: String, length: Int) {
        require(length >= 0)
        val last = stringPreferencesKey("last_" + language.code)
        store.edit { prefs ->
            if (prefs[last] == sessionId) return@edit
            val key = key(language)
            prefs[key] = (decode(prefs[key]) + length).takeLast(capacity).joinToString(",", "[", "]")
            prefs[last] = sessionId
        }
    }
}
