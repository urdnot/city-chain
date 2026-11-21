package com.example.citygame.data.catalog

import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.domain.model.LetterRange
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

class CatalogSnapshotTest {
    @Test fun countryTranslationsReachExactAliasAndAiWithoutPerCityQueries() = SmallCatalog.withFile { file, original ->
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
            it.execSQL("INSERT INTO country_names VALUES ('RU','ru','Россия')")
            it.execSQL("UPDATE catalog_metadata SET value='1' WHERE key='language.ru.count.country_names'")
        }
        val manifest = original.copy(countryNames = 1, metadata=original.metadata+("language.ru.count.country_names" to "1"))
        val db = CatalogCompatibility.open(file)
        try {
            CatalogQualification.validate(db, manifest, null)
            val snapshot = CatalogSnapshot.prepare(db, manifest, null)
            assertEquals(mapOf("ru" to "Россия"), snapshot.cities.getValue("1").countryNames)
            assertEquals(snapshot.cities.getValue("1").countryNames, snapshot.cities.getValue("9000000000").countryNames)
            assertEquals("Россия", snapshot.lookup.findName("1", "Столица")!!.city.countryNames["ru"])
            val owner = AndroidCatalogBundle(CatalogInstaller.Installed(db, snapshot, manifest, file, emptyMap()))
            owner.aiStore.visitCandidates(com.example.citygame.domain.catalog.AICandidateQuery(null, 4)) {
                assertSame(snapshot.cities[it.cityId], it.city)
                assertEquals("Россия", it.city.countryNames["ru"])
            }
            owner.close()
        } finally { db.close() }
    }

    @Test fun cancelledPreparationDoesNotPublishCountryData() = SmallCatalog.withFile { file, manifest ->
        CatalogCompatibility.open(file).use { db ->
            val signal = android.os.CancellationSignal().apply { cancel() }
            try { CatalogSnapshot.prepare(db, manifest, signal); fail("Cancelled preparation accepted") }
            catch (_: java.util.concurrent.CancellationException) { }
            assertTrue(CatalogSnapshot.prepare(db, manifest, null).cities.getValue("1").countryNames.isEmpty())
        }
    }

    @Test fun independentMappingGolden() = SmallCatalog.withFile { file, manifest ->
        CatalogCompatibility.open(file).use { db ->
            CatalogQualification.validate(db, manifest, null)
            val snapshot = CatalogSnapshot.prepare(db, manifest, null)
            val city = snapshot.cities.getValue("1")
            assertEquals("Москва", city.names.getValue(GameLanguage.Russian).canonicalName)
            assertEquals(listOf("Столица"), city.names.getValue(GameLanguage.Russian).aliases)
            assertEquals("RU", city.countryCode)
            assertTrue(city.countryNames.isEmpty())
            assertNull(city.region)
            assertEquals(10000000L, city.population)
            assertEquals(55.75, city.location!!.latitude, 0.0)
            assertEquals(37.61, city.location!!.longitude, 0.0)
            assertEquals(0.8, snapshot.gameplay.getValue("1").familiarityRank, 0.0)
            assertEquals(1, snapshot.gameplay.getValue("1").difficulty)
            assertEquals(setOf("1", "9000000000"), snapshot.lookup.findExact("москва").map { it.name.cityId }.toSet())
            val alias = snapshot.lookup.findName("1", "Столица")!!
            assertEquals('с', alias.firstSymbol.letter)
            assertEquals(LetterRange(6, 7), alias.lastSymbol.range)
            assertSame(city, alias.city)
            try { (snapshot.cities as MutableMap).clear(); fail("Mutable snapshot") } catch (_: UnsupportedOperationException) { }
        }
    }

    @Test fun storedDerivativesAreTrustedWhileLookupKeepsItsOwnRules() {
        for (field in listOf("normalizedKey='неверно'", "firstLetter='м'", "lastLetter='я'", "lastStart=5")) {
            SmallCatalog.withFile { file, manifest ->
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                    it.execSQL("UPDATE city_names SET $field WHERE nameId=2")
                }
                CatalogCompatibility.open(file).use { db ->
                    val snapshot = CatalogSnapshot.prepare(db, manifest, null)
                    val alias = snapshot.lookup.findName("1", "Столица")!!
                    assertEquals("столица", alias.normalizedKey)
                    assertEquals('с', alias.firstSymbol.letter)
                    assertEquals('а', alias.lastSymbol.letter)
                    assertEquals(LetterRange(6, 7), alias.lastSymbol.range)
                }
            }
        }
    }

    @Test fun inconsistentAliasIndicatorsStillFailDuringCityMapping() = SmallCatalog.withFile { file, manifest ->
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
            it.execSQL("UPDATE city_names SET familiarityRank=0.5 WHERE nameId=2")
        }
        CatalogCompatibility.open(file).use { db ->
            assertThrows(IllegalArgumentException::class.java) { CatalogSnapshot.prepare(db, manifest, null) }
        }
    }

    @Test fun simpleScalarChecksStillRejectInvalidRows() {
        for (field in listOf("nameId=0", "cityId=0", "isCanonical=2", "difficulty=5", "familiarityRank=2.0", "familiarityRank=1e999")) {
            SmallCatalog.withFile { file, manifest ->
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                    // Let invalid scalars reach the reader instead of stopping at fixture SQL constraints.
                    it.execSQL("PRAGMA ignore_check_constraints=ON")
                    it.execSQL("UPDATE city_names SET $field WHERE nameId=2")
                }
                CatalogCompatibility.open(file).use { db ->
                    assertThrows(IllegalArgumentException::class.java) { CatalogSnapshot.prepare(db, manifest, null) }
                }
            }
        }
    }

    @Test fun completeAssetSnapshot() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("snapshot-real-", ".sqlite", context.cacheDir)
        try {
            context.assets.open("catalog/cities-ru.sqlite").use { input -> file.outputStream().use { input.copyTo(it) } }
            val manifest = CatalogManifest.read(context)
            assertEquals("ru-en-uk-stage21-v1", manifest.metadata.getValue("catalog_version"))
            assertEquals("79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71", fileHash(file, null))
            CatalogCompatibility.open(file).use { db ->
                CatalogQualification.validate(db, manifest, null)
                val snapshot = CatalogSnapshot.prepare(db, manifest, null)
                assertEquals(34831, snapshot.cities.size)
                db.rawQuery("""SELECT countryCode,languageCode,name FROM country_names WHERE languageCode IN ('ru','en')
                    AND countryCode IN (SELECT countryCode FROM cities WHERE id IN (SELECT cityId FROM city_names WHERE language='ru'))""", null).use { countries ->
                    while (countries.moveToNext()) {
                        val matching = snapshot.cities.values.filter { it.countryCode == countries.getString(0) }
                        assertTrue(matching.isNotEmpty())
                        assertTrue(matching.all { it.countryNames[countries.getString(1)] == countries.getString(2) })
                    }
                }
                assertEquals(1006, snapshot.cities.values.sumOf { it.names.getValue(GameLanguage.Russian).aliases.size })
                assertEquals(listOf(375,2645,10835,20976), (1..4).map { level -> snapshot.gameplay.values.count { it.difficulty == level } })
                for ((key, id) in mapOf("ереван" to "616052", "астана" to "1526273", "мурманск" to "524305",
                    "питер" to "498817", "хельсинки" to "658225", "вена" to "2761369")) {
                    assertEquals(setOf(id), snapshot.lookup.findExact(key).map { it.name.cityId }.toSet())
                }
                val alias = snapshot.lookup.findName("498817", "Питер")!!
                assertEquals(com.example.citygame.domain.search.CityNameKind.Alias, alias.nameKind)
                assertEquals('п', alias.firstSymbol.letter)
                assertEquals('р', alias.lastSymbol.letter)
                assertTrue(snapshot.lookup.findExact("эривань").isEmpty())
                assertTrue(snapshot.lookup.findExact("нур-султан").isEmpty())
                assertFalse(snapshot.cities.containsKey("3424934"))
                assertTrue(snapshot.cities.values.all { it.region == null })
            }
        } finally { file.delete() }
    }
}
