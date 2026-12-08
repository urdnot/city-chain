package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CatalogRefactoringRegressionTest {
    @Test fun deterministicCurrentLanguageObservations() {
        val observations=mutableListOf<String>()
        val work=mutableListOf<String>()
        val samples=listOf(GameLanguageProfiles.russian to listOf("Москва","Астрахань","А'Бвгд"),
            GameLanguageProfiles.english to listOf("London","Ankara","A'Bcde"),
            GameLanguageProfiles.ukrainian to listOf("Київ","Чернівці","Ґадяч"))
        for((base,names) in samples) {
            var calls=0
            val profile=base.copy(normalizer=CityNameNormalizer { calls++;base.normalizer.normalize(it) })
            val cities=names.mapIndexed { i,name -> City("${i+1}",mapOf(base.language to CityNames(name,if(i==2) listOf(name.replace("'","’")) else emptyList()))) }
            val lookup=InMemoryPlayerCitiesLookup(cities,"refactoring",base.language,profile)
            work.add("${base.language.code}\tnormalize_calls=$calls")
            for(name in names) {
                val key=(base.normalizer.normalize(name) as NameNormalizationResult.Success).key
                for((kind,matches) in listOf("exact" to lookup.findExact(key),"fuzzy" to lookup.findSimilar(key.dropLast(1),2))) {
                    assertTrue(matches.isNotEmpty())
                    observations.add("${base.language.code}\t$key\t$kind\t"+matches.joinToString(";") { match ->
                        val n=match.name
                        "${n.cityId}|${n.playedName}|${n.normalizedKey}|${n.canonicalKey}|${n.firstSymbol}|${n.lastSymbol}|${match.distance}"
                    })
                }
            }
        }
        File("build/refactoring-observations.tsv").apply { parentFile.mkdirs();writeText(observations.joinToString("\n")+"\n") }
        File("build/refactoring-work.tsv").writeText(work.joinToString("\n")+"\n")
    }
}
