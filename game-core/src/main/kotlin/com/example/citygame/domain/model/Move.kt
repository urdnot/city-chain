package com.example.citygame.domain.model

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
) {
    val cityId: String get() = city.id
    val canonicalName: String = requireNotNull(city.names[language]) {
        "city must have a canonical name for $language"
    }.canonicalName

    init {
        require(letterRange.endExclusive <= canonicalName.length) { "letter range must be within canonicalName" }
        require(points >= 0) { "points must not be negative" }
        require(player != Player.App || points == 0L) { "app points must be zero" }
    }
}
