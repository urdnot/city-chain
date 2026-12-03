package com.example.citygame.ui.game

import com.example.citygame.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class PortraitSizingTest {
    @Test fun widerPopulationRechecksPreviouslyAcceptedScale() {
        val oldMarks = HistoryMarks(status = 16, number = 19, people = 9, gap = 4)
        val newMarks = oldMarks.copy(number = 28, people = 13)
        fun reference(marks: HistoryMarks) = marks.prefix + 300 + marks.suffix
        val width = 600
        val saved = width.toFloat() / reference(oldMarks)
        val updated = fittingContentWidth(width, reference(newMarks), saved) { it >= reference(newMarks) }
        assertEquals(reference(newMarks), updated)
        assertTrue(width.toFloat() / updated < saved)
    }

    @Test fun fullReferenceInvalidatesBareNameScaleAndStillRespectsHeight() {
        assertEquals("20K", compactPopulation(AndorraPopulation))
        val marks = HistoryMarks(status = 16, number = 19, people = 9, gap = 4)
        val full = marks.prefix + 300 + marks.suffix
        assertEquals(356, full)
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
