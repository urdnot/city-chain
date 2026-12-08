package com.cosmicpickle.citychain.console

import com.cosmicpickle.citychain.domain.language.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager

class ApostropheCatalogTest {
    @Test fun currentKeysRangesAndFileIdentityArePreserved() {
        for(profile in listOf(GameLanguageProfiles.russian,GameLanguageProfiles.english)) {
            val file=Files.createTempFile("current-apostrophe-",".sqlite")
            try {
                Files.copy(Path.of("test-fixtures/catalog/english-stage22.sqlite"),file,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                val code=profile.language.code
                val display=if(code=="en") "--John’s''" else "--А’Б''"
                val key=(profile.normalizer.normalize(display) as NameNormalizationResult.Success).key
                val first=profile.letterRules.firstSymbol(display) as CitySymbolResult.Found
                val last=profile.letterRules.lastSymbol(display) as CitySymbolResult.Found
                DriverManager.getConnection("jdbc:sqlite:$file").use { c -> c.prepareStatement("UPDATE city_names SET displayName=?,normalizedKey=?,firstLetter=?,lastLetter=?,lastStart=?,lastEnd=? WHERE cityId=1 AND language=? AND isCanonical=1").use {
                    it.setString(1,display);it.setString(2,key);it.setString(3,first.letter.toString());it.setString(4,last.letter.toString());it.setInt(5,last.range.startInclusive);it.setInt(6,last.range.endExclusive);it.setString(7,code);it.executeUpdate()
                } }
                val hash=sha(file)
                val loaded=ConsoleCatalogLoader.load(file,profile.language)
                assertEquals(display,loaded.playerLookup.findExact(key).single().name.playedName)
                assertEquals(last.range,loaded.playerLookup.findExact(key).single().name.lastSymbol.range)
                assertEquals(hash,sha(file))
                executeSql(file,"UPDATE city_names SET normalizedKey='corrupt' WHERE cityId=1 AND language='$code' AND isCanonical=1")
                assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(file,profile.language) }
            } finally { Files.deleteIfExists(file) }
        }
    }
    @Test fun historicalVersionsAreRejectedWithoutProjection() {
        for((code,version) in listOf("ru" to "russian-stage2-v1","ru" to "russian-apostrophe-v2","en" to "english-stage22-v1","en" to "english-apostrophe-v2")) {
            val file=Files.createTempFile("obsolete-profile-",".sqlite")
            try {
                Files.copy(Path.of("test-fixtures/catalog/english-stage22.sqlite"),file,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                executeSql(file,"UPDATE catalog_metadata SET value='$version' WHERE key IN ('language.$code.letter_rules_version','language.$code.normalization_version')")
                assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(file) }
            } finally { Files.deleteIfExists(file) }
        }
    }
}
