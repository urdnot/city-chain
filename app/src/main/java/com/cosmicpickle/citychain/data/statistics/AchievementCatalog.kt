package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.AchievementKind.*
import com.cosmicpickle.citychain.data.statistics.Metric.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameAction

internal enum class StartingReward(val action: GameAction?) {
    Life(null),
    Skip(GameAction.Skip),
    TextHint(GameAction.TextHint),
    ChangeLetter(GameAction.ChangeLetter),
    Joker(GameAction.Joker),
}

internal enum class AchievementKind { Binary, Cumulative, Record }

internal enum class Metric(val mode: Difficulty? = null) {
    Cities,
    Wins,
    Modes,
    Level,
    Continents,
    Countries,
    DifferentCountries,
    SameCountry,
    Capitals,
    UniqueCapitals,
    Metros,
    Small,
    LocalCities,
    Alphabet,
    SameEnding,
    LongNames,
    ShortNames,
    Growing,
    Loops,
    EasyWins(Difficulty.Easy),
    UnaidedWin(Difficulty.Easy),
    Unaided(Difficulty.Easy),
    Peak(Difficulty.Easy),
    Changed(Difficulty.Easy),
    PaidWin(Difficulty.Easy),
    WinningStreak(Difficulty.Easy),
    SurvivalWins(Difficulty.Medium),
    Flawless(Difficulty.Medium),
    LastLife(Difficulty.Medium),
    Fast(Difficulty.Medium),
    Unbroken(Difficulty.Medium),
    Endurance(Difficulty.Medium),
    BattleWins(Difficulty.Hard),
    Hits(Difficulty.Hard),
    EndingShield(Difficulty.Hard),
    LengthShield(Difficulty.Hard),
    CountryShield(Difficulty.Hard),
    ShieldTypes(Difficulty.Hard),
    Shields(Difficulty.Hard),
}

internal object AchievementLimits {
    const val CITIES_PER_CONTINENT = 3
    const val ANSWERED_CHANGES = 3
    const val PAID_WIN_SCORE = 15_000L
    const val SMALL_BELOW = 10_000L
    const val METRO_FROM = 1_000_000L
    const val LONG_FROM = 10
    const val SHORT_THROUGH = 4
    const val FAST_BELOW_SECONDS = 5
}

internal data class AchievementDefinition(
    val number: Int,
    val id: String,
    val kind: AchievementKind,
    val metric: Metric,
    val goal: Long?,
    val icon: Int,
    val title: Int,
    val description: Int,
    val reward: StartingReward? = null,
) {
    init {
        require((kind == Binary) == (goal == null))
        require(goal == null || goal > 0)
    }

    fun arguments(): List<Long> = when (metric) {
        Modes, ShieldTypes -> emptyList()
        Continents -> listOf(requireNotNull(goal), AchievementLimits.CITIES_PER_CONTINENT.toLong())
        Changed -> listOf(AchievementLimits.ANSWERED_CHANGES.toLong())
        PaidWin -> listOf(AchievementLimits.PAID_WIN_SCORE)
        Small -> listOf(requireNotNull(goal), AchievementLimits.SMALL_BELOW)
        LongNames -> listOf(requireNotNull(goal), AchievementLimits.LONG_FROM.toLong())
        ShortNames -> listOf(requireNotNull(goal), AchievementLimits.SHORT_THROUGH.toLong())
        Fast -> listOf(requireNotNull(goal), AchievementLimits.FAST_BELOW_SECONDS.toLong())
        else -> listOfNotNull(goal)
    }

}

