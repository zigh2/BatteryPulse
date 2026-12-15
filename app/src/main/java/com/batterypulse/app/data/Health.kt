package com.batterypulse.app.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** The measured battery capacity together with how far it can be trusted. */
data class CapacityEstimate(
    val mah: Int,
    /** Lowest and highest of the measurements that were kept. */
    val lowMah: Int,
    val highMah: Int,
    val samples: Int,
    /** 0 = few or scattered measurements, 1 = several consistent ones, 2 = many consistent ones. */
    val confidence: Int,
    /** [FROM_COUNTER] (the phone's charge counter) or [FROM_CURRENT] (current x time, rougher). */
    val source: Int,
) {
    companion object {
        const val FROM_COUNTER = 0
        const val FROM_CURRENT = 1
    }
}

/** How fast the measured capacity is falling. */
data class CapacityTrend(
    /** Percent of the reference capacity lost per month (negative when it is rising). */
    val pctPerMonth: Double,
    /** Months until the capacity reaches 80 % of the reference, 0 when it already has, null when it is not falling. */
    val monthsTo80: Double?,
)

/** One part of the battery rating: [score] 0..100 (higher is better) and the [weight] it has in the total. */
data class RatingFactor(val id: Int, val score: Int, val weight: Int)

data class BatteryRating(val score: Int, val grade: Int, val factors: List<RatingFactor>) {
    /** The factors that cost the most points, worst first (only those below 80). */
    val weakest: List<RatingFactor>
        get() = factors.filter { it.score < 80 }.sortedByDescending { (100 - it.score) * it.weight }.take(2)
}

/** Capacity, wear trend and the overall battery rating. Everything here is plain Kotlin and covered by unit tests. */
object Health {

    // rating factor ids
    const val CAPACITY = 0
    const val THERMAL = 1
    const val FULL_HOLD = 2
    const val DEEP = 3
    const val CYCLES = 4

    // rating grades
    const val POOR = 0
    const val FAIR = 1
    const val GOOD = 2
    const val EXCELLENT = 3

    private class Sample(val mah: Double, val weight: Double)

    private fun median(values: List<Double>): Double {
        val v = values.sorted()
        val mid = v.size / 2
        return if (v.size % 2 == 1) v[mid] else (v[mid - 1] + v[mid]) / 2.0
    }

    /**
     * Capacity from current x time, for phones whose charge counter is missing. The average current of a long session
     * times its duration is the charge that moved, divided by the share of the battery it moved.
     */
    internal fun capacityFromCurrent(s: Session): Double? {
        val end = s.endMs ?: return null
        if (abs(s.deltaPct) < 30 || s.nMa < 10) return null
        val avg = s.avgMa ?: return null
        val hours = s.activeMs(end) / 3_600_000.0
        if (hours < 0.25) return null
        val v = abs(avg) * hours / (abs(s.deltaPct) / 100.0)
        return if (v in 500.0..30000.0) v else null
    }

    private fun summarize(all: List<Sample>, source: Int): CapacityEstimate {
        val values = all.map { it.mah }
        val med = median(values)
        val mad = median(values.map { abs(it - med) })
        // Drop measurements that sit far from the middle (a charge that was interrupted, a counter glitch).
        val limit = max(3.0 * 1.4826 * mad, med * 0.05)
        val kept = all.filter { abs(it.mah - med) <= limit }
        val weightSum = kept.sumOf { it.weight }
        val mean = kept.sumOf { it.mah * it.weight } / weightSum
        val lo = kept.minOf { it.mah }
        val hi = kept.maxOf { it.mah }
        val spread = if (mean > 0.0) (hi - lo) / mean else 1.0
        val confidence = when {
            kept.size >= 5 && spread <= 0.10 -> 2
            kept.size >= 3 && spread <= 0.20 -> 1
            else -> 0
        }
        return CapacityEstimate(
            mah = mean.roundToInt(),
            lowMah = lo.roundToInt(),
            highMah = hi.roundToInt(),
            samples = kept.size,
            confidence = if (source == CapacityEstimate.FROM_CURRENT) minOf(confidence, 1) else confidence,
            source = source,
        )
    }

