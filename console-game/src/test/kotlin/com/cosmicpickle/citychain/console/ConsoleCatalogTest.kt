package com.cosmicpickle.citychain.console

import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.PlayerScoreCalculator
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.DriverManager

internal fun catalogFixture(action: (Path) -> Unit) {
    val directory = Files.createTempDirectory("console-catalog-")
    val file = directory.resolve("cities with spaces.sqlite")
    try {
        DriverManager.getConnection("jdbc:sqlite:$file").use { db -> db.createStatement().use { s ->
            // Nullable/weakly constrained columns deliberately exercise the loader's own validation.
            s.execute("CREATE TABLE cities (id INTEGER PRIMARY KEY,countryCode TEXT,featureCode TEXT,latitude REAL,longitude REAL,population INTEGER)")
            s.execute("CREATE TABLE city_names (nameId INTEGER PRIMARY KEY,cityId INTEGER REFERENCES cities(id),language TEXT,displayName TEXT,normalizedKey TEXT,firstLetter TEXT,lastLetter TEXT,lastStart INTEGER,lastEnd INTEGER,isCanonical INTEGER,difficulty INTEGER,familiarityRank REAL)")
            s.execute("CREATE TABLE catalog_metadata (key TEXT PRIMARY KEY,value TEXT)")
            for ((key, value) in mapOf("schema_version" to "1", "normalization_version" to "russian-stage2-v1", "letter_rules_version" to "russian-stage2-v1", "algorithm_version" to "fr-v3", "catalog_version" to "fixture")) {
                db.prepareStatement("INSERT INTO catalog_metadata VALUES (?,?)").use { it.setString(1, key); it.setString(2, value); it.executeUpdate() }
            }
            s.execute("INSERT INTO cities VALUES (1,'RU','PPLC',55.75,37.61,10000000),(2,'RU','PPL',44.89,37.32,90000),(9000000000,'RU','PPL',56.0,38.0,5001)")
            s.execute("INSERT INTO city_names VALUES (1,1,'ru','Москва','москва','м','а',5,6,1,1,0.8),(2,1,'ru','Столица','столица','с','а',6,7,0,1,0.8),(3,2,'ru','Анапа','анапа','а','а',4,5,1,1,0.6),(4,9000000000,'ru','Москва','москва','м','а',5,6,1,1,0.7)")
            s.execute("CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))")
            for(entry in listOf(listOf("en","Ankara","ankara","a","a","5","6"),listOf("uk","Київ","київ","к","в","3","4"))) {
                val code=entry[0];val display=entry[1];val key=entry[2];val first=entry[3];val last=entry[4];val start=entry[5];val end=entry[6]
                for((i,id) in listOf(1L,2L,9000000000L).withIndex()) {
                    val nameId=(if(code=="en") 100 else 200)+i
                    s.execute("INSERT INTO city_names VALUES ($nameId,$id,'$code','$display','$key','$first','$last',$start,$end,1,1,0.8)")
                }
            }
            s.execute("DELETE FROM catalog_metadata")
            val counts=GameLanguage.entries.filter { it!=GameLanguage.Spanish }.associateWith { language ->
                com.cosmicpickle.citychain.domain.catalog.CatalogLanguageCounts(3,if(language==GameLanguage.Russian) 4 else 3,3,if(language==GameLanguage.Russian) 1 else 0,0,listOf(3,0,0))
            }
            for((key,value) in com.cosmicpickle.citychain.testing.currentCatalogMetadata(counts, mapOf("catalog_version" to "fixture"))) db.prepareStatement("INSERT INTO catalog_metadata VALUES (?,?)").use { it.setString(1,key);it.setString(2,value);it.executeUpdate() }
        } }
        action(file)
    } finally {
        Files.list(directory).use { files -> files.forEach { Files.deleteIfExists(it) } }
        Files.deleteIfExists(directory)
    }
}

internal fun executeSql(file: Path, sql: String) = DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
    db.createStatement().use { it.execute(sql) }
}