// IDs are persisted. Catalog order breaks ties on the progress page and orders awards in session results.
internal val achievementCatalog = listOf(
    AchievementDefinition(1, "first_step", Binary, Cities, null,
        R.drawable.ic_achievement_first_step, R.string.ach_first_step, R.string.ach_first_step_rule),
    AchievementDefinition(2, "wins_10", Cumulative, Wins, 50,
        R.drawable.ic_achievement_wins_10, R.string.ach_wins_10, R.string.ach_wins_10_rule),
    AchievementDefinition(3, "wins_100", Cumulative, Wins, 100,
        R.drawable.ic_achievement_wins_100, R.string.ach_wins_100, R.string.ach_wins_100_rule),
    AchievementDefinition(4, "cities_1000", Cumulative, Cities, 1000,
        R.drawable.ic_achievement_cities_1000, R.string.ach_cities_1000, R.string.ach_cities_1000_rule),
    AchievementDefinition(5, "all_modes", Cumulative, Modes, 3,
        R.drawable.ic_achievement_all_modes, R.string.ach_all_modes, R.string.ach_all_modes_rule),
    AchievementDefinition(6, "level_10", Cumulative, Level, 10,
        R.drawable.ic_achievement_level_10, R.string.ach_level_10, R.string.ach_level_10_rule,
        StartingReward.TextHint),
    AchievementDefinition(7, "level_50", Cumulative, Level, 50,
        R.drawable.ic_achievement_level_50, R.string.ach_level_50, R.string.ach_level_50_rule,
        StartingReward.Joker),
    AchievementDefinition(8, "level_100", Cumulative, Level, 100,
        R.drawable.ic_achievement_level_100, R.string.ach_level_100, R.string.ach_level_100_rule),
    AchievementDefinition(9, "around_the_world", Record, Continents, 5,
        R.drawable.ic_achievement_around_the_world, R.string.ach_around_the_world, R.string.ach_around_the_world_rule),
    AchievementDefinition(10, "no_borders", Cumulative, Countries, 50,
        R.drawable.ic_achievement_no_borders, R.string.ach_no_borders, R.string.ach_no_borders_rule,
        StartingReward.Skip),
    AchievementDefinition(11, "international_route", Record, DifferentCountries, 10,
        R.drawable.ic_achievement_international_route, R.string.ach_international_route, R.string.ach_international_route_rule),
    AchievementDefinition(12, "country_expert", Record, SameCountry, 10,
        R.drawable.ic_achievement_country_expert, R.string.ach_country_expert, R.string.ach_country_expert_rule),
    AchievementDefinition(13, "world_capitals", Record, Capitals, 25,
        R.drawable.ic_achievement_world_capitals, R.string.ach_world_capitals, R.string.ach_world_capitals_rule),
    AchievementDefinition(14, "diplomat", Cumulative, UniqueCapitals, 100,
        R.drawable.ic_achievement_diplomat, R.string.ach_diplomat, R.string.ach_diplomat_rule),
    AchievementDefinition(15, "among_giants", Record, Metros, 30,
        R.drawable.ic_achievement_among_giants, R.string.ach_among_giants, R.string.ach_among_giants_rule),
    AchievementDefinition(16, "master_of_metropolises", Record, Metros, 50,
        R.drawable.ic_achievement_master_of_metropolises, R.string.ach_master_of_metropolises, R.string.ach_master_of_metropolises_rule),
    AchievementDefinition(17, "small_towns", Record, Small, 20,
        R.drawable.ic_achievement_small_towns, R.string.ach_small_towns, R.string.ach_small_towns_rule),
    AchievementDefinition(18, "pathfinder", Cumulative, LocalCities, 100,
        R.drawable.ic_achievement_pathfinder, R.string.ach_pathfinder, R.string.ach_pathfinder_rule),
    AchievementDefinition(19, "local_expert", Cumulative, LocalCities, 200,
        R.drawable.ic_achievement_local_expert, R.string.ach_local_expert, R.string.ach_local_expert_rule),
    AchievementDefinition(20, "alphabet_master", Record, Alphabet, 15,
        R.drawable.ic_achievement_alphabet_master, R.string.ach_alphabet_master, R.string.ach_alphabet_master_rule),
    AchievementDefinition(21, "letter_loyalty", Record, SameEnding, 5,
        R.drawable.ic_achievement_letter_loyalty, R.string.ach_letter_loyalty, R.string.ach_letter_loyalty_rule),
    AchievementDefinition(22, "long_story", Record, LongNames, 10,
        R.drawable.ic_achievement_long_story, R.string.ach_long_story, R.string.ach_long_story_rule),
    AchievementDefinition(23, "brevity", Record, ShortNames, 15,
        R.drawable.ic_achievement_brevity, R.string.ach_brevity, R.string.ach_brevity_rule),
    AchievementDefinition(24, "increasing_length", Record, Growing, 5,
        R.drawable.ic_achievement_increasing_length, R.string.ach_increasing_length, R.string.ach_increasing_length_rule),
    AchievementDefinition(25, "full_circle", Record, Loops, 3,
        R.drawable.ic_achievement_full_circle, R.string.ach_full_circle, R.string.ach_full_circle_rule),
    AchievementDefinition(26, "easy_first_summit", Binary, EasyWins, null,
        R.drawable.ic_achievement_easy_first_summit, R.string.ach_easy_first_summit, R.string.ach_easy_first_summit_rule),
    AchievementDefinition(27, "easy_wins_10", Cumulative, EasyWins, 30,
        R.drawable.ic_achievement_easy_wins_10, R.string.ach_easy_wins_10, R.string.ach_easy_wins_10_rule),
    AchievementDefinition(28, "easy_on_my_own", Cumulative, UnaidedWin, 10,
        R.drawable.ic_achievement_easy_on_my_own, R.string.ach_easy_on_my_own, R.string.ach_easy_on_my_own_rule),
    AchievementDefinition(29, "easy_walking_encyclopedia", Record, Unaided, 60,
        R.drawable.ic_achievement_easy_walking_encyclopedia, R.string.ach_easy_walking_encyclopedia, R.string.ach_easy_walking_encyclopedia_rule),
    AchievementDefinition(30, "easy_high_bar", Record, Peak, 25000,
        R.drawable.ic_achievement_easy_high_bar, R.string.ach_easy_high_bar, R.string.ach_easy_high_bar_rule),
    AchievementDefinition(31, "easy_change_of_course", Binary, Changed, null,
        R.drawable.ic_achievement_easy_change_of_course, R.string.ach_easy_change_of_course, R.string.ach_easy_change_of_course_rule,
        StartingReward.ChangeLetter),
    AchievementDefinition(32, "easy_second_chance", Binary, PaidWin, null,
        R.drawable.ic_achievement_easy_second_chance, R.string.ach_easy_second_chance, R.string.ach_easy_second_chance_rule),
    AchievementDefinition(33, "easy_winning_streak", Record, WinningStreak, 5,
        R.drawable.ic_achievement_easy_winning_streak, R.string.ach_easy_winning_streak, R.string.ach_easy_winning_streak_rule),
    AchievementDefinition(34, "survival_survivor", Binary, SurvivalWins, null,
        R.drawable.ic_achievement_survival_survivor, R.string.ach_survival_survivor, R.string.ach_survival_survivor_rule),
    AchievementDefinition(35, "survival_wins_10", Cumulative, SurvivalWins, 30,
        R.drawable.ic_achievement_survival_wins_10, R.string.ach_survival_wins_10, R.string.ach_survival_wins_10_rule,
        StartingReward.Life),
    AchievementDefinition(36, "survival_flawless", Cumulative, Flawless, 15,
        R.drawable.ic_achievement_survival_flawless, R.string.ach_survival_flawless, R.string.ach_survival_flawless_rule),
    AchievementDefinition(37, "survival_last_chance", Binary, LastLife, null,
        R.drawable.ic_achievement_survival_last_chance, R.string.ach_survival_last_chance, R.string.ach_survival_last_chance_rule),
    AchievementDefinition(38, "survival_faster_than_lightning", Record, Fast, 10,
        R.drawable.ic_achievement_survival_faster_than_lightning, R.string.ach_survival_faster_than_lightning, R.string.ach_survival_faster_than_lightning_rule),
    AchievementDefinition(39, "survival_nerves_of_steel", Record, Unbroken, 60,
        R.drawable.ic_achievement_survival_nerves_of_steel, R.string.ach_survival_nerves_of_steel, R.string.ach_survival_nerves_of_steel_rule),
    AchievementDefinition(40, "survival_iron_endurance", Record, Endurance, 50,
        R.drawable.ic_achievement_survival_iron_endurance, R.string.ach_survival_iron_endurance, R.string.ach_survival_iron_endurance_rule),
    AchievementDefinition(41, "survival_marathon_runner", Record, Endurance, 150,
        R.drawable.ic_achievement_survival_marathon_runner, R.string.ach_survival_marathon_runner, R.string.ach_survival_marathon_runner_rule),
    AchievementDefinition(42, "survival_titan_of_endurance", Record, Endurance, 300,
        R.drawable.ic_achievement_survival_titan_of_endurance, R.string.ach_survival_titan_of_endurance, R.string.ach_survival_titan_of_endurance_rule),
    AchievementDefinition(43, "survival_immortal", Record, Endurance, 1000,
        R.drawable.ic_achievement_survival_immortal, R.string.ach_survival_immortal, R.string.ach_survival_immortal_rule),
    AchievementDefinition(44, "battle_first_battle", Binary, BattleWins, null,
        R.drawable.ic_achievement_battle_first_battle, R.string.ach_battle_first_battle, R.string.ach_battle_first_battle_rule),
    AchievementDefinition(45, "battle_wins_10", Cumulative, BattleWins, 10,
        R.drawable.ic_achievement_battle_wins_10, R.string.ach_battle_wins_10, R.string.ach_battle_wins_10_rule,
        StartingReward.Life),
    AchievementDefinition(46, "battle_wins_50", Cumulative, BattleWins, 50,
        R.drawable.ic_achievement_battle_wins_50, R.string.ach_battle_wins_50, R.string.ach_battle_wins_50_rule),
    AchievementDefinition(47, "battle_wins_100", Cumulative, BattleWins, 100,
        R.drawable.ic_achievement_battle_wins_100, R.string.ach_battle_wins_100, R.string.ach_battle_wins_100_rule),
    AchievementDefinition(48, "battle_hit_streak_3", Record, Hits, 3,
        R.drawable.ic_achievement_battle_hit_streak_3, R.string.ach_battle_hit_streak_3, R.string.ach_battle_hit_streak_3_rule),
    AchievementDefinition(49, "battle_hit_streak_6", Record, Hits, 15,
        R.drawable.ic_achievement_battle_hit_streak_6, R.string.ach_battle_hit_streak_6, R.string.ach_battle_hit_streak_6_rule),
    AchievementDefinition(50, "battle_hit_streak_50", Record, Hits, 50,
        R.drawable.ic_achievement_battle_hit_streak_50, R.string.ach_battle_hit_streak_50, R.string.ach_battle_hit_streak_50_rule),
    AchievementDefinition(51, "battle_shield_ending", Cumulative, EndingShield, 20,
        R.drawable.ic_achievement_battle_shield_ending, R.string.ach_battle_shield_ending, R.string.ach_battle_shield_ending_rule),
    AchievementDefinition(52, "battle_shield_length", Cumulative, LengthShield, 20,
        R.drawable.ic_achievement_battle_shield_length, R.string.ach_battle_shield_length, R.string.ach_battle_shield_length_rule),
    AchievementDefinition(53, "battle_shield_country", Cumulative, CountryShield, 20,
        R.drawable.ic_achievement_battle_shield_country, R.string.ach_battle_shield_country, R.string.ach_battle_shield_country_rule),
    AchievementDefinition(54, "battle_shield_all_types", Record, ShieldTypes, 3,
        R.drawable.ic_achievement_battle_shield_all_types, R.string.ach_battle_shield_all_types, R.string.ach_battle_shield_all_types_rule),
    AchievementDefinition(55, "battle_shields_20", Cumulative, Shields, 75,
        R.drawable.ic_achievement_battle_shields_20, R.string.ach_battle_shields_20, R.string.ach_battle_shields_20_rule),
    AchievementDefinition(56, "battle_shields_50", Cumulative, Shields, 200,
        R.drawable.ic_achievement_battle_shields_50, R.string.ach_battle_shields_50, R.string.ach_battle_shields_50_rule),
    AchievementDefinition(57, "battle_shields_1000", Cumulative, Shields, 1000,
        R.drawable.ic_achievement_battle_shields_1000, R.string.ach_battle_shields_1000, R.string.ach_battle_shields_1000_rule),
)

internal val metricLimits = achievementCatalog.groupBy { it.metric }
    .mapValues { (_, entries) -> entries.maxOf { it.goal ?: 1L } }
