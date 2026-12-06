package com.example.citygame.ui.scores

import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.ui.theme.citiesSemanticColors
import org.junit.Assert.*
import org.junit.Test

class CountryScaleTest {
    @Test fun logarithmicScaleIsFixedAndSaturates() {
        assertEquals(0f, CountryScale.intensity(0), 0f)
        assertEquals(.15019f, CountryScale.intensity(1), .0001f)
        assertEquals(.51957f, CountryScale.intensity(10), .0001f)
        for (n in 1L..100L) assertTrue(CountryScale.intensity(n) > CountryScale.intensity(n - 1))
        assertEquals(1f, CountryScale.intensity(Long.MAX_VALUE), 0f)
        for (mode in AppThemeMode.entries) {
            val palette = citiesSemanticColors(mode).countries
            assertEquals(palette.neutral, CountryScale.color(0, palette))
            assertEquals(6, CountryScale.marks.map { CountryScale.color(it, palette) }.distinct().size)
            assertEquals(CountryScale.color(100, palette), CountryScale.color(101, palette))
        }
    }
}
