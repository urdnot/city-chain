package com.example.citygame.domain.language

import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import org.junit.Assert.*
import org.junit.Test

class SeparatorLanguageTest {
    @Test fun cleanupFollowsGlyphAndSpaceNormalizationButNeverRepairsInvalidInput() {
        for ((profile, a, b) in listOf(Triple(GameLanguageProfiles.russian,"А","Б"),Triple(GameLanguageProfiles.english,"A","B"))) {
            val x=a.lowercase();val y=b.lowercase()
            fun key(s:String)=(profile.normalizer.normalize(s) as NameNormalizationResult.Success).key
            for ((source,expected) in mapOf(" --’’$a’-- " to x,"$a--’’$b" to "$x-'$y",
                "$a-'-$b" to "$x-'-$y","$a - - ’ ʼ $b" to "$x-'$y","$a’’ʼ$b" to "$x'$y",
                "$a‐‑$b" to "$x-$y")) {
                assertEquals(source,expected,key(source));assertEquals(expected,key(key(source)))
            }
            assertTrue(profile.normalizer.normalize(" --’’ ") is NameNormalizationResult.InvalidName)
            assertTrue(profile.normalizer.normalize("--${a}1--") is NameNormalizationResult.InvalidName)
            val source="--$a’$b''"
            assertEquals(CitySymbolResult.Found(x.single(),LetterRange(2,3)),profile.letterRules.firstSymbol(source))
            assertEquals(CitySymbolResult.Found(y.single(),LetterRange(4,5)),profile.letterRules.lastSymbol(source))
            val city=City("1",mapOf(profile.language to CityNames(source,listOf("$a’$b"))))
            val lookup=InMemoryPlayerCitiesLookup(listOf(city),"separator",profile.language,profile)
            assertEquals(2,lookup.findExact("$x'$y").size)
            assertEquals(source,lookup.findName("1",source)!!.playedName)
            assertNotNull(lookup.findName("1","$a’$b"))
        }
        assertTrue(GameLanguageProfiles.russian.normalizer.normalize("--А`Б--") is NameNormalizationResult.InvalidName)
        assertEquals(NameNormalizationResult.Success("ab"),GameLanguageProfiles.english.normalizer.normalize("--A`B--"))
        assertEquals(NameNormalizationResult.Success("е-б"),GameLanguageProfiles.russian.normalizer.normalize("--Е\u0308--Б''"))
        assertEquals(NameNormalizationResult.Success("e-b"),GameLanguageProfiles.english.normalizer.normalize("--E\u0301--B''"))
    }

    @Test fun legacyProfilesKeepTheirStoredSemanticsAndOnlyCurrentCleans() {
        for ((storage,working,letters) in listOf(
            Triple(GameLanguageProfiles.apostropheRussian,GameLanguageProfiles.russian,"А" to "Б"),
            Triple(GameLanguageProfiles.apostropheEnglish,GameLanguageProfiles.english,"A" to "B"))) {
            val (a,b)=letters
            val source="--${a}’’${b}--";val x=a.lowercase();val y=b.lowercase()
            assertEquals(NameNormalizationResult.Success("--$x''$y--"),storage.normalizer.normalize(source))
            assertEquals(NameNormalizationResult.Success("$x'$y"),working.normalizer.normalize(source))
            assertSame(storage,GameLanguageProfiles.production.require(storage.language,storage.rulesVersion,storage.normalizationVersion))
            validateStoredName(storage,source,"--$x''$y--",x,y,5,6)
            assertThrows(IllegalArgumentException::class.java) { validateStoredName(storage,source,"$x'$y",x,y,5,6) }
            assertThrows(IllegalArgumentException::class.java) { GameLanguageProfiles.production.require(storage.language,storage.rulesVersion,working.normalizationVersion) }
        }
        assertEquals(NameNormalizationResult.Success("--a--b--"),GameLanguageProfiles.legacyEnglish.normalizer.normalize("--A--B--"))
        assertEquals(NameNormalizationResult.Success("--а--б--"),GameLanguageProfiles.legacyRussian.normalizer.normalize("--А--Б--"))
    }

    @Test fun acceptedMoveRetainsUntrimmedDisplayAndOriginalRange() {
        for (profile in listOf(GameLanguageProfiles.russian,GameLanguageProfiles.english)) {
            val language=profile.language
            val source=if(language==GameLanguage.Russian) "--А’Б''" else "--A’B''"
            val start=City("1",mapOf(language to CityNames(if(language==GameLanguage.Russian) "Москва" else "Ankara")))
            val human=City("2",mapOf(language to CityNames(source)))
            val cities=listOf(start,human)
            val lookup=InMemoryPlayerCitiesLookup(cities,"separator",language,profile)
            val data=cities.associate { it.id to CityGameplayData(it.id,language,1,.8) }
            val gameplay=object:CityGameplayLookup {
                override val language=profile.language
                override val catalogVersion="separator"
                override fun find(cityId:String)=data[cityId]
            }
            val ai=InMemoryAICitiesStore(listOf(AICandidate(start,data.getValue("1"))),"separator",language,profile)
            val engine=GameEngine(lookup,gameplay,ai,RandomSource { 0.0 },profile.rulesVersion,profile)
            val started=engine.startSession(CommandHeader("start","s",0),SessionConfig(language,Difficulty.Easy,profile.rulesVersion,"separator")) as EngineResult.Applied
            val input=if(language==GameLanguage.Russian) "АʼБ" else "AʼB"
            val move=engine.submitHumanMove(CommandHeader("move","s",started.snapshot.revision),input) as EngineResult.Applied
            assertEquals(source,move.snapshot.history.moves.last().playedName)
            assertEquals(LetterRange(4,5),move.snapshot.history.moves.last().letterRange)
        }
    }
}
