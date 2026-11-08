package com.example.citygame.data.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** One lazy settings owner per application process, independent of any Activity or game. */
object SettingsStorage {
    @Volatile private var repository: LastGameSettingsRepository? = null

    fun get(context: Context): LastGameSettingsRepository = repository ?: synchronized(this) {
        repository ?: create(
            File(context.applicationContext.filesDir, "datastore/last_game_settings.preferences_pb"),
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ).also { repository = it }
    }

    /** The caller must cancel and join [scope]'s Job before reopening [file] or deleting it. */
    internal fun create(file: File, scope: CoroutineScope): LastGameSettingsRepository =
        PreferencesLastGameSettingsRepository(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))
}
