package com.example.citygame.console

import com.example.citygame.domain.language.GameLanguageProfiles
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.domain.search.NameResolution
import com.example.citygame.domain.search.CityNameResolver
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager

class ApostropheCatalogTest {
    @Test fun v2KeysProjectToCollidingCurrentKeysWithoutLosingDisplayIdentity() {
        for(storage in listOf(GameLanguageProfiles.apostropheRussian,GameLanguageProfiles.apostropheEnglish)) {
            val file=Files.createTempFile("separators-catalog-",".sqlite")
            try {
                Files.copy(Path.of("test-fixtures/catalog/english-stage22.sqlite"),file,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                val code=storage.language.code
                val plain=if(code=="ru") "А’Б" else "John’s"
                val display="--$plain''"
                DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                    c.createStatement().use { s ->
                        s.executeUpdate("DELETE FROM city_names WHERE language='$code' AND cityId=1 AND isCanonical=0")
                        s.executeUpdate("INSERT INTO city_names SELECT 9000000000000,cityId,language,displayName,'fixture-placeholder',firstLetter,lastLetter,lastStart,lastEnd,0,difficulty,familiarityRank FROM city_names WHERE language='$code' AND cityId=1 AND isCanonical=1")
                    }
                    for((canonical,text) in listOf(1 to display,0 to plain)) {
                        val key=(storage.normalizer.normalize(text) as com.example.citygame.domain.language.NameNormalizationResult.Success).key
                        val first=storage.letterRules.firstSymbol(text) as com.example.citygame.domain.language.CitySymbolResult.Found
                        val last=storage.letterRules.lastSymbol(text) as com.example.citygame.domain.language.CitySymbolResult.Found
                        c.prepareStatement("UPDATE city_names SET displayName=?,normalizedKey=?,firstLetter=?,lastLetter=?,lastStart=?,lastEnd=? WHERE language=? AND cityId=1 AND isCanonical=?").use {
                            it.setString(1,text);it.setString(2,key);it.setString(3,first.letter.toString());it.setString(4,last.letter.toString())
                            it.setInt(5,last.range.startInclusive);it.setInt(6,last.range.endExclusive);it.setString(7,code);it.setInt(8,canonical);it.executeUpdate()
                        }
                    }
                    for((key,value) in mapOf("normalization_version" to storage.normalizationVersion,"letter_rules_version" to storage.rulesVersion))
                        c.prepareStatement("UPDATE catalog_metadata SET value=? WHERE key=?").use { it.setString(1,value);it.setString(2,"language.$code.$key");it.executeUpdate() }
                    for((label,condition) in listOf("names" to "","aliases" to " AND isCanonical=0"))
                        c.createStatement().use { it.executeUpdate("UPDATE catalog_metadata SET value=(SELECT CAST(COUNT(*) AS TEXT) FROM city_names WHERE language='$code'$condition) WHERE key='language.$code.count.$label'") }
                }
                val before=sha(file)
                val catalog=ConsoleCatalogLoader.load(file,storage.language)
                val key=if(code=="ru") "а'б" else "john's"
                assertEquals(2,catalog.playerLookup.findExact(key).size)
                assertNotNull(catalog.playerLookup.findName("1",display));assertNotNull(catalog.playerLookup.findName("1",plain))
                assertEquals(before,sha(file))
                executeSql(file,"UPDATE city_names SET normalizedKey='corrupt' WHERE nameId=9000000000000")
                assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(file,storage.language) }
            } finally { Files.deleteIfExists(file) }
        }
    }

    @Test fun legacyEnglishAndCurrentRussianAreValidatedBeforeProjection() {
        val file = Files.createTempFile("apostrophe-catalog-", ".sqlite")
        try {
            Files.copy(Path.of("test-fixtures/catalog/english-stage22.sqlite"), file, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            val beforeVersion = GameLanguageProfiles.LEGACY_ENGLISH_VERSION
            fun replaceName(language: String, display: String, key: String) = DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.createStatement().use { it.execute("DELETE FROM city_names WHERE cityId=1 AND language='$language' AND isCanonical=0") }
                c.prepareStatement("UPDATE city_names SET displayName=?,normalizedKey=?,firstLetter=?,lastLetter=?,lastStart=?,lastEnd=? WHERE cityId=1 AND language=? AND isCanonical=1").use {
                    it.setString(1, display); it.setString(2, key); it.setString(3, if (language == "en") "j" else "а")
                    it.setString(4, if (language == "en") "s" else "б"); it.setInt(5, display.lastIndex); it.setInt(6, display.length); it.setString(7, language); it.executeUpdate()
                }
                for (code in listOf("ru", "en")) c.prepareStatement("UPDATE catalog_metadata SET value=(SELECT CAST(COUNT(*) AS TEXT) FROM city_names WHERE language=?) WHERE key=?").use {
                    it.setString(1, code); it.setString(2, "language.$code.count.names"); it.executeUpdate()
                }
                for (code in listOf("ru", "en")) c.prepareStatement("UPDATE catalog_metadata SET value=(SELECT CAST(COUNT(*) AS TEXT) FROM city_names WHERE language=? AND isCanonical=0) WHERE key=?").use {
                    it.setString(1, code); it.setString(2, "language.$code.count.aliases"); it.executeUpdate()
                }
            }
            replaceName("en", "John’s", "johns")
            val original = sha(file)
            val english = ConsoleCatalogLoader.load(file, GameLanguage.English)
            assertEquals(GameLanguageProfiles.ENGLISH_VERSION, english.rulesVersion)
            assertNotEquals(beforeVersion, english.profile.rulesVersion)
            for (text in listOf("John's", "John’s", "Johnʼs")) assertTrue(CityNameResolver(english.playerLookup, english.profile).resolve(text) is NameResolution.Exact)
            assertTrue(english.playerLookup.findExact("johns").isEmpty())
            assertEquals("John’s", english.playerLookup.findExact("john's").single().name.playedName)
            assertEquals(original, sha(file))
            replaceName("en", "John’s", "corrupt")
            assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(file, GameLanguage.English) }
            replaceName("en", "John’s", "johns")
            replaceName("ru", "А’Б", "а'б")
            executeSql(file, "UPDATE catalog_metadata SET value='${GameLanguageProfiles.RUSSIAN_VERSION}' WHERE key IN ('language.ru.letter_rules_version','language.ru.normalization_version')")
            val russian = ConsoleCatalogLoader.load(file)
            assertEquals("1", russian.playerLookup.findExact("а'б").single().name.cityId)
            executeSql(file, "UPDATE catalog_metadata SET value='unknown' WHERE key='language.ru.normalization_version'")
            assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(file) }
        } finally { Files.deleteIfExists(file) }
    }
}
