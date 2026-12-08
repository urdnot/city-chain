package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import com.cosmicpickle.citychain.domain.language.*
import org.junit.Assert.*
import org.junit.Test

class ApostropheCatalogTest {
    @Test fun currentStoredNamesAreValidatedWithoutProjectionOrMutation() {
        for(profile in listOf(GameLanguageProfiles.russian,GameLanguageProfiles.english)) SmallCatalog.withFile { file,original ->
            val id=if(profile.language.code=="ru") 2 else 20
            val display=if(profile.language.code=="ru") "--А’Б''" else "--John’s''"
            val key=(profile.normalizer.normalize(display) as NameNormalizationResult.Success).key
            val first=profile.letterRules.firstSymbol(display) as CitySymbolResult.Found
            val last=profile.letterRules.lastSymbol(display) as CitySymbolResult.Found
            SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                it.execSQL("UPDATE city_names SET displayName=?,normalizedKey=?,firstLetter=?,lastLetter=?,lastStart=?,lastEnd=? WHERE nameId=?",
                    arrayOf<Any>(display,key,first.letter.toString(),last.letter.toString(),last.range.startInclusive,last.range.endExclusive,id))
            }
            val hash=fileHash(file,null)
            val manifest=original.copy(sha256=hash,sizeBytes=file.length())
            CatalogCompatibility.open(file).use { db ->
                CatalogQualification.validate(db,manifest,null)
                val owner=AndroidCatalogBundle(CatalogInstaller.Installed(db,profile,manifest,file,emptyMap()))
                val name=owner.playerLookup.findExact(key).single().name
                assertEquals(display,name.playedName);assertEquals(last.range,name.lastSymbol.range)
            }
            assertEquals(hash,fileHash(file,null))
            SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { it.execSQL("UPDATE city_names SET normalizedKey='corrupt' WHERE nameId=?",arrayOf(id)) }
            CatalogCompatibility.open(file).use { db ->
                assertThrows(IllegalArgumentException::class.java) { CatalogQualification.validateStoredNames(db,manifest,null) }
            }
        }
    }
    @Test fun obsoletePairsAreRejectedAsPublishedInput() = SmallCatalog.withFile { file,original ->
        val metadata=original.metadata+mapOf("language.ru.letter_rules_version" to "russian-stage2-v1","language.ru.normalization_version" to "russian-stage2-v1")
        SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            metadata.forEach { (key,value) -> db.execSQL("UPDATE catalog_metadata SET value=? WHERE key=?",arrayOf(value,key)) }
        }
        val manifest=original.copy(metadata=metadata,sha256=fileHash(file,null),sizeBytes=file.length())
        CatalogCompatibility.open(file).use { db -> assertThrows(IllegalArgumentException::class.java) { CatalogQualification.validate(db,manifest,null) } }
    }
}
