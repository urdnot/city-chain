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
