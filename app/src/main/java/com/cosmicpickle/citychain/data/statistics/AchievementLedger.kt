package com.cosmicpickle.citychain.data.statistics

import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.data.statistics.Metric.*
import com.cosmicpickle.citychain.domain.model.Difficulty

internal data class AchievementResult(
    val party: PartyAchievements,
    val cities: AchievementCities,
    val remainingLives: Int?,
)

/** All writes here belong to the same transaction as the processed session ID. */
internal object AchievementLedger {
    private const val PREFIX = "achievement_v1_"
    private const val LOCAL = PREFIX + "local_"
    private val currentWins = longPreferencesKey(PREFIX + "easy_streak")

    fun owns(key: Preferences.Key<*>) = key.name.startsWith(PREFIX)

    fun merge(prefs: MutablePreferences, previous: Map<String, AchievementProgress>,
              result: AchievementResult, session: ModeSessionResult, reward: SessionReward): Map<String, AchievementProgress> {
        val party = result.party
        val cities = result.cities
        val mode = session.mode
        val won = reward.outcome == SessionOutcome.Victory
        val values = mutableMapOf<Metric, Long>()
        fun record(metric: Metric, amount: Long) {
            if (metric.mode != null && metric.mode != mode) return
            values[metric] = maxOf(values[metric] ?: 0L, amount.coerceAtMost(metricLimits.getValue(metric)))
        }
        fun add(metric: Metric, amount: Long = 1) = record(metric, (values[metric] ?: 0L) + amount)

        // Recreate each shared value from the highest tier reached, including other modes.
        for (def in achievementCatalog) {
            val old = previous[def.id] ?: continue
            values[def.metric] = maxOf(values[def.metric] ?: 0L, old.amount)
        }
        add(Cities, cities.count)
        cities.records().forEach(::record)
        party.best.forEach { (key, best) -> record(key, best.toLong()) }
        if (won) {
            add(Wins)
            add(when (mode) {
                Difficulty.Easy -> EasyWins
                Difficulty.Medium -> SurvivalWins
                Difficulty.Hard -> BattleWins
            })
            record(Modes, listOf(EasyWins, SurvivalWins, BattleWins).count { (values[it] ?: 0) > 0 }.toLong())
            if (!party.assisted) add(UnaidedWin)
            if (party.paid && reward.score >= AchievementLimits.PAID_WIN_SCORE) record(PaidWin, 1)
            if (session.noLifeLost) add(Flawless)
            if (result.remainingLives == 1) record(LastLife, 1)
        }
        if (mode == Difficulty.Easy) {
            val streak = if (won) ((prefs[currentWins] ?: 0L) + 1).coerceAtMost(metricLimits.getValue(WinningStreak)) else 0
            prefs[currentWins] = streak
            record(WinningStreak, streak)
            record(Peak, party.peak)
            if (party.answeredChanges >= AchievementLimits.ANSWERED_CHANGES) record(Changed, 1)
        }
        if (mode == Difficulty.Hard) {
            val shields = mapOf(EndingShield to session.endingShields, LengthShield to session.lengthShields,
                CountryShield to session.countryShields)
            shields.forEach(::add)
            if (won) record(ShieldTypes, shields.values.count { it > 0 }.toLong())
            add(Shields, shields.values.sum())
        }

        fun union(metric: Metric, keyName: String, additions: Set<String>) {
            val limit = metricLimits.getValue(metric).toInt()
            if (additions.isEmpty() || (values[metric] ?: 0) >= limit) return
            val key = stringSetPreferencesKey(keyName)
            val ids = prefs[key].orEmpty().toMutableSet()
            for (id in additions) {
                ids.add(id)
                if (ids.size >= limit) break
            }
            record(metric, ids.size.toLong())
            when {
                ids.size < limit -> prefs[key] = ids
                metric == LocalCities -> prefs.asMap().keys.filter { it.name.startsWith(LOCAL) }.forEach { prefs.remove(it) }
                else -> prefs.remove(key)
            }
        }
        union(Countries, PREFIX + "countries", cities.byCountry.keys)
        union(UniqueCapitals, PREFIX + "capitals", cities.capitals)
        cities.byCountry.forEach { (code, ids) -> union(LocalCities, LOCAL + code, ids) }

        return buildMap {
            for (def in achievementCatalog) {
                if (def.metric == Level) continue // Always derived from the same XP as the header.
                val amount = values[def.metric] ?: continue
                val goal = def.goal ?: 1L
                val earned = previous[def.id]?.earned == true || amount >= goal
                if (amount > 0 || earned) put(def.id, AchievementProgress(if (earned) goal else amount, earned))
            }
        }
    }
}
