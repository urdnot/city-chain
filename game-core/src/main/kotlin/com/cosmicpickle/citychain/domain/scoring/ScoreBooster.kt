package com.cosmicpickle.citychain.domain.scoring

import kotlin.math.exp

private const val UNITS = 1000L
private const val NANOS_PER_MS = 1_000_000L

class BoosterRules(
    val bonus: Int = 70,
    val hintPenalty: Int = 50,
    capacities: IntArray = intArrayOf(50, 70, 98, 137, 192, 269, 376, 527, 738),
    decayRates: IntArray = intArrayOf(2, 3, 4, 5, 8, 11, 15, 21, 30),
    val transitionMs: Int = 200,
) {
    val maximum = capacities.size
    private val rates = decayRates.copyOf()
    private val thresholds = IntArray(maximum + 1)
    val cap get() = thresholds.last()
    val survivalReserve get() = thresholds[1]
    val survivalDecay get() = rates[0]

    init {
        require(bonus >= 0 && hintPenalty >= 0 && transitionMs >= 0)
        require(maximum == 9 && rates.size == maximum) { "Expected nine capacity/rate pairs" }
        for (i in capacities.indices) {
            require(capacities[i] > 0 && rates[i] > 0)
            require(capacities[i] <= Int.MAX_VALUE - thresholds[i])
            thresholds[i + 1] = thresholds[i] + capacities[i]
        }
    }

    fun level(score: Int): Int {
        for (i in maximum - 1 downTo 1) if (score >= thresholds[i]) return i + 1
        return 1
    }

    fun visualLevel(value: Double) = level(value.toInt())

    fun fraction(value: Double): Float {
        val i = visualLevel(value) - 1
        return ((value - thresholds[i]) / (thresholds[i + 1] - thresholds[i])).coerceIn(0.0, 1.0).toFloat()
    }

    // Store score * 1000 - unpaid loss. One active millisecond costs exactly
    // rate units. At a boundary the lower band supplies the next millisecond.
    internal fun drain(initial: Long, elapsedMs: Long): Long {
        var units = initial
        var remaining = elapsedMs
        for (i in rates.indices.reversed()) {
            if (remaining == 0L || units <= 0L) break
            val distance = units - thresholds[i] * UNITS
            if (distance <= 0L) continue
            val rate = rates[i]
            val step = minOf(remaining, (distance + rate - 1) / rate)
            units -= step * rate
            remaining -= step
        }
        return units.coerceAtLeast(0L)
    }

    internal fun millisecondsToEmpty(initial: Long): Long {
        var units = initial
        var elapsed = 0L
        for (i in rates.indices.reversed()) {
            val distance = units - thresholds[i] * UNITS
            if (distance <= 0L) continue
            val step = (distance + rates[i] - 1) / rates[i]
            elapsed += step
            units -= step * rates[i]
        }
        return elapsed
    }
}

/** Immutable session snapshot. Reading it never consumes time or depends on frame delivery. */
class ScoreBooster private constructor(
    val rules: BoosterRules,
    private val units: Long,
    private val since: Long,
    private val carryNanos: Long,
    val running: Boolean,
    private val offset: Double,
    private val changed: Long,
    val survival: Boolean,
) {
    constructor(rules: BoosterRules = BoosterRules(), survival: Boolean = false) :
        this(rules, if (survival) rules.survivalReserve * UNITS else 0, 0, 0, false, 0.0, 0, survival)

    private fun elapsed(now: Long) = if (running) (now - since).coerceAtLeast(0L) else 0L
    private fun partial(now: Long) = elapsed(now) % NANOS_PER_MS + carryNanos
    private fun unitsAt(now: Long): Long {
        if (!running || units == 0L) return units
        val ms = elapsed(now) / NANOS_PER_MS + partial(now) / NANOS_PER_MS
        return rules.drain(units, ms)
    }

    // A partial loss affects the arc immediately, but the award changes only
    // after a whole point has been lost.
    fun value(now: Long): Int = ((unitsAt(now) + UNITS - 1) / UNITS).toInt()
    fun level(now: Long) = if (survival && unitsAt(now) <= rules.survivalReserve * UNITS) 1 else rules.level(value(now))

    fun remainingNanos(now: Long): Long {
        val remaining = unitsAt(now)
        if (remaining == 0L) return 0
        val carry = partial(now) % NANOS_PER_MS
        return rules.millisecondsToEmpty(remaining) * NANOS_PER_MS - carry
    }

    fun seconds(now: Long): Int? =
        if (survival && level(now) == 1) ((remainingNanos(now) + 999_999_999L) / 1_000_000_000L).toInt() else null

    fun visualLevel(value: Double) = if (survival && value <= rules.survivalReserve) 1 else rules.visualLevel(value)
    fun fraction(value: Double): Float =
        if (survival && value <= rules.survivalReserve) (value / rules.survivalReserve).coerceIn(0.0, 1.0).toFloat()
        else rules.fraction(value)

    data class Remaining(val units: Long, val carryNanos: Long)

    fun remaining(now: Long): Remaining {
        val frozen = active(false, now)
        return Remaining(frozen.units, frozen.carryNanos)
    }

    fun active(enabled: Boolean, now: Long): ScoreBooster {
        if (enabled == running) return this
        val current = unitsAt(now)
        val carry = if (current == 0L) 0L else partial(now) % NANOS_PER_MS
        return ScoreBooster(rules, current, now, carry, enabled, offset, changed, survival)
    }

    fun reward(now: Long) = adjust(rules.bonus, now)
    fun penalize(now: Long, amount: Int = rules.hintPenalty): ScoreBooster {
        require(amount >= 0)
        return adjust(-amount, now)
    }

    private fun adjust(delta: Int, now: Long): ScoreBooster {
        val current = unitsAt(now)
        val limit = rules.cap * UNITS
        if (survival && delta < 0 && current <= rules.survivalReserve * UNITS) return this
        val raw = current + delta * UNITS
        val target = when {
            survival && delta < 0 -> raw.coerceAtLeast(rules.survivalReserve * UNITS)
            raw <= 0L -> 0L
            delta > 0 && raw > limit - UNITS -> limit
            else -> raw
        }
        if (target == current) return this
        val carry = if (current == 0L || target == 0L || target == limit) 0L else partial(now) % NANOS_PER_MS
        return ScoreBooster(rules, target, now, carry, running, visual(now) - target / 1000.0, now, survival)
    }

    private fun transitioning(now: Long) =
        offset != 0.0 && rules.transitionMs > 0 && now - changed < rules.transitionMs * NANOS_PER_MS

    fun visualTarget(now: Long) = unitsAt(now) / UNITS.toDouble()

    fun visual(now: Long): Double {
        val target = visualTarget(now)
        if (!transitioning(now)) return target
        val u = (now - changed).coerceAtLeast(0) / (rules.transitionMs * 1e6)
        val remaining = (exp(-5 * u) - END) / (1 - END)
        return (target + offset * remaining).coerceIn(0.0, rules.cap.toDouble())
    }

    fun needsFrame(now: Long) = transitioning(now) || (running && value(now) > 0)

    companion object {
        private val END = exp(-5.0)

        fun restore(rules: BoosterRules, remaining: Remaining, survival: Boolean = false): ScoreBooster {
            require(remaining.units in 0..rules.cap * UNITS && remaining.carryNanos in 0 until NANOS_PER_MS)
            return ScoreBooster(rules, remaining.units, 0, remaining.carryNanos, false, 0.0, 0, survival)
        }
    }
}
