package com.cosmicpickle.citychain.ui.game

import com.cosmicpickle.citychain.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class PortraitSizingTest {
    @Test fun widerLineLimitsScaleAndOldCombinedWidthDoesNotCapGrowth() {
        for ((city, caption) in listOf(320 to 200, 200 to 320, 320 to 320)) {
            val full = referenceWidth(city, caption)
            assertEquals(320, full)
            val saved = 600f / 400
            assertEquals(full, fittingContentWidth(600, full, saved) { it >= city && it >= caption })
            assertEquals(full + 1, fittingContentWidth(600, full, saved) { it > full })
        }
    }

    @Test fun fullReferenceInvalidatesBareNameScaleAndStillRespectsHeight() {
        assertEquals("20K", compactPopulation(AndorraPopulation))
        val full = referenceWidth(320, 356)
        assertEquals(full, fittingContentWidth(600, full, 2f) { it >= full })
        assertEquals(410, fittingContentWidth(600, full, 2f) { it >= 410 })
        assertEquals(320, fittingContentWidth(320, full, 2f) { false })
    }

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