internal fun sha(path: Path): List<Byte> = Files.newInputStream(path).use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
    digest.digest().toList()
}

class ConsoleCatalogTest {
    @Test fun recognizedRankingAlgorithmsKeepPreparedIndicators() = catalogFixture { file ->
        for (algorithm in listOf("fr-v3", "fr-v4-pplc-bonus")) {
            executeSql(file,"UPDATE catalog_metadata SET value='$algorithm' WHERE key='algorithm_version'")
            if(algorithm=="fr-v3") assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(file) }
            else assertEquals(.8,ConsoleCatalogLoader.load(file).indicators.getValue("1").familiarityRank,0.0)
        }
    }
    @Test fun v2RequiresCountryTableAndProvenance() = catalogFixture { file ->
        DriverManager.getConnection("jdbc:sqlite:$file").use { db -> db.createStatement().use { it.execute("DROP TABLE country_names") } }
        assertThrows(Exception::class.java) { ConsoleCatalogLoader.load(file) }
    }
    @Test fun mappingAndResourceClosure() = catalogFixture { file ->
        val before = sha(file)
        val catalog = ConsoleCatalogLoader.load(file)
        assertEquals(before, sha(file))
        assertEquals(listOf("1", "2", "9000000000"), catalog.cities.map { it.id })
        val city = catalog.cities.first()
        assertEquals("RU", city.countryCode); assertNull(city.region)
        assertEquals(10000000L, city.population)
        assertEquals(GeoPoint(55.75,37.61), city.location)
        assertEquals(listOf("Столица"), city.names.getValue(GameLanguage.Russian).aliases)
        assertEquals(0.8, catalog.indicators.getValue("1").familiarityRank, 0.0)
        assertEquals(2, catalog.playerLookup.findExact("москва").size)
        assertEquals(LetterRange(6,7), catalog.playerLookup.findName("1", "Столица")!!.lastSymbol.range)
        val moved = file.resolveSibling("renamed.sqlite")
        Files.move(file, moved) // Windows fails if a leaked SQLite connection retains the file.
        assertEquals(2, catalog.playerLookup.findExact("москва").size)
        Files.move(moved, file)
    }

    @Test fun malformedCatalogsFailAndCloseResources() {
        val mutations = listOf(
            "UPDATE catalog_metadata SET value='99' WHERE key='schema_version'",
            "UPDATE catalog_metadata SET value='wrong' WHERE key='language.ru.normalization_version'",
            "UPDATE catalog_metadata SET value='wrong' WHERE key='language.ru.letter_rules_version'",
            "UPDATE catalog_metadata SET value='wrong' WHERE key='algorithm_version'",
            "DELETE FROM catalog_metadata WHERE key='catalog_version'",
            "UPDATE city_names SET cityId=99 WHERE nameId=2",
            "UPDATE city_names SET isCanonical=0 WHERE nameId=1",
            "UPDATE city_names SET isCanonical=1 WHERE nameId=2",
            "UPDATE city_names SET familiarityRank=0.5 WHERE nameId=2",
            "UPDATE city_names SET familiarityRank=2 WHERE nameId IN (1,2)",
            "UPDATE city_names SET familiarityRank=NULL WHERE nameId=1",
            "UPDATE city_names SET difficulty=5 WHERE nameId=1",
            "UPDATE city_names SET difficulty='text' WHERE nameId=1",
            "UPDATE city_names SET normalizedKey='москва' WHERE nameId=2",
            "UPDATE city_names SET normalizedKey='wrong' WHERE nameId=2",
            "UPDATE city_names SET firstLetter='м' WHERE nameId=2",
            "UPDATE city_names SET lastEnd=6 WHERE nameId=2",
            "UPDATE cities SET latitude=100 WHERE id=1",
            "UPDATE cities SET population=NULL WHERE id=1",
            "UPDATE cities SET countryCode='bad' WHERE id=1",
            "UPDATE cities SET featureCode=NULL WHERE id=1",
            "DROP TABLE city_names",
        )
        for (sql in mutations) catalogFixture { file ->
            executeSql(file, sql)
            val before = sha(file)
            try { ConsoleCatalogLoader.load(file); fail("Accepted malformed catalog: $sql") }
            catch (failure: IllegalArgumentException) { assertTrue(failure.message!!.contains(file.toAbsolutePath().toString())) }
            assertEquals(before, sha(file))
            val moved = file.resolveSibling("failed-closed.sqlite")
            Files.move(file, moved); Files.move(moved, file)
        }
    }

    @Test fun missingAndCorruptFilesDoNotStartEmptyGame() {
        val dir = Files.createTempDirectory("console-missing-")
        try {
            val missing = dir.resolve("missing.sqlite")
            try { ConsoleCatalogLoader.load(missing); fail("Created missing file") } catch (_: IllegalArgumentException) { }
            assertFalse(Files.exists(missing))
            Files.writeString(missing, "not SQLite")
            try { ConsoleCatalogLoader.load(missing); fail("Accepted corrupt file") } catch (_: IllegalArgumentException) { }
            Files.delete(missing)
        } finally { Files.delete(dir) }
    }

    @Test fun realAssetComposition() {
        val file = Path.of(DEFAULT_DATABASE)
        val before = sha(file)
        val catalog = ConsoleCatalogLoader.load(file)
        assertEquals("ru-en-uk-no-districts-v1", catalog.version)
        assertEquals(34609, catalog.cities.size)
        assertEquals(1002, catalog.cities.sumOf { it.names.getValue(GameLanguage.Russian).aliases.size })
        assertEquals(listOf(375,2641,31593), (1..3).map { level -> catalog.indicators.values.count { it.difficulty == level } })
        for ((key, id) in mapOf("ереван" to "616052", "астана" to "1526273", "мурманск" to "524305", "питер" to "498817")) {
            assertEquals(setOf(id), catalog.playerLookup.findExact(key).map { it.name.cityId }.toSet())
        }
        assertTrue(catalog.playerLookup.findExact("эривань").isEmpty())
        assertTrue(catalog.playerLookup.findExact("нур-султан").isEmpty())
        val engine = catalog.newEngine(RandomSource { 0.999999 })
        val start = engine.startSession(CommandHeader("start", "s", 0), catalog.config(Difficulty.Hard)) as EngineResult.Applied
        assertFalse(start.snapshot.config.battle)
        assertNull(start.snapshot.battle)
        val candidate = catalog.cities.first { city ->
            val name = catalog.playerLookup.findName(city.id, city.names.getValue(GameLanguage.Russian).canonicalName)!!
            city.id !in start.snapshot.usedCityIds && name.firstSymbol.letter == start.snapshot.requiredFirstLetter &&
                catalog.playerLookup.findExact(name.normalizedKey).map { it.name.cityId }.distinct().size == 1
        }
        val human = engine.submitHumanMove(CommandHeader("human", "s", start.snapshot.revision), candidate.names.getValue(GameLanguage.Russian).canonicalName) as EngineResult.Applied
        assertEquals(PlayerScoreCalculator.calculatePoints(catalog.indicators.getValue(candidate.id).familiarityRank), human.snapshot.humanScore)
        val ai = engine.makeAiMove(CommandHeader("ai", "s", human.snapshot.revision))
        assertTrue(ai is EngineResult.Applied)
        assertEquals(before, sha(file))
    }

    @Test fun newCitiesInDefaultConsoleDialogueAreNotMissing() {
        val catalog = ConsoleCatalogLoader.load(Path.of(DEFAULT_DATABASE))
        val output = java.io.StringWriter()
        val input = java.io.BufferedReader(java.io.StringReader("Ереван\nАстана\n/exit\n"))
        assertEquals(0, ConsoleGame(catalog.newEngine(RandomSource { 0.999999 }), catalog.playerLookup,
            catalog.config(Difficulty.Hard), input, output, "new-asset").run())
        assertFalse(output.toString().contains("Такого города нет"))
        assertTrue(output.toString().contains("Игра завершена"))
    }
}
