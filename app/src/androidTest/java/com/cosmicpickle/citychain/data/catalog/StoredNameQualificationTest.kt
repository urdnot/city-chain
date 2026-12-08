package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Test

class StoredNameQualificationTest {
    @Test fun invalidKeysLettersAndRangesFailReferenceQualification() {
        for (field in listOf("normalizedKey='неверно'", "firstLetter='м'", "lastLetter='я'", "lastStart=5")) {
            SmallCatalog.withFile { file, manifest ->
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                    it.execSQL("UPDATE city_names SET $field WHERE nameId=2")
                }
                CatalogCompatibility.open(file).use { db ->
                    assertThrows(IllegalArgumentException::class.java) { CatalogQualification.validateStoredNames(db, manifest, null) }
                }
            }
        }
    }
}
