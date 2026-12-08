package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CancellationException

class CatalogCompatibilityTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun fixture(action: (File, CatalogManifest) -> Unit) {
        val file = File.createTempFile("catalog-check-", ".sqlite", context.cacheDir)
        try {
            context.assets.open("catalog/cities-ru.sqlite").use { input -> file.outputStream().use { input.copyTo(it) } }
            action(file, CatalogManifest.read(context))
        } finally { file.delete() }
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Invalid catalog was accepted") } catch (_: IllegalArgumentException) { }
    }

    @Test fun realAssetAndManifest() = fixture { file, manifest ->
        manifest.checkFile(file, null)
        CatalogCompatibility.open(file).use { db ->
            CatalogQualification.validate(db, manifest, null)
            CatalogQualification.validateStoredNames(db, manifest, null)
            assertTrue(db.isReadOnly)
        }
    }

    @Test fun unknownRankingAlgorithmIsRejected() = fixture { file, manifest ->
        SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
            it.execSQL("UPDATE catalog_metadata SET value='fr-unknown' WHERE key='algorithm_version'")
        }
        CatalogCompatibility.open(file).use { db ->
            rejects { CatalogQualification.validate(db,manifest.copy(metadata=manifest.metadata+("algorithm_version" to "fr-unknown")),null) }
        }
    }

    @Test fun unsupportedVersionAndChecksum() = fixture { file, manifest ->
        rejects { manifest.copy(sha256 = "0".repeat(64)).checkFile(file, null) }
        val meta = manifest.metadata + ("schema_version" to "99")
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db -> db.execSQL("UPDATE catalog_metadata SET value='99' WHERE key='schema_version'") }
        CatalogCompatibility.open(file).use { db -> rejects { CatalogQualification.validate(db, manifest.copy(metadata = meta), null) } }
    }

    @Test fun missingTablesIndexesAndChangedConstraints() {
        for (sql in listOf("DROP TABLE catalog_metadata", "DROP INDEX idx_city_names_ai",
            "DROP INDEX idx_city_names_ai;CREATE INDEX idx_city_names_ai ON city_names(language,firstLetter,difficulty,familiarityRank)",
            "PRAGMA writable_schema=ON;UPDATE sqlite_master SET sql=replace(sql,'population > 0','population >= 0') WHERE name='cities';PRAGMA writable_schema=OFF")) {
            fixture { file, manifest ->
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db -> sql.split(';').forEach { db.execSQL(it) } }
                CatalogCompatibility.open(file).use { db ->
                    try { CatalogQualification.validate(db, manifest, null); fail("Damaged schema accepted: $sql") }
                    catch (_: IllegalArgumentException) { }
                    catch (_: android.database.sqlite.SQLiteException) { }
                }
            }
        }
    }

    @Test fun orphanAndMissingCanonical() {
        for (sql in listOf("PRAGMA foreign_keys=OFF;UPDATE city_names SET cityId=999999999 WHERE nameId=(SELECT MIN(nameId) FROM city_names)",
            "UPDATE city_names SET isCanonical=0 WHERE nameId=(SELECT MIN(nameId) FROM city_names WHERE isCanonical=1)")) {
            fixture { file, manifest ->
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db -> sql.split(';').forEach { db.execSQL(it) } }
                CatalogCompatibility.open(file).use { db -> rejects { CatalogQualification.validate(db, manifest, null) } }
            }
        }
    }

    @Test fun cancelledBeforeRead() = fixture { file, manifest ->
        val signal = CancellationSignal().apply { cancel() }
        try { manifest.checkFile(file, signal); fail("Cancelled check succeeded") } catch (_: CancellationException) { }
    }
    @Test fun invalidCountryNamesAreRejected() {
        for(sql in listOf("UPDATE country_names SET name='' WHERE countryCode='RU'",
            "UPDATE country_names SET languageCode='zz' WHERE countryCode='RU' AND languageCode='ru'",
            "UPDATE country_names SET countryCode='ZZ' WHERE countryCode='RU'", "DROP TABLE country_names")) {
            fixture { file,manifest ->
                SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { it.execSQL(sql) }
                CatalogCompatibility.open(file).use { db -> rejects { CatalogQualification.validate(db,manifest,null) } }
            }
        }
    }
}
