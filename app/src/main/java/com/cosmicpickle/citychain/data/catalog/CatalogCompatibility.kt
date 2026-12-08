package com.cosmicpickle.citychain.data.catalog

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import android.os.Looper
import android.os.OperationCanceledException
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CancellationException
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.model.GameLanguage

internal fun checkWorker() = check(Looper.myLooper() != Looper.getMainLooper()) {
    "Catalog access requires a worker thread"
}

internal fun checkCancellation(signal: CancellationSignal?) {
    if (signal?.isCanceled == true || Thread.currentThread().isInterrupted) throw CancellationException("Catalog read cancelled")
}

internal inline fun <T> cancelling(signal: CancellationSignal?, block: () -> T): T {
    checkCancellation(signal)
    try { return block() } catch (cancelled: OperationCanceledException) {
        throw CancellationException("Catalog read cancelled").apply { initCause(cancelled) }
    }
}

internal fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
internal fun digest(text: String) = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)))

internal fun fileHash(file: File, signal: CancellationSignal?): String = file.inputStream().buffered().use { input ->
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        checkCancellation(signal)
        val count = input.read(buffer)
        if (count < 0) break
        hash.update(buffer, 0, count)
    }
    checkCancellation(signal)
    hex(hash.digest())
}

internal data class CatalogManifest(
    val sha256: String,
    val sizeBytes: Long,
    val metadata: Map<String, String>,
    val cities: Int,
    val names: Int,
    val aliases: Int,
    val difficultyCounts: List<Int>,
    val countryCodes: Int = 0,
    val countryNames: Int = 0,
    val canonical: Int = cities,
) {
    val descriptors get() = CatalogLanguages.read(metadata)
    init {
        require(sha256.matches(Regex("[0-9a-f]{64}")))
        require(sizeBytes > 0 && cities > 0 && names == canonical + aliases && aliases >= 0)
        require(difficultyCounts.size == 3 && difficultyCounts.all { it >= 0 } && difficultyCounts.sum() == canonical)
        require(countryCodes >= 0 && countryNames >= 0)
        val currentDescriptors = descriptors
        require(currentDescriptors.map { it.language }.toSet() == PublishedCatalog.languages) { "Published catalog requires RU/EN/UK" }
        validateCatalogCounts(cities.toLong(),names.toLong(),canonical.toLong(),aliases.toLong(),countryNames.toLong(),
            currentDescriptors.map { CatalogLanguages.counts(metadata,it.language) })
    }

    fun checkFile(file: File, signal: CancellationSignal?) {
        checkWorker()
        require(file.length() == sizeBytes && fileHash(file, signal) == sha256) { "Catalog checksum/size mismatch" }
    }

    companion object {
        fun read(context: Context): CatalogManifest {
            checkWorker()
            val json = context.assets.open("catalog/catalog-manifest.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            return parse(json)
        }

        private fun difficultyCounts(entry: JSONObject): List<Long> {
            val counts = entry.getJSONObject("difficulty_canonical")
            require(counts.length() == 3)
            return (1..3).map { counts.getLong(it.toString()) }
        }

        internal fun parse(json: JSONObject): CatalogManifest {
            require(json.getString("file") == "cities-ru.sqlite")
            require(json.getInt("format_version") == 3)
            val metadata = json.getJSONObject("metadata")
            val counts = json.getJSONObject("counts")
            val values = Collections.unmodifiableMap(metadata.keys().asSequence().associateWith { metadata.getString(it) })
            require(values["format_version"] == "3")
            val descriptors = CatalogLanguages.read(values)
            run {
                val languages = json.getJSONObject("languages")
                require(languages.keys().asSequence().toSet() == descriptors.map { it.language.code }.toSet())
                for (descriptor in descriptors) {
                    val entry = languages.getJSONObject(descriptor.language.code)
                    val info = entry.getJSONObject("metadata")
                    require(descriptor.metadata.all { (key,value) -> info.getString(key) == value })
                    val scoped = CatalogLanguages.counts(values,descriptor.language)
                    val actual = entry.getJSONObject("counts")
                    require(actual.getLong("cities") == scoped.cities && actual.getLong("names") == scoped.names &&
                        actual.getLong("canonical") == scoped.canonical && actual.getLong("aliases") == scoped.aliases &&
                        actual.getLong("country_names") == scoped.countryNames)
                    require(difficultyCounts(entry) == scoped.difficulty)
                }
            }
            return CatalogManifest(json.getString("sha256"), json.getLong("size_bytes"), values,
                counts.getInt("cities"), counts.getInt("names"), counts.getInt("aliases"),
                difficultyCounts(json).map { Math.toIntExact(it) }, counts.getInt("country_codes"),counts.getInt("country_names"), counts.getInt("canonical"))
        }
    }
}

internal object CatalogCompatibility {
    fun open(file: File): SQLiteDatabase = SQLiteDatabase.openDatabase(file.path, null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)

    fun query(db: SQLiteDatabase, sql: String, signal: CancellationSignal?, args: Array<String> = emptyArray()): Cursor =
        cancelling(signal) { db.rawQuery(sql, args, signal) }

    /** Byte identity is checked by the installer; runtime checks only the supported metadata contract. */
    fun verifyRuntime(db: SQLiteDatabase, manifest: CatalogManifest, signal: CancellationSignal?,
        profiles: com.cosmicpickle.citychain.domain.language.GameLanguageRegistry = com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.production) {
        checkWorker()
        check(db.isReadOnly) { "Catalog must be read-only" }
        cancelling(signal) {
            PublishedCatalog.read(manifest.metadata, profiles)
            val metadata = query(db, "SELECT key,value FROM catalog_metadata", signal).use { rows ->
                buildMap { while (rows.moveToNext()) { checkCancellation(signal); put(rows.getString(0),rows.getString(1)) } }
            }
            require(metadata == manifest.metadata) { "Catalog metadata differs from manifest" }
        }
    }
}
