package com.example.citygame.data.catalog

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import com.example.citygame.domain.ai.KotlinRandomSource
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.scoring.PlayerScoreCalculator
import com.example.citygame.domain.search.*
import java.io.File
import java.util.concurrent.locks.ReentrantLock

class CatalogClosedException : IllegalStateException("Catalog is closed")
class CatalogBusyException : IllegalStateException("Catalog has active readers")

/** Keep one provider in the application owner, shared by games. No Activity is retained. */
class AndroidCatalogProvider internal constructor(private val installer: CatalogInstaller) {
    constructor(context: Context) : this(CatalogInstaller(File(context.applicationContext.noBackupFilesDir, "catalog"), BundledCatalogSource(context)))
    private val lock = ReentrantLock()
    private data class ViewKey(val sha: String, val language: GameLanguage, val rules: String, val normalization: String)
    private val cached = mutableMapOf<ViewKey, AndroidCatalogBundle>()

    fun getOrOpen(signal: CancellationSignal? = null): AndroidCatalogBundle = getOrOpen(GameLanguage.Russian, signal)

    fun getOrOpen(language: GameLanguage, signal: CancellationSignal? = null): AndroidCatalogBundle {
        checkWorker()
        return lock.cancellable(signal) {
            val manifest = installer.manifest()
            val descriptor = requireNotNull(manifest.descriptors.find { it.language == language }) { "Language not in catalog: ${language.code}" }
            installer.profiles.require(language,descriptor.rulesVersion,descriptor.normalizationVersion)
            val key = ViewKey(manifest.sha256,language,descriptor.rulesVersion,descriptor.normalizationVersion)
            cached[key]?.takeUnless { it.isClosed } ?: installer.install(signal,language).let { installed ->
                try { AndroidCatalogBundle(installed).also { cached[key] = it } }
                catch (failure: Throwable) { installed.database.close(); throw failure }
            }
        }
    }
}

internal fun interface CatalogCursorFactory {
    fun query(db: SQLiteDatabase, sql: String, args: Array<String>, signal: CancellationSignal?): Cursor
}

class AndroidCatalogBundle internal constructor(
    private val installed: CatalogInstaller.Installed,
    private val cursors: CatalogCursorFactory = CatalogCursorFactory { db, sql, args, signal -> CatalogCompatibility.query(db, sql, signal, args) },
) : AutoCloseable {
    private val gate = Any()
    private val signals = ThreadLocal<CancellationSignal?>()
    private var readers = 0
    @Volatile internal var isClosed = false
        private set
    internal val snapshot get() = installed.snapshot
    internal val databaseFile get() = installed.file
    val preparationTimingsNanos: Map<String, Long> get() = installed.timings
    val catalogVersion: String get() = snapshot.metadata.getValue("catalog_version")
    val rulesVersion: String get() = snapshot.lookup.profile.rulesVersion
    val language: GameLanguage get() = snapshot.lookup.language
    val catalogSha256: String get() = installed.manifest.sha256
    val playerLookup: PlayerCitiesLookup = AndroidPlayerCitiesLookup(this)
    val gameplayLookup: CityGameplayLookup = AndroidCityGameplayLookup(this)
    val aiStore: AICitiesStore = SQLiteAICitiesStore(this)

    private fun enter() = synchronized(gate) {
        if (isClosed) throw CatalogClosedException()
        readers++
    }
    private fun leave() = synchronized(gate) { readers-- }

    /** The signal is scoped to this thread/call, never retained by the shared snapshot. */
    fun <T> read(signal: CancellationSignal? = null, action: () -> T): T = scope(signal, true, action)

    private fun <T> scope(signal: CancellationSignal?, checkAfter: Boolean, action: () -> T): T {
        checkWorker()
        val previous = signals.get()
        // A nested scope cannot accidentally discard the outer command's cancellation signal.
        val effective = signal ?: previous
        checkCancellation(effective)
        enter()
        signals.set(effective)
        try {
            return cancelling(effective) { action().also { if (checkAfter) checkCancellation(effective) } }
        } finally { signals.set(previous); leave() }
    }

    internal fun poll() = checkCancellation(signals.get())
    internal fun query(sql: String, args: Array<String>): Cursor = cancelling(signals.get()) {
        cursors.query(installed.database, sql, args, signals.get())
    }

    fun newEngine(random: RandomSource = KotlinRandomSource()): GameEngine = read {
        GameEngine(playerLookup, gameplayLookup, aiStore, random, rulesVersion, languageProfile = snapshot.lookup.profile)
    }
    fun sessionConfig(difficulty: Difficulty): SessionConfig = read {
        SessionConfig(language, difficulty, rulesVersion, catalogVersion, PlayerScoreCalculator.VERSION)
    }

    /** No cancellation check after core commit: Applied must remain Applied. */
    fun execute(engine: GameEngine, command: EngineCommand, signal: CancellationSignal? = null): EngineResult =
        scope(signal, false) { engine.execute(command) }

    override fun close() {
        checkWorker()
        synchronized(gate) {
            if (isClosed) return
            if (readers != 0) throw CatalogBusyException()
            installed.database.close()
            isClosed = true
        }
    }
}

class AndroidPlayerCitiesLookup internal constructor(private val owner: AndroidCatalogBundle) : PlayerCitiesLookup {
    override val language get() = owner.language
    override val catalogVersion get() = owner.catalogVersion
    override fun findExact(normalizedKey: String): List<CityNameMatch> = owner.read { owner.snapshot.lookup.findExact(normalizedKey) }
    override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> = owner.read { owner.snapshot.lookup.findSimilar(normalizedKey, maxDistance, requiredFirstLetter) }
    override fun findName(cityId: String, playedName: String): CatalogName? = owner.read { owner.snapshot.lookup.findName(cityId, playedName) }
}

class AndroidCityGameplayLookup internal constructor(private val owner: AndroidCatalogBundle) : CityGameplayLookup {
    override val language get() = owner.language
    override val catalogVersion get() = owner.catalogVersion
    override fun find(cityId: String): CityGameplayData? = owner.read { owner.snapshot.gameplay[cityId] }
}

class SQLiteAICitiesStore internal constructor(private val owner: AndroidCatalogBundle) : AICitiesStore {
    override val language get() = owner.language
    override val catalogVersion get() = owner.catalogVersion
    override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) = owner.read {
        val (sql, args) = statement(query,language)
        owner.query(sql, args).use { rows ->
            while (rows.moveToNext()) {
                owner.poll()
                val id = rows.getLong(0).toString()
                val city = requireNotNull(owner.snapshot.cities[id]) { "Unknown SQL city $id" }
                val data = requireNotNull(owner.snapshot.gameplay[id]) { "Missing indicators $id" }
                require(city.names.getValue(language).canonicalName == rows.getString(1) && data.difficulty == rows.getInt(2) &&
                    data.familiarityRank == rows.getDouble(3)) { "SQL/snapshot mismatch: $id" }
                consume(AICandidate(city, data))
                owner.poll()
            }
        }
    }

    internal companion object {
        fun statement(query: AICandidateQuery, language: GameLanguage = GameLanguage.Russian): Pair<String, Array<String>> {
            val base = "SELECT cityId,displayName,difficulty,familiarityRank FROM city_names WHERE language=? AND isCanonical=1"
            return if (query.requiredFirstLetter == null) "$base AND difficulty<=?" to arrayOf(language.code, query.maxCityDifficulty.toString())
            else "$base AND firstLetter=? AND difficulty<=?" to arrayOf(language.code, query.requiredFirstLetter.toString(), query.maxCityDifficulty.toString())
        }
    }
}
