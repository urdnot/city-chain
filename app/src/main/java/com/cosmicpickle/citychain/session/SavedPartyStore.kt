package com.cosmicpickle.citychain.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.sessionStore by preferencesDataStore(name = "game_session")

internal class SavedPartyStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.sessionStore)

    data class Entry(val version: Long, val party: SavedParty?, val unreadable: Boolean = false)
    private val version = longPreferencesKey("generation")
    private val content = byteArrayPreferencesKey("party")

    suspend fun read(): Entry {
        val prefs = store.data.first()
        val revision = prefs[version] ?: 0L
        val bytes = prefs[content] ?: return Entry(revision, null)
        return try { Entry(revision, PartyCodec.decode(bytes)) }
        catch (_: IllegalArgumentException) { Entry(revision, null, unreadable = true) }
        catch (_: java.io.IOException) { Entry(revision, null, unreadable = true) }
    }

    /** A delete also advances the generation so an old writer cannot resurrect the party. */
    suspend fun replace(expectedVersion: Long, next: SavedParty?): Long {
        val bytes = next?.let(PartyCodec::encode)
        val committed = store.edit { prefs ->
            check((prefs[version] ?: 0L) == expectedVersion) { "Saved game was changed by another owner" }
            prefs[version] = Math.addExact(expectedVersion, 1)
            if (bytes == null) prefs.remove(content) else prefs[content] = bytes
        }
        return requireNotNull(committed[version])
    }
}
