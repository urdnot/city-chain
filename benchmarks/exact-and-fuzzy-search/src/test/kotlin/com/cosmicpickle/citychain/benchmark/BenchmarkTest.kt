package com.cosmicpickle.citychain.benchmark

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.random.Random

class BenchmarkTest {
    @Test fun apostropheProjectionRejectsCorruptStoredKey() {
        val source=java.nio.file.Path.of(System.getProperty("cityGameRoot")).resolve("test-fixtures/catalog/english-stage22.sqlite")
        val file=temp.root.toPath().resolve("apostrophe.sqlite")
        Files.copy(source,file)
        fun replaceKey(key:String) = DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
            c.prepareStatement("UPDATE city_names SET displayName=?,normalizedKey=?,firstLetter='j',lastLetter='s',lastStart=7,lastEnd=8 WHERE cityId=1 AND language='en' AND isCanonical=1").use {
                it.setString(1,"--John’s''");it.setString(2,key);it.executeUpdate()
            }
        }
        replaceKey("john's")
        val hash=fileHash(file)
        val catalog=loadCatalog(file,GameLanguage.English)
        val lookup=InMemoryPlayerCitiesLookup(catalog.cities.map { it.city },catalog.version,GameLanguage.English,catalog.profile)
        assertTrue(CityNameResolver(lookup,catalog.profile).resolve("Johnʼs") is NameResolution.Exact)
        assertEquals(hash,fileHash(file))
        replaceKey("corrupt")
        assertThrows(IllegalArgumentException::class.java) { loadCatalog(file,GameLanguage.English) }
        replaceKey("john's")
        DriverManager.getConnection("jdbc:sqlite:$file").use { c -> c.createStatement().use {
            it.execute("UPDATE catalog_metadata SET value='english-apostrophe-v2' WHERE key IN ('language.en.letter_rules_version','language.en.normalization_version')")
        } }
        assertThrows(IllegalArgumentException::class.java) { loadCatalog(file,GameLanguage.English) }
    }

    @Test fun v2WithoutCountryTableIsRejected() {
        val path=fixture()
        DriverManager.getConnection("jdbc:sqlite:$path").use { c -> c.createStatement().use { it.execute("DROP TABLE country_names") } }
        assertThrows(Exception::class.java) { loadCatalog(path) }
    }
    @get:Rule val temp = TemporaryFolder()
    private val ru = GameLanguage.Russian
    private fun named(id: String,name: String, difficulty: Int=1,vararg aliases: String) =
        BenchmarkCity(City(id,mapOf(ru to CityNames(name,aliases.toList()))),difficulty)
    private fun data(): List<BenchmarkCity> = (1..3).flatMap { d -> (0..20).map { i ->
        named("${100*d+i}","Город${"абвгдежзийклмнопрстуфхцчшщъыьэюя"[i]}${"абвг"[d-1]}",d,"Алиас${"абвгдежзийклмнопрстуфхцчшщъыьэюя"[i]}${"абвг"[d-1]}")
    } }
    private fun fixture() = temp.root.toPath().resolve("catalog.sqlite").also { path ->
        DriverManager.getConnection("jdbc:sqlite:$path").use { c -> c.createStatement().use { s ->
            s.execute("CREATE TABLE catalog_metadata(key TEXT,value TEXT)")
            s.execute("INSERT INTO catalog_metadata VALUES ('schema_version','1'),('catalog_version','fixture'),('algorithm_version','fr-v3'),('letter_rules_version','russian-stage2-v1'),('normalization_version','russian-stage2-v1')")
            s.execute("CREATE TABLE cities(id INTEGER,countryCode TEXT,latitude REAL,longitude REAL,population INTEGER)")
            s.execute("CREATE TABLE city_names(nameId INTEGER,cityId INTEGER,displayName TEXT,isCanonical INTEGER,difficulty INTEGER,language TEXT,familiarityRank REAL DEFAULT 0.0)")
            for ((column, type) in listOf("normalizedKey" to "TEXT", "firstLetter" to "TEXT", "lastLetter" to "TEXT", "lastStart" to "INTEGER", "lastEnd" to "INTEGER"))
                s.execute("ALTER TABLE city_names ADD COLUMN $column $type")
            data().forEach { row ->
                s.execute("INSERT INTO cities VALUES (${row.city.id},'RU',55,37,5000)")
                val names = row.city.names.getValue(ru)
                s.execute("INSERT INTO city_names(nameId,cityId,displayName,isCanonical,difficulty,language) VALUES (${row.city.id.toInt()*2},${row.city.id},'${names.canonicalName}',1,${row.difficulty},'ru')")
                s.execute("INSERT INTO city_names(nameId,cityId,displayName,isCanonical,difficulty,language) VALUES (${row.city.id.toInt()*2+1},${row.city.id},'${names.aliases.single()}',0,${row.difficulty},'ru')")
                for ((index, display) in listOf(names.canonicalName, names.aliases.single()).withIndex()) {
                    val profile = com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian
                    val key = (profile.normalizer.normalize(display) as com.cosmicpickle.citychain.domain.language.NameNormalizationResult.Success).key
                    val first = profile.letterRules.firstSymbol(display) as com.cosmicpickle.citychain.domain.language.CitySymbolResult.Found
                    val last = profile.letterRules.lastSymbol(display) as com.cosmicpickle.citychain.domain.language.CitySymbolResult.Found
                    s.execute("UPDATE city_names SET normalizedKey='$key',firstLetter='${first.letter}',lastLetter='${last.letter}',lastStart=${last.range.startInclusive},lastEnd=${last.range.endExclusive} WHERE nameId=${row.city.id.toInt()*2+index}")
                }
            }
            s.execute("CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))")
            for(row in data()) for(code in listOf("en","uk")) {
                val id=row.city.id;val display=if(code=="en") "Ankara" else "Київ";val key=if(code=="en") "ankara" else "київ"
                val first=if(code=="en") "a" else "к";val last=if(code=="en") "a" else "в";val start=if(code=="en") 5 else 3
                s.execute("INSERT INTO city_names(nameId,cityId,displayName,isCanonical,difficulty,language,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd) VALUES (${row.city.id.toLong()*10+(if(code=="en") 2 else 3)},$id,'$display',1,${row.difficulty},'$code','$key','$first','$last',$start,${start+1})")
            }
            s.execute("DELETE FROM catalog_metadata")
            val counts=GameLanguage.entries.filter { it!=GameLanguage.Spanish }.associateWith { language ->
                com.cosmicpickle.citychain.domain.catalog.CatalogLanguageCounts(63,if(language==ru) 126 else 63,63,if(language==ru) 63 else 0,0,listOf(21,21,21))
            }
            for((key,value) in com.cosmicpickle.citychain.testing.currentCatalogMetadata(counts,mapOf("catalog_version" to "fixture"))) c.prepareStatement("INSERT INTO catalog_metadata VALUES (?,?)").use { it.setString(1,key);it.setString(2,value);it.executeUpdate() }
        } }
    }

    @Test fun standaloneCliAndParameters() {
        val root = temp.root.toPath()
        val defaults = Options.parse(emptyArray(),root)
        assertEquals(root.resolve("app/src/main/assets/catalog/cities-ru.sqlite"), defaults.db)
        assertEquals(42L,defaults.seed); assertEquals(5,defaults.warmup); assertEquals(20,defaults.iterations)
        assertEquals(root.resolve("custom.sqlite"),Options.parse(arrayOf("--db","custom.sqlite"),root).db)
        listOf(arrayOf("--bad","1"),arrayOf("--seed"),arrayOf("--iterations","0"),arrayOf("--warmup","-1"),arrayOf("--seed","x"),arrayOf("--seed","1","--seed","2")).forEach { args ->
            assertThrows(Exception::class.java) { Options.parse(args,root) }
        }
        val output = ByteArrayOutputStream()
        assertEquals(0,runCli(arrayOf("--help"),root,PrintStream(output)))
        assertTrue(output.toString().contains("--iterations"))
        assertEquals(1,runCli(arrayOf("--db","missing.sqlite"),root,PrintStream(output),PrintStream(output)))
        assertFalse(Files.exists(root.resolve("missing.sqlite")))
    }

    @Test fun sqliteMappingAndReadOnlyPreservation() {
        val path=fixture(); val hash=fileHash(path)
        val loaded=loadCatalog(path)
        assertEquals("fixture",loaded.version); assertEquals(63,loaded.cities.size); assertEquals(126,loaded.nameCount)
        assertEquals("100",loaded.cities.first().city.id); assertEquals("RU",loaded.cities.first().city.countryCode)
        assertEquals(GeoPoint(55.0,37.0),loaded.cities.first().city.location)
        assertEquals(5000L,loaded.cities.first().city.population); assertNull(loaded.cities.first().city.region)
        val lookup=InMemoryPlayerCitiesLookup(loaded.cities.map { it.city },loaded.version)
        assertEquals(1,lookup.findExact("алиасаа").size)
        assertEquals(hash,fileHash(path))
    }

    @Test fun rankingAlgorithmCompatibilityIsExplicit() {
        val path=fixture()
        for (algorithm in listOf("fr-v3","fr-v4-pplc-bonus","unknown")) {
            DriverManager.getConnection("jdbc:sqlite:$path").use { c -> c.createStatement().use {
                it.execute("UPDATE catalog_metadata SET value='$algorithm' WHERE key='algorithm_version'")
            } }
            if(algorithm!="fr-v4-pplc-bonus") assertThrows(IllegalArgumentException::class.java) { loadCatalog(path) }
            else assertEquals(63,loadCatalog(path).cities.size)
        }
    }

    @Test fun defaultAssetRelease() {
        val root = java.nio.file.Path.of(System.getProperty("cityGameRoot"))
        val path = Options.parse(emptyArray(), root).db
        val catalog = loadCatalog(path)
        assertEquals("ru-en-uk-three-levels-v1", catalog.version)
        assertEquals(34831, catalog.cities.size)
        assertEquals(35837, catalog.nameCount)
        assertEquals("93c892313d737373f679d80c2528524d2a33c6b5e0add5d8fd094de9460f7a62", fileHash(path))
    }

    @Test fun invalidSchemaAndMissingCanonicalFail() {
        val path=fixture()
        DriverManager.getConnection("jdbc:sqlite:$path").use { c -> c.createStatement().use { it.execute("DELETE FROM city_names WHERE cityId=100 AND isCanonical=1") } }
        assertThrows(Exception::class.java) { loadCatalog(path) }
        val wrong=temp.root.toPath().resolve("wrong.sqlite")
        DriverManager.getConnection("jdbc:sqlite:$wrong").use { c -> c.createStatement().use { it.execute("CREATE TABLE wrong(id INTEGER)") } }
        assertThrows(Exception::class.java) { loadCatalog(wrong) }
    }

    @Test fun samplesAreDistinctBalancedAndIndependentOfInputOrder() {
        val selected=selectCities(data(),42)
        assertEquals(60,selected.size); assertEquals(60,selected.map { it.city.id }.distinct().size)
        assertEquals(mapOf(1 to 20,2 to 20,3 to 20),selected.groupingBy { it.difficulty }.eachCount())
        assertEquals(selected.map { it.city.id },selectCities(data().reversed(),42).map { it.city.id })
        assertNotEquals(selected.map { it.city.id },selectCities(data(),43).map { it.city.id })
        assertThrows(IllegalArgumentException::class.java) { selectCities(data().filterNot { it.difficulty==3 && it.city.id.toInt()%100>=19 },42) }
    }

    @Test fun errorsHaveActualDistanceAndNoExactCollision() {
        val lookup=InMemoryPlayerCitiesLookup(data().map { it.city },"fixture")
        val selected=selectCities(data(),42)
        val queries=QueryPreparer(lookup,42).prepare(selected)
        assertEquals(120,queries.size)
        assertEquals(queries.take(60).map { it.cityId },queries.drop(60).map { it.cityId })
        (1..3).forEach { d -> assertEquals(mapOf(1 to 10,2 to 10),queries.filter { it.phase==Phase.Typo && it.target.difficulty==d }.groupingBy { it.edits }.eachCount()) }
        queries.drop(60).forEach { query ->
            val original=(com.cosmicpickle.citychain.domain.language.RussianCityNameNormalizer().normalize(query.canonicalName) as com.cosmicpickle.citychain.domain.language.NameNormalizationResult.Success).key
            assertEquals(EditDistance.WithinLimit(query.edits),BoundedLevenshtein.distance(original,query.input,query.edits))
            assertTrue(lookup.findExact(query.input).isEmpty())
        }
        assertEquals(queries.map { it.input },QueryPreparer(lookup,42).prepare(selectCities(data().reversed(),42)).map { it.input })
    }

    @Test fun rejectsCancelledNormalizedInvalidAndAccidentalExactChanges() {
        val lookup=InMemoryPlayerCitiesLookup(listOf(named("1","Москва").city,named("2","Моска").city),"v1")
        val preparer=QueryPreparer(lookup,42)
        for (bad in listOf("москва","МОСКВА","Moscow","моска")) {
            var calls=0
            assertThrows(IllegalStateException::class.java) { preparer.generate("москва",1,Random(1),"1") { _,_,_ -> calls++; bad } }
            assertEquals(200,calls)
        }
        val short=preparer.generate("а",2,Random(2),"short")
        assertEquals(EditDistance.WithinLimit(2),BoundedLevenshtein.distance("а",short,2))
    }

    @Test fun statisticsKnownSamples() {
        assertEquals(Statistics(2.5,4,1,4,4),Statistics.of(listOf(4,1,3,2)))
        assertEquals(Statistics(5.0,5,5,5,1),Statistics.of(listOf(5)))
        assertEquals(19L,Statistics.of((1L..20L).toList()).p95Ns)
        assertThrows(IllegalArgumentException::class.java) { Statistics.of(emptyList()) }
        assertEquals("1.234",micros(1234))
    }

    @Test fun timerIncludesOnlyResolveAndEachCallIsConsumedAfterEnd() {
        val city=named("1","Москва")
        val resolver=CityNameResolver(InMemoryPlayerCitiesLookup(listOf(city.city),"v1"))
        var inside=false; var ticks=0; var calls=0
        val runner=MeasurementRunner({ input -> assertTrue(inside); calls++; resolver.resolve(input) },{
            inside=!inside; (ticks++/2)*1000L + if(inside) 0L else 100L
        })
        val result=runner.run(listOf(Query(city,Phase.Exact,"Москва",0)),42,0,3)
        assertFalse(inside); assertEquals(3,calls)
        assertEquals(listOf(100L,100L,100L),result.measurements.single().samples)
        assertTrue(result.measurements.single().outcome.targetFound)
    }

    @Test fun warmupIsUntimedAndDoesNotChangeQueries() {
        val city=named("1","Москва")
        val resolver=CityNameResolver(InMemoryPlayerCitiesLookup(listOf(city.city),"v1"))
        var calls=0; var clockCalls=0
        val result=MeasurementRunner({ calls++; resolver.resolve(it) },{ (clockCalls++).toLong() })
            .run(listOf(Query(city,Phase.Exact,"Москва",0)),42,5,2)
        assertEquals(7,calls); assertEquals(4,clockCalls); assertEquals(2,result.measurements.single().samples.size)
    }

    @Test fun outputContainsIndividualResultsAndHonestStatuses() {
        val city=named("1","Москва")
        val short=named("9","Томск")
        val resolver=CityNameResolver(InMemoryPlayerCitiesLookup(listOf(city.city,named("2","Москва").city,short.city),"v1"))
        val queries=listOf(Query(city,Phase.Exact,"Москва",0),Query(city,Phase.Typo,"Моска",1),
            Query(short,Phase.Typo,"Том",2),Query(city,Phase.Typo,"Щщщщщщ",2))
        val result=MeasurementRunner(resolver::resolve).run(queries,42,0,1)
        assertEquals(2,result.measurements.first().outcome.candidates.size)
        assertTrue(result.measurements[1].outcome.targetFound)
        assertFalse(result.measurements[2].outcome.fuzzyExecuted)
        assertTrue(result.measurements[3].outcome.fuzzyExecuted)
        assertFalse(result.measurements[3].outcome.targetFound)
        val missingTarget = named("99","Москва")
        val crowded = CityNameResolver(InMemoryPlayerCitiesLookup((1..6).map { named("$it","Москва").city } + missingTarget.city,"v1"))
        val missQuery = Query(missingTarget,Phase.Typo,"Моска",1)
        val fuzzyMiss = Outcome.of(missQuery,crowded.resolve(missQuery.input))
        assertEquals("Fuzzy",fuzzyMiss.status); assertEquals(5,fuzzyMiss.candidates.size)
        assertFalse(fuzzyMiss.targetFound); assertTrue(fuzzyMiss.fuzzyExecuted)
        val tooLong = Query(city,Phase.Typo,"а".repeat(101),2)
        val invalid = Outcome.of(tooLong,resolver.resolve(tooLong.input))
        assertEquals("Invalid",invalid.status); assertFalse(invalid.fuzzyExecuted)
        val bytes=ByteArrayOutputStream(); printMeasurements(result,PrintStream(bytes,true,Charsets.UTF_8))
        val text=bytes.toString(Charsets.UTF_8)
        assertTrue(text.contains("Москва")); assertTrue(text.contains("short-key")); assertTrue(text.contains("NoMatch"))
        assertTrue(text.contains("median_us")); assertTrue(text.contains("checksum="))
    }
}
