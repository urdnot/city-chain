package com.example.citygame.data.catalog

import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.domain.model.City
import com.example.citygame.domain.model.CityNames
import com.example.citygame.domain.model.GeoPoint
import com.example.citygame.domain.language.GameLanguageProfiles
import com.example.citygame.domain.catalog.CatalogLanguageCounts
import com.example.citygame.domain.search.CityNameResolver
import com.example.citygame.domain.search.CityNameMatch
import com.example.citygame.domain.search.InMemoryPlayerCitiesLookup
import com.example.citygame.domain.search.NameResolution
import org.junit.Assert.*
import org.junit.Test
import java.io.File

internal object SmallCatalog {
    fun withFile(action: (File, CatalogManifest) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("catalog-small-", ".sqlite", context.cacheDir)
        try {
            val baseline = CatalogManifest.read(context)
            val fixtureMetadata = com.example.citygame.testing.currentCatalogMetadata(mapOf(
                GameLanguage.Russian to com.example.citygame.domain.catalog.CatalogLanguageCounts(2,3,2,1,0,listOf(2,0,0,0)),
                GameLanguage.English to com.example.citygame.domain.catalog.CatalogLanguageCounts(2,2,2,0,0,listOf(2,0,0,0)),
                GameLanguage.Ukrainian to com.example.citygame.domain.catalog.CatalogLanguageCounts(2,2,2,0,0,listOf(2,0,0,0))), baseline.metadata)
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                CatalogQualification.ddl.forEach { db.execSQL(it) }
                fixtureMetadata.forEach { (key, value) -> db.execSQL("INSERT INTO catalog_metadata VALUES (?,?)", arrayOf(key, value)) }
                db.execSQL("INSERT INTO cities VALUES (1,'RU','PPLC',55.75,37.61,10000000)")
                db.execSQL("INSERT INTO cities VALUES (9000000000,'RU','PPL',56.0,38.0,5001)")
                db.execSQL("INSERT INTO city_names VALUES (1,1,'ru','Москва','москва','м','а',5,6,1,1,0.8)")
                db.execSQL("INSERT INTO city_names VALUES (2,1,'ru','Столица','столица','с','а',6,7,0,1,0.8)")
                db.execSQL("INSERT INTO city_names VALUES (3,9000000000,'ru','Москва','москва','м','а',5,6,1,1,0.7)")
                db.execSQL("INSERT INTO city_names VALUES (20,1,'en','Ankara','ankara','a','a',5,6,1,1,0.8),(21,9000000000,'en','London','london','l','n',5,6,1,1,0.7)")
                db.execSQL("INSERT INTO city_names VALUES (30,1,'uk','Київ','київ','к','в',3,4,1,1,0.8),(31,9000000000,'uk','Львів','львів','л','в',4,5,1,1,0.7)")
            }
            action(file, baseline.copy(metadata=fixtureMetadata, canonical=6, sha256 = fileHash(file, null), sizeBytes = file.length(), cities = 2, names = 7, aliases = 1,countryCodes=1,countryNames=0,
                difficultyCounts = listOf(6, 0, 0, 0)))
        } finally { file.delete() }
    }
}

