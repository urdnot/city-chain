package com.cosmicpickle.citychain.ui.scores

import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.theme.citiesSemanticColors
import org.junit.Assert.*
import org.junit.Test

class CountryScaleTest {
    private fun scale(max: Long) = CountryScale(mapOf("US" to max))

    @Test fun relativeIntensityUsesAllCodesAndTracksTheLeader() {
        assertEquals(0f, CountryScale(emptyMap()).intensity(0), 0f)
        val a = CountryScale(mapOf("US" to 100L, "unmapped" to 400L))
        assertEquals(.5f, a.intensity(100), 0f)
        assertEquals(.75f, a.intensity(225), 0f)
        assertEquals(1f, a.intensity(400), 0f)
        assertEquals(.5f, scale(4000).intensity(1000), 0f)
        assertEquals(.25f, scale(1600).intensity(100), 0f)
        assertTrue(a.intensity(101) > a.intensity(100))
    }

    @Test fun mapAndGradientShareEachTheme() {
        val a = scale(400)
        for (mode in AppThemeMode.entries) {
            val p = citiesSemanticColors(mode).countries
            assertEquals(p.neutral, scale(0).color(0, p))
            assertEquals(p.neutral, a.color(0, p))
            assertEquals(p.low, a.colorAt(0f, p))
            assertEquals(p.high, a.color(400, p))
            assertEquals(a.colorAt(.5f, p), a.color(100, p))
            assertEquals(a.color(100, p), scale(4000).color(1000, p))
        }
    }

    @Test fun labelsKeepTheirPositionsAndExactMaximum() {
        fun labels(n: Long) = scale(n).marks.map { it.count }
        assertTrue(labels(0).isEmpty())
        assertEquals(listOf(1L), labels(1))
        assertEquals(1f, scale(1).marks.single().position, 0f)
        assertEquals(listOf(1L, 2L), labels(2))
        assertEquals(listOf(1L, 4L, 9L, 16L), labels(16))
        assertEquals(listOf(0f, .5f, .75f, 1f), scale(16).marks.map { it.position })
        assertEquals(listOf(1L, 2L, 6L, 14L, 24L), labels(24))
        assertEquals(listOf(1L, 31L, 125L, 281L, 500L), labels(500))
        assertEquals(listOf(1L, 1L shl 59, 1L shl 61, 5_188_146_770_730_811_391L, Long.MAX_VALUE), labels(Long.MAX_VALUE))
        for (n in 1L..500L) {
            val marks = labels(n)
            assertEquals(n, marks.last())
            assertTrue(marks.size <= 5 && marks.all { it > 0 })
            assertEquals(marks.distinct().sorted(), marks)
        }
    }
}
