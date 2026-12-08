package com.cosmicpickle.citychain.data.settings

import androidx.datastore.core.Storage
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

internal fun testSettingsStorage(file: File): Storage<Preferences> =
    OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file.absoluteFile.toOkioPath() }

internal fun testSettingsRepository(file: File, scope: CoroutineScope): SharedSettingsRepository {
    val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file), scope = scope)
    return SharedSettingsRepository(store, scope)
}
