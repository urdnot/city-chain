package com.cosmicpickle.citychain.domain.model

/** Small fictional metadata for contract tests; not a geographic data source. */
internal object TestCities {
    val language = GameLanguage.Russian
    val config = SessionConfig(language, Difficulty.Medium, "test-rules-1", "test-catalog-1")

    fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(
        id, mapOf(language to CityNames(name, aliases)), "XX", "test-region", 10_000, GeoPoint(50.0, 30.0),
    )

    val moscow = city("moscow", "Москва")
    val athens = city("athens", "Афины")
    val newYork = city("new-york", "Нью-Йорк")
    val tver = city("tver", "Тверь")
    val syntheticYo = city("synthetic-yo", "Аё")
    val homonymA = City("same-a", mapOf(language to CityNames("Одинаково", listOf("Другое имя"))), "XA", "north")
    val homonymB = City("same-b", mapOf(language to CityNames("Одинаково")), "XB", "south")

    fun appMoscow() = Move(Player.App, moscow, language, 'а', LetterRange(5, 6))
    fun humanAthens(points: Long = 12) = Move(Player.Human, athens, language, 'н', LetterRange(3, 4), points)
    fun appNewYork() = Move(Player.App, newYork, language, 'к', LetterRange(7, 8))
}
