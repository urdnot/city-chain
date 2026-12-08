package com.cosmicpickle.citychain.testing

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*

/** TEST ONLY: artificial q/x/z alphabet, deliberately not English rules. */
fun syntheticCatalogProfile(): GameLanguageProfile {
    val normalize=CityNameNormalizer { text ->
        if(text.isNotEmpty() && text.all { it.lowercaseChar() in "qxz" }) NameNormalizationResult.Success(
            if (text.lowercase(java.util.Locale.ROOT) == "qzzq") "москва" else text.lowercase(java.util.Locale.ROOT))
        else NameNormalizationResult.InvalidName(NameIssue.NoGameLetters)
    }
    val rules=object:CityLetterRules {
        private fun symbol(text:String,last:Boolean):CitySymbolResult {
            val normalized=normalize.normalize(text)
            if(normalized is NameNormalizationResult.InvalidName) return CitySymbolResult.InvalidName(normalized.issue)
            val i=if(last) text.lastIndex else 0
            return CitySymbolResult.Found(text[i].lowercaseChar(),LetterRange(i,i+1))
        }
        override fun firstSymbol(displayName:String)=symbol(displayName,false)
        override fun lastSymbol(displayName:String)=symbol(displayName,true)
    }
    return GameLanguageProfile(GameLanguage.English,"catalog-synthetic-qxz-1","catalog-synthetic-key-1",normalize,rules)
}

fun syntheticCatalogProfiles()=GameLanguageRegistry(listOf(GameLanguageProfiles.russian,syntheticCatalogProfile(),GameLanguageProfiles.ukrainian))
