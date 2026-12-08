package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.roundToInt

class MilestonesTest {
    private fun move(name: String, lon: Double?, player: Player = Player.Human, hint: Boolean = false) =
        Move(player, City(name, mapOf(GameLanguage.English to CityNames("Alias", listOf(name))),
            location = lon?.let { GeoPoint(0.0, it) }), GameLanguage.English, 'a', LetterRange(0, 1),
            playedName = name, usedCityHint = hint)

    @Test fun wholeRouteIncludesHintsAndAppButNamesDoNot() {
        val spelling = "A\u030A-𐐀 'B"
        val moves = listOf(move("Opening", 0.0, Player.App), move("Suggested", 1.0, hint = true),
            move(spelling, 2.0), move("XYZ", 2.0))
        val result = milestonesFor(moves, 1, 0, 123)
        assertEquals(4, result.chain)
        assertEquals(222, result.kilometers!!.roundToInt())
        assertEquals(LongestName(spelling, "en", spelling, 3), result.name)
        assertNull(result.score)
        assertEquals(1, result.countries)
    }

    @Test fun routeCrossesDateLineAndRoundsOnlyAtEnd() {
        fun route(vararg xs: Double?) = milestonesFor(xs.map { move("A", it) }, 1, 10, null).kilometers
        assertEquals(222.39, route(179.0, -179.0)!!, .01)
        assertEquals(0.0, route(0.0, 0.0)!!, 0.0)
        assertEquals(1, route(0.0, .004, .008)!!.roundToInt())
        assertNull(route(0.0, null, 2.0))
    }

    @Test fun strictIndependentComparisonsKeepOriginalLanguageAndPrecision() {
        val old = Milestones(9, 840000000, 3, LongestName("1", "ru", "Омск", 4), 100, 5.1)
        val next = Milestones(7, 830000000, 4, LongestName("2", "en", "Rome", 4), 50, 5.2)
        assertEquals(old.copy(fastestNanos = 830000000, countries = 4, kilometers = 5.2), old.improvedBy(next))
        assertEquals(old, old.improvedBy(Milestones()))
    }
}
