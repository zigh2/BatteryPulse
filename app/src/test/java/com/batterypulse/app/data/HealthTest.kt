package com.batterypulse.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthTest {

    private val min = 60_000L

    private fun session(
        id: Long, type: Int, start: Long, end: Long?, from: Int, to: Int, full: Long? = null,
        startUah: Long = 0, endUah: Long = 0, sumMa: Long = 0, nMa: Int = 0,
    ) = Session(
        id = id, type = type, startMs = start, endMs = end, startLevel = from, endLevel = to, plug = Plug.AC,
        fullMs = full, screenOnMs = 0, startUah = startUah, endUah = endUah, maxTempDeci = 350, sumMa = sumMa, nMa = nMa,
    )

    /** A charge from 10 % to 90 % that moved [mah] * 0.8 of charge, i.e. a battery of [mah]. */
    private fun counterCharge(id: Long, mah: Int, start: Long = id * DAY_MS) = session(
        id, SType.CHARGE, start, start + 2 * HOUR_MS, 10, 90,
        startUah = 1_000_000, endUah = 1_000_000 + (mah * 0.8 * 1000).toLong(),
    )

    private fun ev(ts: Long, temp: Int, kind: Int = Kind.LEVEL) = BatteryEvent(
        id = 0, ts = ts, kind = kind, level = 50, prevLevel = 49, charging = false, plug = 0, tempDeci = temp,
        voltageMv = 4000, currentMa = null, uah = 0, screenOn = false, sessionId = 1L,
    )

    // ------------------------------------------------------------------ capacity

    @Test
    fun capacityIgnoresAnOutlierAndReportsTheRange() {
        val list = listOf(4000, 4020, 3980, 4010, 1500).mapIndexed { i, mah -> counterCharge(i + 1L, mah) }
        val e = Health.estimateCapacity(list)
        assertNotNull(e)
        // the 1500 mAh measurement (an interrupted charge) is dropped
        assertEquals(4, e!!.samples)
        assertEquals(4003.0, e.mah.toDouble(), 5.0)
        assertEquals(3980, e.lowMah)
        assertEquals(4020, e.highMah)
        assertEquals(CapacityEstimate.FROM_COUNTER, e.source)
    }

    @Test
    fun capacityConfidenceGrowsWithConsistentMeasurements() {
        val few = Health.estimateCapacity(listOf(counterCharge(1, 4000)))!!
        assertEquals(0, few.confidence)
        val many = Health.estimateCapacity((1..6).map { counterCharge(it.toLong(), 4000 + it * 5) })!!
        assertEquals(2, many.confidence)
        val scattered = Health.estimateCapacity(listOf(3000, 3500, 4000, 4500, 5000).mapIndexed { i, m -> counterCharge(i + 1L, m) })!!
        assertEquals(0, scattered.confidence)
    }

    @Test
    fun biggerSessionsCountMore() {
        // 20 -> 100 % says 4000; a short 20 -> 45 % that says 4400 should pull the result only a little
        val big = session(1, SType.CHARGE, 0, 2 * HOUR_MS, 20, 100, startUah = 1_000_000, endUah = 1_000_000 + 3_200_000)
        val small = session(2, SType.CHARGE, DAY_MS, DAY_MS + HOUR_MS, 20, 45, startUah = 1_000_000, endUah = 1_000_000 + 1_100_000)
        val e = Health.estimateCapacity(listOf(big, small))!!
        assertTrue(e.mah in 4000..4200)
        assertTrue(e.mah < 4200)
    }

    @Test
    fun capacityFallsBackToCurrentTimesTime() {
        // 80 % -> 40 % in 4 hours at an average of 400 mA: 1600 mAh moved for 40 % -> 4000 mAh
        val s = session(1, SType.DISCHARGE, 0, 4 * HOUR_MS, 80, 40, sumMa = -400L * 20, nMa = 20)
        val e = Health.estimateCapacity(listOf(s))
        assertNotNull(e)
        assertEquals(4000.0, e!!.mah.toDouble(), 1.0)
        assertEquals(CapacityEstimate.FROM_CURRENT, e.source)
        assertTrue(e.confidence <= 1)
    }

    @Test
    fun noCapacityWithoutAnyUsableSession() {
        val tiny = session(1, SType.CHARGE, 0, HOUR_MS, 50, 55, startUah = 1_000_000, endUah = 1_200_000)
        assertNull(Health.estimateCapacity(listOf(tiny)))
        assertNull(Health.estimateCapacity(emptyList()))
    }

    // ------------------------------------------------------------------ trend

    private fun weekly(vararg mah: Int) = mah.mapIndexed { i, v -> XY(i * 7 * DAY_MS, v.toFloat()) }

    @Test
    fun trendNeedsEnoughPointsAndTime() {
        assertNull(Health.trend(weekly(4000, 3990, 3980), 4000))
        assertNull(Health.trend(listOf(XY(0, 4000f), XY(DAY_MS, 3990f), XY(2 * DAY_MS, 3980f), XY(3 * DAY_MS, 3970f)), 4000))
    }

    @Test
    fun trendOfASlowlyFallingCapacity() {
        // 4000 -> 3920 over five weeks (-16 mAh a week = -0.4 % a week = about -1.7 % a month of 4000 mAh)
        val t = Health.trend(weekly(4000, 3984, 3968, 3952, 3936, 3920), 4000)
        assertNotNull(t)
        assertEquals(-1.71, t!!.pctPerMonth, 0.05)
        // 3920 -> 3200 (80 %) at 16 mAh a week is 45 weeks, about 10.4 months
        assertEquals(10.4, t.monthsTo80!!, 0.3)
    }

    @Test
    fun trendThatIsRisingHasNoEndDate() {
        val t = Health.trend(weekly(3900, 3910, 3920, 3930, 3940), 4000)!!
        assertTrue(t.pctPerMonth > 0.0)
        assertNull(t.monthsTo80)
    }

    @Test
    fun trendBelowEightyPercentIsAlreadyThere() {
        val t = Health.trend(weekly(3150, 3140, 3130, 3120, 3110), 4000)!!
        assertEquals(0.0, t.monthsTo80!!, 0.001)
    }

    @Test
    fun speedInPercentPerHourBecomesCurrent() {
        assertEquals(1500, Health.pctHToMa(30.0, 5000))
        assertNull(Health.pctHToMa(null, 5000))
        assertNull(Health.pctHToMa(30.0, null))
    }

    // ------------------------------------------------------------------ wear indicators in the report

    @Test
    fun thermalExposureCountsTimeAtEachThreshold() {
        // 0-1 h at 38 C, 1-3 h at 41 C, 3-4 h at 46 C, then the last event closes the last interval
        val events = listOf(
            ev(0, 380), ev(HOUR_MS, 410), ev(3 * HOUR_MS, 460), ev(4 * HOUR_MS, 300),
        )
        val (hot, veryHot, total) = Analytics.thermalExposure(events)
        assertEquals(4 * HOUR_MS, total)
        assertEquals(3 * HOUR_MS, hot)
        assertEquals(HOUR_MS, veryHot)
    }

    @Test
    fun thermalExposureSkipsLongGapsAndStops() {
        val events = listOf(ev(0, 450), ev(10 * HOUR_MS, 450), ev(11 * HOUR_MS, 300, Kind.STOP), ev(12 * HOUR_MS, 450))
        val (hot, _, total) = Analytics.thermalExposure(events)
        // the 10 h gap is skipped; 10 -> 11 h counts (opened by a 45 C event); the STOP row opens nothing
        assertEquals(HOUR_MS, total)
        assertEquals(HOUR_MS, hot)
    }

    @Test
    fun reportCountsHoldAtFullAndDeepDischarges() {
        val now = 40 * HOUR_MS
        val overnight = session(1, SType.CHARGE, 0, 10 * HOUR_MS, 30, 100, full = 2 * HOUR_MS)
        val quick = session(2, SType.CHARGE, 12 * HOUR_MS, 13 * HOUR_MS, 50, 70)
        val deep = session(3, SType.DISCHARGE, 14 * HOUR_MS, 30 * HOUR_MS, 100, 4)
        val normal = session(4, SType.DISCHARGE, 31 * HOUR_MS, 39 * HOUR_MS, 90, 40)
        val r = Analytics.build(emptyList(), listOf(overnight, quick, deep, normal), 0, now)
        assertEquals(8 * HOUR_MS, r.fullHoldMs)
        assertEquals(11 * HOUR_MS, r.chargeDurMs)
        assertEquals(8.0 / 11.0, r.fullHoldShare, 0.001)
        assertEquals(1, r.deepDischarges)
    }

    // ------------------------------------------------------------------ rating

    private fun report(
        hot: Double = 0.0, veryHot: Double = 0.0, holdShare: Double = 0.0, deep: Int = 0,
        fullCharges: Int = 3, dischargeSessions: Int = 5, days: Int = 30,
    ): Report {
        val total = 100 * HOUR_MS
        val chargeDur = 50 * HOUR_MS
        return Report(
            from = 0, to = days * DAY_MS, thermalTotalMs = total, thermalHotMs = (total * hot).toLong(),
            thermalVeryHotMs = (total * veryHot).toLong(), chargeDurMs = chargeDur, fullHoldMs = (chargeDur * holdShare).toLong(),
            fullCharges = fullCharges, dischargeSessions = dischargeSessions, deepDischarges = deep,
        )
    }

    @Test
    fun healthyBatteryWithGoodHabitsIsExcellent() {
        val rating = Health.rating(report(), capacityHealthPct = 98, cycles = 80.0)!!
        assertTrue(rating.score >= 85)
        assertEquals(Health.EXCELLENT, rating.grade)
        assertEquals(5, rating.factors.size)
        assertTrue(rating.weakest.isEmpty())
    }

    @Test
    fun wornHotBatteryIsRatedPoorAndTheCauseIsNamed() {
        val rating = Health.rating(report(hot = 0.5, veryHot = 0.2, holdShare = 0.9, deep = 12), capacityHealthPct = 70, cycles = 700.0)!!
        assertTrue(rating.score < 50)
        assertEquals(Health.POOR, rating.grade)
        assertTrue(rating.weakest.isNotEmpty())
        assertEquals(Health.CAPACITY, rating.weakest.first().id)
    }

    @Test
    fun missingDataLeavesFactorsOutAndRescalesTheRest() {
        // only the capacity factor: 90 % health -> 75 points
        val onlyCapacity = Health.rating(Report(), capacityHealthPct = 90, cycles = null)!!
        assertEquals(1, onlyCapacity.factors.size)
        assertEquals(75, onlyCapacity.score)
        assertNull(Health.rating(Report(), capacityHealthPct = null, cycles = null))
    }

    @Test
    fun thermalFactorNeedsTwoHoursOfData() {
        val few = Report(thermalTotalMs = HOUR_MS, thermalHotMs = HOUR_MS)
        assertNull(Health.rating(few, capacityHealthPct = null, cycles = null))
    }

    @Test
    fun estimatedFullChargeTimeNeedsEveryLevel() {
        val full = Report(chargeCurve = List(10) { 1f }) // 1 min per % -> 100 min
        assertEquals(100 * min, full.estFullChargeMs)
        val partial = Report(chargeCurve = List(10) { if (it == 3) 0f else 1f })
        assertNull(partial.estFullChargeMs)
    }
}
