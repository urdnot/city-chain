package com.cosmicpickle.citychain.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

/** A single eagerly loaded process owner. Only this owner writes its preference keys. */
internal class SharedSettingsRepository(private val store: DataStore<Preferences>, private val scope: CoroutineScope,
    private val availableLanguages: List<GameLanguage> = com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.production.languages) :
    LastGameSettingsRepository, ImeLayoutCachePort, AppearanceSettingsPort, HistoryLinkSettings {
    private val skipConfirmation = booleanPreferencesKey("skip_geonames_history_confirmation")

    override suspend fun skipsHistoryConfirmation() = store.data.first()[skipConfirmation] == true

    override suspend fun rememberHistoryConfirmation() {
        store.edit { it[skipConfirmation] = true }
    }

    private data class Snapshot(val game: LastGameSettings? = null, val failure: Throwable? = null)
    private val lock = Any()
    private val snapshot = MutableStateFlow(Snapshot())
    private val cache = MutableStateFlow(ImeCacheState())
    private val appearance = MutableStateFlow<AppThemeMode?>(null)
    override val theme = appearance.asStateFlow()
    private var ownsTheme = false
    private val themeWrites = Channel<AppThemeMode>(Channel.UNLIMITED)
    override val imeCache = cache.asStateFlow()
    override val settings: Flow<LastGameSettings> = flow {
        load()
        emitAll(snapshot.filter { it.game != null || it.failure != null }
            .map { it.failure?.let { error -> throw error }; requireNotNull(it.game) }.distinctUntilChanged())
    }
    private data class Write(val version: Long, val heights: ImeLayoutCache, val scale: Float?, val window: PortraitWindow?)
    private val writes = Channel<Write>(Channel.UNLIMITED)
    private var version = 0L
    private var ownsCache = false
    private var localDifficulty: Difficulty? = null
    private var localLanguage: GameLanguage? = null
    private var loader: Job? = null

    init {
        load()
        scope.launch {
            for (mode in themeWrites) {
                try { store.edit { it[SettingsPreferences.themeMode] = mode.code } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Keep the current process choice; next selection retries. */ }
            }
        }
        scope.launch {
            for (write in writes) {
                val failure = try {
                    store.edit { prefs ->
                        write.heights.imeAvailableHeightPx?.let { prefs[SettingsPreferences.imeHeight] = it }
                        write.heights.baseAvailableHeightPx?.let { prefs[SettingsPreferences.baseHeight] = it }
                        SettingsPreferences.writeWindow(prefs, write.window)
                        write.scale?.let { prefs[SettingsPreferences.portraitScale] = it }
                    }
                    null
                } catch (cancelled: CancellationException) { throw cancelled }
                  catch (error: Exception) { error }
                synchronized(lock) {
                    if (version == write.version) cache.value = cache.value.copy(pending = false, error = failure)
                }
            }
        }
    }

    private fun load() = synchronized(lock) {
        if (loader?.isActive == true) return@synchronized
        if (snapshot.value.failure != null) snapshot.value = Snapshot()
        loader = scope.launch {
            try { store.data.collect { prefs -> synchronized(lock) {
                val decoded = SettingsPreferences.decode(prefs, availableLanguages)
                snapshot.value = Snapshot(decoded.copy(difficulty = localDifficulty ?: decoded.difficulty,
                    language = localLanguage ?: decoded.language))
                if (!ownsCache) cache.value = ImeCacheState(true, SettingsPreferences.decodeIme(prefs),
                    portraitScale = SettingsPreferences.decodeScale(prefs), baseWindow = SettingsPreferences.decodeWindow(prefs))
                if (!ownsTheme) appearance.value = SettingsPreferences.decodeTheme(prefs)
            } } } catch (cancelled: CancellationException) { throw cancelled }
              catch (failure: Exception) { synchronized(lock) {
                snapshot.value = Snapshot(failure = failure)
                cache.value = cache.value.copy(error = failure)
                if (appearance.value == null) appearance.value = AppThemeMode.Default
            } }
        }
    }

    override fun toggleTheme() = synchronized(lock) {
        val next = (appearance.value ?: AppThemeMode.Default).next()
        ownsTheme = true
        appearance.value = next
        themeWrites.trySend(next)
        Unit
    }

    override suspend fun read(): LastGameSettings { load(); return settings.first() }
    override suspend fun setDifficulty(difficulty: Difficulty) {
        read()
        store.edit { it[SettingsPreferences.difficulty] = SettingsPreferences.code(difficulty) }
        synchronized(lock) {
            localDifficulty = difficulty
            snapshot.value = Snapshot(requireNotNull(snapshot.value.game).copy(difficulty = difficulty))
        }
    }
    override suspend fun setLanguage(language: GameLanguage) {
        require(language in availableLanguages) { "UnsupportedLanguage: ${language.code}" }
        read()
        store.edit { it[SettingsPreferences.language] = SettingsPreferences.code(language) }
        synchronized(lock) {
            localLanguage = language
            snapshot.value = Snapshot(requireNotNull(snapshot.value.game).copy(language = language))
        }
    }
    override fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?) =
        observePortraitLayout(heightPx, acceptedBaseHeightPx, null)

    override fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?, window: PortraitWindow?) = synchronized(lock) {
        require(heightPx == null || heightPx > 0)
        require(acceptedBaseHeightPx == null || acceptedBaseHeightPx > 0)
        require(scale == null || scale.isFinite() && scale >= 1f)
        check(cache.value.ready) { "Settings must be loaded before measuring the game" }
        val old = cache.value
        val next = ImeLayoutCache(heightPx ?: old.heights.imeAvailableHeightPx, acceptedBaseHeightPx ?: old.heights.baseAvailableHeightPx)
        val nextScale = scale ?: old.portraitScale
        val nextWindow = if (acceptedBaseHeightPx == null) old.baseWindow else window
        if (next == old.heights && nextScale == old.portraitScale && nextWindow == old.baseWindow) return@synchronized
        ownsCache = true
        cache.value = ImeCacheState(true, next, pending = true, portraitScale = nextScale, baseWindow = nextWindow)
        writes.trySend(Write(++version, next, nextScale, nextWindow))
        Unit
    }
}
