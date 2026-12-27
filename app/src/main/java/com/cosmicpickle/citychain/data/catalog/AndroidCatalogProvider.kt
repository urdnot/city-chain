package com.cosmicpickle.citychain.data.catalog

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import com.cosmicpickle.citychain.domain.ai.KotlinRandomSource
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.PlayerScoreCalculator
import com.cosmicpickle.citychain.domain.search.*
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class CatalogClosedException : IllegalStateException("Catalog is closed")
class CatalogBusyException : IllegalStateException("Catalog has active readers")

/** Keep one provider in the application owner, shared by games. No Activity is retained. */
class AndroidCatalogProvider internal constructor(private val installer: CatalogInstaller,
    private val dispatchClosed: (() -> Unit) -> Unit = { it() }) {
    constructor(context: Context) : this(CatalogInstaller(File(context.applicationContext.noBackupFilesDir, "catalog"), BundledCatalogSource(context)))
    private val lock = ReentrantLock()
    private data class ViewKey(val sha: String, val language: GameLanguage, val rules: String, val normalization: String)
    private val cached = mutableMapOf<ViewKey, AndroidCatalogBundle>()
    internal val retainedViewCount get() = lock.withLock { cached.size }

    private fun release(closed: AndroidCatalogBundle) = dispatchClosed {
        lock.withLock { cached.entries.removeAll { it.value === closed } }
    }

    fun getOrOpen(signal: CancellationSignal? = null): AndroidCatalogBundle = getOrOpen(GameLanguage.Russian, signal)

    fun getOrOpen(language: GameLanguage, signal: CancellationSignal? = null): AndroidCatalogBundle {
        checkWorker()
        return lock.cancellable(signal) {
            // A delayed close notification must not retain old views during a new preparation.
            cached.entries.removeAll { it.value.isClosed }
            val manifest = installer.manifest()
            val descriptor = requireNotNull(manifest.descriptors.find { it.language == language }) { "Language not in catalog: ${language.code}" }
            val profile = installer.profiles.require(language,descriptor.rulesVersion,descriptor.normalizationVersion)
            val key = ViewKey(manifest.sha256,language,profile.rulesVersion,profile.normalizationVersion)
            cached[key]?.takeUnless { it.isClosed } ?: installer.install(signal,language).let { installed ->
                try { AndroidCatalogBundle(installed, onClosed = ::release).also { cached[key] = it } }
                catch (failure: Throwable) { installed.database.close(); throw failure }
            }
        }
    }
}

internal fun interface CatalogCursorFactory {
    fun query(db: SQLiteDatabase, sql: String, args: Array<String>, signal: CancellationSignal?): Cursor
}

