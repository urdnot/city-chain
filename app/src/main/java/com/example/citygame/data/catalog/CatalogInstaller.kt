package com.example.citygame.data.catalog

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import com.example.citygame.domain.language.*
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.diagnostics.StartupProfiling

internal interface CatalogAssetSource {
    fun manifest(): CatalogManifest
    fun open(): InputStream
}

internal class BundledCatalogSource(context: Context) : CatalogAssetSource {
    private val context = context.applicationContext
    override fun manifest() = CatalogManifest.read(context)
    override fun open() = context.assets.open("catalog/cities-ru.sqlite")
}

internal inline fun <T> ReentrantLock.cancellable(signal: CancellationSignal?, action: () -> T): T {
    while (true) {
        checkCancellation(signal)
        try { if (tryLock(50, TimeUnit.MILLISECONDS)) break }
        catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw java.util.concurrent.CancellationException("Catalog wait interrupted").apply { initCause(interrupted) }
        }
    }
    try { checkCancellation(signal); return action() } finally { unlock() }
}

internal class CatalogInstaller(private val directory: File, private val source: CatalogAssetSource,
    internal val profiles: GameLanguageRegistry = GameLanguageProfiles.production) {
    internal fun manifest() = source.manifest()
    internal class Installed(val database: SQLiteDatabase, val snapshot: CatalogSnapshot,
        val manifest: CatalogManifest, val file: File, val timings: Map<String, Long>)

    fun install(signal: CancellationSignal?, language: GameLanguage = GameLanguage.Russian): Installed {
        checkWorker()
        return installationLock.cancellable(signal) {
            val timings = LinkedHashMap<String, Long>()
            fun <T> timed(phase: String, action: () -> T): T {
                val start = System.nanoTime()
                return try { StartupProfiling.measure("install.$phase", language.code, action) } finally { timings[phase] = System.nanoTime() - start }
            }
            val manifest = timed("manifest") { source.manifest() }
            val descriptor = requireNotNull(com.example.citygame.domain.catalog.PublishedCatalog.read(manifest.metadata, profiles).find { it.language == language }) { "Language not in catalog: ${language.code}" }
            val profile = profiles.require(language,descriptor.rulesVersion,descriptor.normalizationVersion)
            require(directory.isDirectory || directory.mkdirs()) { "Cannot create catalog directory" }
            // Only installation temp files belong to this component. Published older versions are retained.
            directory.listFiles()?.filter { it.name.startsWith("install-") && it.name.endsWith(".tmp") && it.isFile }?.forEach { it.delete() }
            val target = File(directory, "cities-${manifest.sha256}.sqlite")
            val validExisting = target.isFile && timed("installed_hash") {
                target.length() == manifest.sizeBytes && fileHash(target, signal) == manifest.sha256
            }
            var prepared: CatalogSnapshot? = null
            if (!validExisting) {
                val temp = File(directory, "install-${UUID.randomUUID()}.tmp")
                try {
                    timed("copy") {
                        source.open().use { input -> temp.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                checkCancellation(signal)
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                            output.fd.sync()
                        } }
                    }
                    timed("asset_hash") { manifest.checkFile(temp, signal) }
                    CatalogCompatibility.open(temp).use { db ->
                        timed("compatibility") { CatalogCompatibility.verifyRuntime(db, manifest, signal, profiles) }
                        prepared = timed("prepare") { CatalogSnapshot.prepare(db, manifest, signal, profile) }
                    }
                    checkCancellation(signal)
                    // A verified temp replaces only this release's corrupt cache. No live handle is repaired here.
                    require(!target.exists() || target.delete()) { "Cannot remove corrupt catalog copy" }
                    require(temp.renameTo(target)) { "Cannot publish verified catalog" }
                } finally { temp.delete() }
            }
            checkCancellation(signal)
            val db = timed("open") { CatalogCompatibility.open(target) }
            try {
                if (prepared == null) {
                    timed("compatibility") { CatalogCompatibility.verifyRuntime(db, manifest, signal, profiles) }
                    prepared = timed("prepare") { CatalogSnapshot.prepare(db, manifest, signal, profile) }
                }
                checkCancellation(signal)
                Installed(db, requireNotNull(prepared), manifest, target, java.util.Collections.unmodifiableMap(timings))
            } catch (failure: Throwable) { db.close(); throw failure }
        }
    }

    companion object { private val installationLock = ReentrantLock() }
}
