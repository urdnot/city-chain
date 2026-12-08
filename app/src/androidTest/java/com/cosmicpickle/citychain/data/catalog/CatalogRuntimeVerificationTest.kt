package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Test

class CatalogRuntimeVerificationTest {
    @Test fun matchingBytesStillRequireSupportedProfiles() {
        for (language in listOf("ru", "en", "uk")) withProvider { provider, source, directory ->
            val metadata = source.info.metadata + ("language.$language.normalization_version" to "unknown")
            // The manifest describes these exact bytes, but the contract is unsupported.
            source.info = source.info.copy(metadata = metadata)
            assertEquals(source.info.sha256.length, 64)
            assertThrows(IllegalArgumentException::class.java) { provider.getOrOpen() }
            assertEquals(0, source.opens.get())
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        }
    }

    @Test fun lightweightCheckRejectsActualMetadataMismatch() = SmallCatalog.withFile { file, manifest ->
        manifest.checkFile(file, null)
        CatalogCompatibility.open(file).use { CatalogCompatibility.verifyRuntime(it, manifest, null) }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
            it.execSQL("UPDATE catalog_metadata SET value='different' WHERE key='catalog_version'")
        }
        CatalogCompatibility.open(file).use { db ->
            assertThrows(IllegalArgumentException::class.java) { CatalogCompatibility.verifyRuntime(db, manifest, null) }
        }
    }
}