class AndroidCatalogBundle internal constructor(
    installed: CatalogInstaller.Installed,
    private val cursors: CatalogCursorFactory = CatalogCursorFactory { db, sql, args, signal -> CatalogCompatibility.query(db, sql, signal, args) },
    onClosed: ((AndroidCatalogBundle) -> Unit)? = null,
) : AutoCloseable {
    private val gate = Any()
    // Only this slot owns the connection. Closed adapters retain just this shell.
    private var payload: CatalogInstaller.Installed? = installed
    private var onClosed: ((AndroidCatalogBundle) -> Unit)? = onClosed
    internal val ownsPayload get() = synchronized(gate) { payload != null }
    private fun installed(): CatalogInstaller.Installed = synchronized(gate) {
        payload ?: throw CatalogClosedException()
    }
    private val signals = ThreadLocal<CancellationSignal?>()
    private var readers = 0
    @Volatile internal var isClosed = false
        private set
    internal val metadata = java.util.Collections.unmodifiableMap(LinkedHashMap(installed.manifest.metadata))
    internal val profile = installed.profile
    internal val repository = CatalogRepository(this)
    internal val databaseFile = installed.file
    val preparationTimingsNanos: Map<String, Long> = installed.timings
    val catalogVersion: String = metadata.getValue("catalog_version")
    val rulesVersion: String = profile.rulesVersion
    val language: GameLanguage = profile.language
    val catalogSha256: String = installed.manifest.sha256
    val playerLookup: PlayerCitiesLookup = AndroidPlayerCitiesLookup(this)
    val gameplayLookup: CityGameplayLookup = AndroidCityGameplayLookup(this)
    val aiStore: AICitiesStore = SQLiteAICitiesStore(this)

    private fun enter() = synchronized(gate) {
        if (isClosed) throw CatalogClosedException()
        readers++
    }
    private fun leave() = synchronized(gate) { readers-- }

    /** The signal is scoped to this thread/call, never retained by the shared owner. */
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
        cursors.query(installed().database, sql, args, signals.get())
    }

    fun newEngine(targets: ScoreTargets, random: RandomSource = KotlinRandomSource(), actionRewards: ActionRewards? = null,
        survivalRules: com.cosmicpickle.citychain.domain.model.SurvivalRules = com.cosmicpickle.citychain.domain.model.SurvivalRules(),
        battleRules: com.cosmicpickle.citychain.domain.model.BattleRules = com.cosmicpickle.citychain.domain.model.BattleRules()): GameEngine = read {
        GameEngine(targets, playerLookup, gameplayLookup, aiStore, random, rulesVersion, languageProfile = profile,
            actionRewards = actionRewards, survivalRules = survivalRules, battleRules = battleRules)
    }
    fun sessionConfig(difficulty: Difficulty): SessionConfig = read {
        SessionConfig(language, difficulty, rulesVersion, catalogVersion, PlayerScoreCalculator.VERSION)
    }

    /** No cancellation check after core commit: Applied must remain Applied. */
    fun execute(engine: GameEngine, command: EngineCommand, signal: CancellationSignal? = null): EngineResult =
        scope(signal, false) { engine.execute(command).also {
            if (com.cosmicpickle.citychain.diagnostics.StartupProfiling.enabled)
                com.cosmicpickle.citychain.diagnostics.StartupProfiling.mark("catalog.reads", repository.stats.json())
        } }

    override fun close() {
        checkWorker()
        val notify = synchronized(gate) {
            if (isClosed) return
            if (readers != 0) throw CatalogBusyException()
            installed().database.close()
            payload = null
            isClosed = true
            onClosed.also { onClosed = null }
        }
        // Provider lock -> gate is used on open; never acquire the provider lock under gate.
        // Identity-based removal also makes a delayed notification harmless to a replacement.
        notify?.invoke(this)
    }
}

class AndroidPlayerCitiesLookup internal constructor(private val owner: AndroidCatalogBundle) : PlayerCitiesLookup {
    override val language get() = owner.language
    override val catalogVersion get() = owner.catalogVersion
    override fun findExact(normalizedKey: String): List<CityNameMatch> = owner.read { owner.repository.findExact(normalizedKey) }
    override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> = owner.read { owner.repository.findSimilar(normalizedKey, maxDistance, requiredFirstLetter) }
    override fun findName(cityId: String, playedName: String): CatalogName? = owner.read { owner.repository.findName(cityId, playedName) }
}

class AndroidCityGameplayLookup internal constructor(private val owner: AndroidCatalogBundle) : CityGameplayLookup {
    override val language get() = owner.language
    override val catalogVersion get() = owner.catalogVersion
    override fun find(cityId: String): CityGameplayData? = owner.read { owner.repository.gameplay(cityId) }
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
                require(rows.getLong(0) > 0 && !rows.isNull(3))
                val data = CityGameplayData(id, language, rows.getInt(2), rows.getDouble(3))
                owner.repository.stats.aiCandidates.incrementAndGet()
                val ending = if (query.requireLastLetter) rows.getString(4).single() else null
                consume(AICandidate(id, rows.getString(1), data, ending))
                owner.poll()
            }
        }
    }

    internal companion object {
        fun statement(query: AICandidateQuery, language: GameLanguage = GameLanguage.Russian): Pair<String, Array<String>> {
            val ending = if (query.requireLastLetter) ",lastLetter" else ""
            val base = "SELECT cityId,displayName,difficulty,familiarityRank$ending FROM city_names WHERE language=? AND isCanonical=1"
            return if (query.requiredFirstLetter == null) "$base AND difficulty<=?" to arrayOf(language.code, query.maxCityDifficulty.toString())
            else "$base AND firstLetter=? AND difficulty<=?" to arrayOf(language.code, query.requiredFirstLetter.toString(), query.maxCityDifficulty.toString())
        }
    }
}
