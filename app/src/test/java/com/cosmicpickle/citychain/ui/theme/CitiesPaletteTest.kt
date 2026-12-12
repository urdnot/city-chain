package com.cosmicpickle.citychain.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class CitiesPaletteTest {
    @Test fun scoreAndBoosterShareTheOpaqueTrackColor() {
        for ((mode, expected) in mapOf(
            AppThemeMode.Light to Color(0xFFCECECE),
            AppThemeMode.Dark to Color(0xFF484747),
            AppThemeMode.Notebook to Color(0xFFBEDAF4),
        )) {
            assertEquals(expected, citiesColors(mode).scoreTrackColor(mode))
        }
    }

    @Test fun notebookLetterIsIndependentOfErrorsAndScoring() {
        val orange = Color(0xFFAD4700)
        for (mode in AppThemeMode.entries) {
            val colors = citiesSemanticColors(mode)
            val notebook = mode == AppThemeMode.Notebook
            assertEquals(if (notebook) orange else CitiesRed, colors.historyLetter)
            assertEquals(if (notebook) orange else null, colors.captionLetter)
            assertEquals(CitiesRed, citiesColors(mode).error)
            assertEquals(Color(0xFFFFD54F), colors.scoreGain)
            assertEquals(if (mode == AppThemeMode.Dark) Color(0xFFFF8A80) else CitiesRed, colors.hintPenalty)
        }
    }

    @Test fun neutralRolesMatchApprovedPalettes() {
        val light = citiesColors(AppThemeMode.Light)
        val dark = citiesColors(AppThemeMode.Dark)
        assertEquals(Color(0xFFECECEC), light.surface); assertEquals(Color(0xFF262626), dark.surface)
        assertEquals(Color(0xFF434343), light.primary)
        assertEquals(Color(0xFFE2DFDA), dark.primary)
        assertEquals(light.surface, light.onPrimary)
        assertEquals(dark.surface, dark.onPrimary)
        assertEquals(Color(0xFF646464), light.onSurfaceVariant)
        assertEquals(Color(0xFFB1ADA7), dark.onSurfaceVariant)
        assertEquals(light.error, dark.error); assertEquals(CitiesRed, dark.error)
        for (colors in listOf(light, dark)) {
            assertEquals(colors.surface, colors.surfaceContainer)
            assertEquals(colors.surface, colors.surfaceContainerHigh)
            assertEquals(Color.Transparent, colors.surfaceTint)
        }
    }

    @Test fun dividerUsesNotebookInkAndPreservesNeutralGradients() {
        fun check(mode: AppThemeMode, edge: Color, center: Color) {
            assertEquals(listOf(edge, center, edge), citiesColors(mode).citiesDivider(mode))
        }
        check(AppThemeMode.Light, Color(0xFFECECEC), Color(0xFFCECECE))
        check(AppThemeMode.Dark, Color(0xFF262626), Color(0xFF484747))
        check(AppThemeMode.Notebook, Color(0xFF86B9E6), citiesColors(AppThemeMode.Notebook).onSurface)
    }

    @Test fun activeNeutralTextMeetsContrastAndRedExceptionIsExplicit() {
        fun luminance(c: Color): Double {
            fun linear(v: Float) = if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
            return .2126 * linear(c.red) + .7152 * linear(c.green) + .0722 * linear(c.blue)
        }
        fun contrast(a: Color, b: Color): Double {
            val x = luminance(a); val y = luminance(b)
            return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
        }
        for (mode in AppThemeMode.entries) {
            val c = citiesColors(mode)
            assertTrue(contrast(c.onSurface, c.surface) >= 4.5)
            assertTrue(contrast(c.onSurfaceVariant, c.surface) >= 4.5)
            assertTrue(contrast(c.onPrimary, c.primary) >= 4.5)
        }
        assertTrue(contrast(CitiesRed, citiesColors(AppThemeMode.Dark).surface) < 4.5)
        val paper = citiesColors(AppThemeMode.Notebook).surface
        val letter = citiesSemanticColors(AppThemeMode.Notebook).historyLetter
        assertTrue(contrast(letter, paper) >= 4.5)
        assertTrue(contrast(letter.copy(alpha = .9f).compositeOver(paper), paper) >= 4.5)
    }
}
