package com.cosmicpickle.citychain.ui.about

import android.content.res.AssetManager
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AboutDocumentLoader(private val readText: (String) -> String) {
    constructor(assets: AssetManager) : this({ path ->
        assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    })

    suspend fun load(language: GameLanguage): AboutDocument = withContext(Dispatchers.IO) {
        val name = when (language) {
            GameLanguage.Russian -> "about-ru.md"
            GameLanguage.English -> "about-en.md"
            GameLanguage.Ukrainian -> "about-uk.md"
            GameLanguage.Spanish -> error("No About document for ${language.code}")
        }
        parseAboutMarkdown(readText("about/$name"))
    }
}