    /**
     * Real battery capacity from the latest long sessions. Measurements far from the median are dropped and bigger
     * sessions count more, because a 20 % -> 100 % charge says more about the capacity than a 20 % -> 40 % one.
     */
    fun estimateCapacity(sessions: List<Session>): CapacityEstimate? {
        val ordered = sessions.sortedBy { it.startMs }
        val counter = ordered.mapNotNull { s ->
            Analytics.capacityOf(s)?.let { Sample(it, abs(s.deltaPct).toDouble()) }
        }.takeLast(20)
        if (counter.isNotEmpty()) return summarize(counter, CapacityEstimate.FROM_COUNTER)
        val current = ordered.mapNotNull { s ->
            capacityFromCurrent(s)?.let { Sample(it, abs(s.deltaPct).toDouble()) }
        }.takeLast(20)
        return if (current.isEmpty()) null else summarize(current, CapacityEstimate.FROM_CURRENT)
    }

    /**
     * Straight-line fit through the weekly capacity points. Needs at least four points over three weeks; otherwise
     * the slope would only be noise. [refMah] (normally the design capacity) is what the percentages refer to.
     */
    fun trend(points: List<XY>, refMah: Int?): CapacityTrend? {
        if (points.size < 4) return null
        val first = points.first().x
        val spanDays = (points.last().x - first) / DAY_MS.toDouble()
        if (spanDays < 21.0) return null
        val xs = points.map { (it.x - first) / DAY_MS.toDouble() }
        val ys = points.map { it.y.toDouble() }
        val mx = xs.average()
        val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den <= 0.0) return null
        val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den // mAh per day
        val ref = if (refMah != null && refMah > 0) refMah.toDouble() else my
        if (ref <= 0.0) return null
        val pctPerMonth = slope * 30.0 / ref * 100.0
        val current = my + slope * (xs.last() - mx)
        val target = 0.8 * ref
        val months = when {
            current <= target -> 0.0
            slope >= 0.0 -> null
            else -> ((target - current) / slope / 30.0).takeIf { it <= 240.0 }
        }
        return CapacityTrend(pctPerMonth, months)
    }

    /** Charge or discharge speed in %/h turned into the current it corresponds to, for a battery of [capMah]. */
    fun pctHToMa(pctH: Double?, capMah: Int?): Int? =
        if (pctH != null && capMah != null && capMah > 0) (pctH * capMah / 100.0).roundToInt() else null

    /** Battery rating from 0 to 100 made of up to five factors; factors with no data are left out and the rest rescaled. */
    fun rating(r: Report, capacityHealthPct: Int?, cycles: Double?): BatteryRating? {
        val factors = ArrayList<RatingFactor>()
        if (capacityHealthPct != null) {
            // 100 % health is 100 points, 80 % is 50, 60 % or less is 0.
            factors.add(RatingFactor(CAPACITY, ((capacityHealthPct - 60) * 100 / 40).coerceIn(0, 100), 50))
        }
        if (r.thermalTotalMs >= 2 * HOUR_MS) {
            val s = 100.0 - 150.0 * r.hotShare - 300.0 * r.veryHotShare
            factors.add(RatingFactor(THERMAL, s.roundToInt().coerceIn(0, 100), 20))
        }
        if (r.fullCharges >= 1 && r.chargeDurMs >= HOUR_MS) {
            factors.add(RatingFactor(FULL_HOLD, (100.0 - 80.0 * r.fullHoldShare).roundToInt().coerceIn(0, 100), 10))
        }
        if (r.dischargeSessions >= 3) {
            val days = max(1.0, (r.to - r.from).toDouble() / DAY_MS)
            val perWeek = r.deepDischarges * 7.0 / days
            factors.add(RatingFactor(DEEP, (100.0 - 15.0 * perWeek).roundToInt().coerceIn(0, 100), 10))
        }
        if (cycles != null) {
            factors.add(RatingFactor(CYCLES, (100.0 - cycles / 10.0).roundToInt().coerceIn(0, 100), 10))
        }
        if (factors.isEmpty()) return null
        val weightSum = factors.sumOf { it.weight }
        val score = (factors.sumOf { it.score * it.weight }.toDouble() / weightSum).roundToInt().coerceIn(0, 100)
        val grade = when {
            score >= 85 -> EXCELLENT
            score >= 70 -> GOOD
            score >= 50 -> FAIR
            else -> POOR
        }
        return BatteryRating(score, grade, factors)
    }
}
