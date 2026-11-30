package com.example.citygame.ui.game

import com.example.citygame.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class PortraitSizingTest {
    @Test fun activeLanguageAndBothLimitsDetermineTheLargestScale() {
        for ((language, text) in listOf(GameLanguage.Russian to "Андорра-ла-Велья",
            GameLanguage.English to "Andorra la Vella", GameLanguage.Ukrainian to "Андорра-да-Велья")) {
            assertEquals(text, language.portraitReference)
        }
        assertEquals(320, fittingContentWidth(600, 320, null) { true })
        assertEquals(410, fittingContentWidth(600, 320, 2f) { it >= 410 })
        assertEquals(410, fittingContentWidth(600, 320, 600f / 410) { it >= 410 })
        assertEquals(320, fittingContentWidth(600, 320, 1f) { true })
        assertEquals(600, fittingContentWidth(600, 700, 2f) { true })
        assertEquals(600, fittingContentWidth(600, 320, null) { false })
    }
}
