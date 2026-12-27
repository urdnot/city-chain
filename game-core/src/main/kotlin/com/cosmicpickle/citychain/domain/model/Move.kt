package com.cosmicpickle.citychain.domain.model

data class LetterRange(val startInclusive: Int, val endExclusive: Int) {
    init {
        require(startInclusive >= 0 && endExclusive > startInclusive) { "letter range must be nonempty and nonnegative" }
    }
}

/** Trusted accepted data: letter selection and gameplay validation happen outside this model. */
data class Move(
    val player: Player,
    val city: City,
    val language: GameLanguage,
    val gameLetter: Char,
    val letterRange: LetterRange,
    val points: Long = 0,
    val playedName: String = requireNotNull(city.names[language]) {
        "city must have a canonical name for $language"
    }.canonicalName,
    val usedCityHint: Boolean = false,
    val battleDoubled: Boolean = false,
) {
    val isIndependentAnswer: Boolean get() = player == Player.Human && !usedCityHint
    val cityId: String get() = city.id
    val canonicalName: String = requireNotNull(city.names[language]) {
        "city must have a canonical name for $language"
    }.canonicalName

    init {
        require(playedName == canonicalName || playedName in city.names.getValue(language).aliases) {
            "playedName must belong to city and language"
        }
        require(letterRange.endExclusive <= playedName.length) { "letter range must be within playedName" }
        require(points >= 0) { "points must not be negative" }
        require(player != Player.App || points == 0L) { "app points must be zero" }
        require(!battleDoubled || player == Player.Human && !usedCityHint && points > 0 && points % 2 == 0L)
    }
}
