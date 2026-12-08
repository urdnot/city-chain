package com.cosmicpickle.citychain.data.catalog

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.database.CursorWrapper
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.catalog.AICandidate
import com.cosmicpickle.citychain.domain.catalog.AICitiesStore
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger

class CatalogRepositoryTest {
    @Test fun hardSelectionHydratesOnlyChosenRealCity() {
        val provider = AndroidCatalogProvider(InstrumentationRegistry.getInstrumentation().targetContext)
        provider.getOrOpen(GameLanguage.English).use { owner ->
            assertEquals(0L, owner.repository.stats.nameRows.get())
            val engine = owner.newEngine(testScoreTargets, RandomSource { .99 })
            val result = owner.execute(engine, EngineCommand.Start(CommandHeader("hard", "s", 0), owner.sessionConfig(Difficulty.Hard)))
            assertTrue(result is EngineResult.Applied)
            assertEquals(owner.metadata.getValue("language.en.count.canonical").toLong(), owner.repository.stats.aiCandidates.get())
            assertEquals(1L, owner.repository.stats.cityModels.get())
            assertEquals(1, result.snapshot!!.history.moves.size)
        }
    }

    @Test fun fuzzyConfirmationRereadsCityAndScoresOnlyOnce() = SmallCatalog.withFile { file, manifest ->
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            db.execSQL("INSERT INTO cities VALUES (2,'GR','PPLC',37.98,23.73,3000000)")
            db.execSQL("INSERT INTO city_names VALUES (4,2,'ru','Афины','афины','а','н',3,4,1,1,0.8)")
        }
        owner(file, manifest).use { owner ->
            val startOnly = object : AICitiesStore by owner.aiStore {
                override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                    owner.aiStore.visitCandidates(query) { if (it.cityId == "1") consume(it) }
                }
            }
            val engine = GameEngine(testScoreTargets, owner.playerLookup, owner.gameplayLookup, startOnly, RandomSource { .99 }, owner.rulesVersion, owner.profile)
            owner.execute(engine, EngineCommand.Start(CommandHeader("start", "s", 0), owner.sessionConfig(Difficulty.Easy)))
            val suggested = owner.execute(engine, EngineCommand.Submit(CommandHeader("input", "s", 1), "Афина")) as EngineResult.Applied
            val choice = requireNotNull(suggested.snapshot.pendingChoice)
            val command = EngineCommand.Confirm(CommandHeader("confirm", "s", suggested.snapshot.revision), choice.token, "2")
            val accepted = owner.execute(engine, command) as EngineResult.Applied
            assertEquals(1, accepted.snapshot.humanCorrectMoves)
            assertEquals(setOf("1", "2"), accepted.snapshot.usedCityIds)
            assertTrue(accepted.snapshot.humanScore > 0)
            val repeated = owner.execute(engine, command)
            assertTrue(repeated is EngineResult.AlreadyApplied)
            assertEquals(accepted.snapshot.humanScore, repeated.snapshot!!.humanScore)
        }
    }

    private fun owner(file: File, manifest: CatalogManifest, language: GameLanguage = GameLanguage.Russian,
        cursors: CatalogCursorFactory? = null): AndroidCatalogBundle {
        val installed = CatalogInstaller.Installed(CatalogCompatibility.open(file), GameLanguageProfiles.production.require(language), manifest, file, emptyMap())
        return if (cursors == null) AndroidCatalogBundle(installed) else AndroidCatalogBundle(installed, cursors)
    }

    @Test fun openAndAiEnumerationDoNotMaterializeCities() = withProvider { provider, _, _ ->
        provider.getOrOpen().use { owner ->
            assertEquals(0L, owner.repository.stats.nameRows.get())
            assertEquals(0L, owner.repository.stats.cityModels.get())
            owner.aiStore.visitCandidates(AICandidateQuery(null, 3)) { assertTrue(it.canonicalName.isNotBlank()) }
            assertEquals(0L, owner.repository.stats.nameRows.get())
            assertEquals(0L, owner.repository.stats.cityModels.get())
            val engine = owner.newEngine(testScoreTargets, RandomSource { .99 })
            val result = owner.execute(engine, EngineCommand.Start(CommandHeader("start", "s", 0), owner.sessionConfig(Difficulty.Hard)))
            assertTrue(result is EngineResult.Applied)
            assertEquals(1L, owner.repository.stats.cityModels.get())
        }
    }

    @Test fun chunkedHydrationPreservesFullModelsAcrossLanguages() = SmallCatalog.withFile { file, manifest ->
        for (language in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            val queries = AtomicInteger()
            owner(file, manifest, language, CatalogCursorFactory { db, sql, args, signal ->
                queries.incrementAndGet(); CatalogCompatibility.query(db, sql, signal, args)
            }).use { owner ->
                val reference = owner.reference()
                val ids = (1..600).map { it.toString() } + "9000000000"
                val loaded = owner.read { owner.repository.loadCities(ids) }
                assertEquals(4, queries.get()) // two queries per chunk, not per city
                assertEquals(reference.cities, loaded.mapValues { it.value.city })
                assertEquals(reference.gameplay, loaded.mapValues { it.value.data })
                val second = owner.read { owner.repository.loadCities(reference.cities.keys) }
                assertEquals(loaded, second)
                assertNull(owner.gameplayLookup.find("unknown")); assertNull(owner.gameplayLookup.find("01"))
                assertNull(owner.playerLookup.findName("unknown", "Москва"))
            }
        }
    }

    @Test fun exactFuzzyAndConfirmationKeepReferenceResults() = SmallCatalog.withFile { file, manifest ->
        for ((language, canonical, typo) in listOf(Triple(GameLanguage.Russian, "Москва", "Моска"),
            Triple(GameLanguage.English, "Ankara", "Ankra"), Triple(GameLanguage.Ukrainian, "Київ", "Київа"))) {
            owner(file, manifest, language).use { owner ->
                val reference = owner.reference()
                val actual = CityNameResolver(owner.playerLookup, owner.profile)
                val expected = CityNameResolver(reference.lookup, owner.profile)
                for (text in listOf(canonical, typo, "!!!", "А", "xqzqzqzqzqzq") + reference.cities.values.flatMap { it.names.getValue(language).aliases }) {
                    for (letter in listOf<Char?>(null, reference.lookup.findName("1", canonical)!!.firstSymbol.letter))
                        assertEquals(resolutionKey(expected.resolve(text, letter)), resolutionKey(actual.resolve(text, letter)))
                }
                val name = owner.playerLookup.findName("1", canonical)!!
                val key = (owner.profile.normalizer.normalize(canonical) as NameNormalizationResult.Success).key
                assertThrows(UnsupportedOperationException::class.java) {
                    (owner.playerLookup.findExact(key) as MutableList).clear()
                }
                assertEquals(reference.lookup.findName("1", canonical)!!.city, name.city)
                assertEquals(name.city, owner.playerLookup.findName("1", canonical)!!.city)
                assertNull(owner.playerLookup.findName("1", canonical.lowercase()))
            }
        }
    }

    @Test fun scalarErrorsFailOnAccessAndNotDuringGlobalPreloading() {
        for (field in listOf("nameId=0", "cityId=0", "isCanonical=2", "difficulty=5", "familiarityRank=2.0", "familiarityRank=1e999", "lastStart=-1")) {
            SmallCatalog.withFile { file, manifest ->
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
                    it.execSQL("PRAGMA ignore_check_constraints=ON")
                    it.execSQL("UPDATE city_names SET $field WHERE nameId=2")
                }
                owner(file, manifest).use { owner ->
                    assertEquals(0L, owner.repository.stats.nameRows.get())
                    assertThrows(IllegalArgumentException::class.java) { owner.playerLookup.findExact("столица") }
                }
            }
        }
    }

    @Test fun inconsistentAliasIndicatorsStillFailOnHydration() = SmallCatalog.withFile { file, manifest ->
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use {
            it.execSQL("UPDATE city_names SET familiarityRank=0.5 WHERE nameId=2")
        }
        owner(file, manifest).use { owner -> assertThrows(IllegalArgumentException::class.java) { owner.playerLookup.findExact("москва") } }
    }

    @Test fun cancelFuzzyClosesCursorWithoutBuildingCities() = SmallCatalog.withFile { file, manifest ->
        val signal = CancellationSignal(); val opened = AtomicInteger(); val closed = AtomicInteger()
        owner(file, manifest, cursors = CatalogCursorFactory { db, sql, args, nativeSignal ->
            opened.incrementAndGet()
            object : CursorWrapper(CatalogCompatibility.query(db, sql, nativeSignal, args)) {
                override fun moveToNext(): Boolean = super.moveToNext().also { if (it) signal.cancel() }
                override fun close() { try { super.close() } finally { closed.incrementAndGet() } }
            }
        }).use { owner ->
            assertThrows(CancellationException::class.java) { owner.read(signal) { owner.playerLookup.findSimilar("моска", 1, 'м') } }
            assertEquals(opened.get(), closed.get())
            assertEquals(0L, owner.repository.stats.cityModels.get())
        }
    }

    @Test fun fuzzyDoesNotTruncateOrHydrateRejectedNames() = SmallCatalog.withFile { file, manifest ->
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            for (i in 100..107) {
                db.execSQL("INSERT INTO cities VALUES (?,'RU','PPL',55,37,6000)", arrayOf(i))
                db.execSQL("INSERT INTO city_names VALUES (?,?,'ru','Москва','москва','м','а',5,6,1,1,0.5)", arrayOf(i, i))
            }
        }
        owner(file, manifest).use { owner ->
            val expected = owner.reference()
            val lookup = owner.playerLookup
            assertEquals(10, lookup.findSimilar("моска", 1, 'м').size)
            assertEquals(10L, owner.repository.stats.cityModels.get())
            val before = owner.repository.stats.cityModels.get()
            assertTrue(lookup.findSimilar("мzzzzzz", 1, 'м').isEmpty())
            assertEquals(before, owner.repository.stats.cityModels.get())
            assertEquals(resolutionKey(CityNameResolver(expected.lookup).resolve("Моска", 'м')),
                resolutionKey(CityNameResolver(lookup).resolve("Моска", 'м')))
        }
    }

    @Test fun realCatalogPrefixAndLengthAssumptionsAndPlans() {
        val provider = AndroidCatalogProvider(InstrumentationRegistry.getInstrumentation().targetContext)
        for (language in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) provider.getOrOpen(language).use { owner ->
            owner.read {
                owner.query("SELECT count(*) FROM city_names WHERE language=? AND substr(normalizedKey,1,1)<>firstLetter", arrayOf(language.code)).use {
                    assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
                }
                val (sql, args) = CatalogRepository.fuzzyStatement(language, 8, 2, if (language == GameLanguage.English) 's' else 'с')
                owner.query("EXPLAIN QUERY PLAN $sql", args).use { rows ->
                    val plan = buildList { while (rows.moveToNext()) add(rows.getString(3)) }.joinToString()
                    assertTrue(plan, plan.contains("normalizedKey>"))
                }
                owner.query("SELECT normalizedKey,length(normalizedKey) FROM city_names WHERE language=?", arrayOf(language.code)).use { rows ->
                    while (rows.moveToNext()) assertEquals(rows.getString(0).length, rows.getInt(1))
                }
            }
            assertEquals(0L, owner.repository.stats.cityModels.get())
        }
    }

    @Test fun unicodeRangesAndCountryFallbackSurviveRepeatedReads() = SmallCatalog.withFile { file, original ->
        for ((language, nameId, display) in listOf(Triple(GameLanguage.Russian, 2, "--Ёлки’"),
            Triple(GameLanguage.English, 20, "'Ånkara"), Triple(GameLanguage.Ukrainian, 30, "'Ґород"))) {
            val profile = GameLanguageProfiles.production.require(language)
            val key = (profile.normalizer.normalize(display) as NameNormalizationResult.Success).key
            val first = profile.letterRules.firstSymbol(display) as CitySymbolResult.Found
            val last = profile.letterRules.lastSymbol(display) as CitySymbolResult.Found
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                db.execSQL("INSERT OR REPLACE INTO country_names VALUES ('RU','en','Russia')")
                db.execSQL("UPDATE city_names SET displayName=?,normalizedKey=?,firstLetter=?,lastLetter=?,lastStart=?,lastEnd=? WHERE nameId=?",
                    arrayOf<Any>(display, key, first.letter.toString(), last.letter.toString(), last.range.startInclusive, last.range.endExclusive, nameId))
            }
            owner(file, original, language).use { owner ->
                val actual = owner.playerLookup.findExact(key).single().name
                assertEquals(display, actual.playedName)
                assertEquals(first, actual.firstSymbol); assertEquals(last, actual.lastSymbol)
                assertEquals("Russia", actual.city.countryNames["en"])
                assertEquals("PPLC", actual.city.featureCode)
                assertEquals(10_000_000L, actual.city.population)
                if (language != GameLanguage.English) assertNull(actual.city.countryNames[language.code])
                assertEquals(actual.city, owner.playerLookup.findName("1", display)!!.city)
                assertTrue(owner.playerLookup.findSimilar(key, 0, first.letter).any { it.name.playedName == display })
            }
        }
    }
}
