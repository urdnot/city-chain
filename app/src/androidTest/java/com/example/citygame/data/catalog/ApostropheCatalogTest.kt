package com.example.citygame.data.catalog

import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.catalog.CatalogLanguages
import com.example.citygame.domain.language.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class ApostropheCatalogTest {
    @Test fun storedValidationAndCurrentProjectionDoNotMutateTheFile() {
        for (storage in listOf(GameLanguageProfiles.legacyEnglish, GameLanguageProfiles.apostropheEnglish,
            GameLanguageProfiles.apostropheRussian, GameLanguageProfiles.english, GameLanguageProfiles.russian))
            SmallCatalog.withFile { file, original ->
                val code = storage.language.code
                val current = GameLanguageProfiles.production.require(storage.language)
                val plain = if (code == "en") "John’s" else "А’Б"
                val display = "--$plain''"
                val collision = storage.rulesVersion != current.rulesVersion
                val sourceMetadata = CatalogManifest.read(InstrumentationRegistry.getInstrumentation().targetContext)
                    .descriptors.single { it.language == storage.language }.metadata + mapOf(
                    "letter_rules_version" to storage.rulesVersion, "normalization_version" to storage.normalizationVersion)
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                    for ((id, text) in listOf(1 to display, 2 to if (collision) plain else if (code == "en") "Other" else "Другое", 3 to if (code == "en") "London" else "Москва")) {
                        val key = (storage.normalizer.normalize(text) as NameNormalizationResult.Success).key
                        val first = storage.letterRules.firstSymbol(text) as CitySymbolResult.Found
                        val last = storage.letterRules.lastSymbol(text) as CitySymbolResult.Found
                        db.execSQL("UPDATE city_names SET language=?,displayName=?,normalizedKey=?,firstLetter=?,lastLetter=?,lastStart=?,lastEnd=? WHERE nameId=?",
                            arrayOf<Any>(code,text,key,first.letter.toString(),last.letter.toString(),last.range.startInclusive,last.range.endExclusive,id))
                    }
                    val counts = mapOf("cities" to "2", "names" to "3", "canonical" to "2", "aliases" to "1", "country_names" to "0",
                        "difficulty.1" to "2", "difficulty.2" to "0", "difficulty.3" to "0", "difficulty.4" to "0")
                    val metadata = CatalogLanguages.declare(original.metadata + sourceMetadata + counts.mapKeys { "language.$code.count.${it.key}" }, mapOf(storage.language to sourceMetadata))
                    db.execSQL("DELETE FROM catalog_metadata")
                    metadata.forEach { (key, value) -> db.execSQL("INSERT INTO catalog_metadata VALUES (?,?)",arrayOf(key,value)) }
                }
                val metadata = CatalogCompatibility.open(file).use { db ->
                    db.rawQuery("SELECT key,value FROM catalog_metadata",null).use { r -> buildMap { while(r.moveToNext()) put(r.getString(0),r.getString(1)) } }
                }
                val hash = fileHash(file,null)
                val manifest = original.copy(metadata=metadata,sha256=hash,sizeBytes=file.length())
                val directory = File(file.parentFile,"apostrophe-${UUID.randomUUID()}")
                try {
                    val provider = AndroidCatalogProvider(CatalogInstaller(directory, TestCatalogSource(file,manifest)))
                    val owner = provider.getOrOpen(storage.language)
                    try {
                        assertEquals(current.rulesVersion,owner.rulesVersion)
                        assertEquals(current.rulesVersion,owner.sessionConfig(Difficulty.Easy).rulesVersion)
                        assertEquals(storage.rulesVersion,owner.snapshot.metadata.getValue("language.$code.letter_rules_version"))
                        val resolver = CityNameResolver(owner.playerLookup,current)
                        for(glyph in listOf("'","’","ʼ")) assertTrue(resolver.resolve(display.replace("’",glyph)) is NameResolution.Exact)
                        val matches=owner.playerLookup.findExact(if(code=="en") "john's" else "а'б")
                        assertEquals(if(collision) 2 else 1,matches.size)
                        assertTrue(matches.any { it.name.playedName==display })
                        assertNotNull(owner.playerLookup.findName("1",display))
                        if(storage === GameLanguageProfiles.legacyEnglish) assertTrue(owner.playerLookup.findExact("johns").isEmpty())
                    } finally { owner.close() }
                    assertFalse(owner.ownsPayload);assertEquals(0,provider.retainedViewCount)
                    assertEquals(hash,fileHash(file,null))
                    SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                        db.execSQL("UPDATE city_names SET normalizedKey='corrupt' WHERE nameId=1")
                    }
                    val corrupt = manifest.copy(sha256=fileHash(file,null),sizeBytes=file.length())
                    val rejected = AndroidCatalogProvider(CatalogInstaller(directory,TestCatalogSource(file,corrupt)))
                    assertThrows(IllegalArgumentException::class.java) { rejected.getOrOpen(storage.language) }
                    assertEquals(0,rejected.retainedViewCount)
                } finally { directory.deleteRecursively() }
            }
    }
}
