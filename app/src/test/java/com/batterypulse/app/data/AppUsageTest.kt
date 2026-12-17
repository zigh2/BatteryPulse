package com.batterypulse.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class AppUsageTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val sec = 1_000L
    private val min = 60_000L

    private fun ev(ts: Long, type: Int, pkg: String = "") = UsageEv(ts, type, pkg)

    // ------------------------------------------------------------------ spans from events

    @Test
    fun resumeAndPauseMakeASpan() {
        val r = AppUsage.buildSpans(
            listOf(
                ev(10 * sec, UsageEvType.RESUME, "a"), ev(70 * sec, UsageEvType.PAUSE, "a"),
                ev(71 * sec, UsageEvType.RESUME, "b"), ev(100 * sec, UsageEvType.SCREEN_OFF),
            ),
            null, 0, 200 * sec
        )
        assertEquals(listOf(AppSpan("a", 10 * sec, 70 * sec), AppSpan("b", 71 * sec, 100 * sec)), r.spans)
        assertNull(r.openPkg)
    }

    @Test
    fun switchingAppsClosesThePreviousOne() {
        val r = AppUsage.buildSpans(
            listOf(ev(0, UsageEvType.RESUME, "a"), ev(30 * sec, UsageEvType.RESUME, "b"), ev(90 * sec, UsageEvType.PAUSE, "b")),
            null, 0, 200 * sec
        )
        assertEquals(listOf(AppSpan("a", 0, 30 * sec), AppSpan("b", 30 * sec, 90 * sec)), r.spans)
    }

    @Test
    fun anAppStillOpenAtTheEndIsCarriedToTheNextWindow() {
        val first = AppUsage.buildSpans(listOf(ev(0, UsageEvType.RESUME, "a")), null, 0, 100 * sec)
        assertEquals(listOf(AppSpan("a", 0, 100 * sec)), first.spans)
        assertEquals("a", first.openPkg)
        assertEquals(100 * sec, first.openStart)
        // next window: the app is paused 50 s later; nothing is counted twice
        val second = AppUsage.buildSpans(listOf(ev(150 * sec, UsageEvType.PAUSE, "a")), first.openPkg, first.openStart, 300 * sec)
        assertEquals(listOf(AppSpan("a", 100 * sec, 150 * sec)), second.spans)
        assertNull(second.openPkg)
    }

    @Test
    fun systemSurfacesAndFlickersAreIgnored() {
        val r = AppUsage.buildSpans(
            listOf(
                ev(0, UsageEvType.RESUME, "com.android.systemui"), ev(5 * sec, UsageEvType.RESUME, "a"),
                ev(5 * sec + 400, UsageEvType.PAUSE, "a"), // under a second: dropped
                ev(10 * sec, UsageEvType.RESUME, "b"), ev(20 * sec, UsageEvType.PAUSE, "b"),
            ),
            null, 0, 60 * sec
        )
        assertEquals(listOf(AppSpan("b", 10 * sec, 20 * sec)), r.spans)
    }

    @Test
    fun unlocksAndScreenOnsAreCounted() {
        val r = AppUsage.buildSpans(
            listOf(ev(1, UsageEvType.SCREEN_ON), ev(2, UsageEvType.UNLOCK), ev(3, UsageEvType.SCREEN_ON)),
            null, 0, 10 * sec
        )
        assertEquals(2, r.marks.count { it.kind == MarkKind.SCREEN_ON })
        assertEquals(1, r.marks.count { it.kind == MarkKind.UNLOCK })
    }

    // ------------------------------------------------------------------ merging

    @Test
    fun closeStretchesOfOneAppAreJoined() {
        val merged = AppUsage.mergeSpans(
            listOf(
                AppSpan("a", 0, 10 * sec), AppSpan("a", 12 * sec, 20 * sec), // 2 s apart: one stretch
                AppSpan("a", 60 * sec, 70 * sec), // 40 s later: another one
                AppSpan("b", 11 * sec, 12 * sec),
            )
        )
        assertEquals(3, merged.size)
        assertEquals(AppSpan("a", 0, 20 * sec), merged.first())
    }

    // ------------------------------------------------------------------ report

    @Test
    fun reportTotalsPerAppAndPerDay() {
        val day = DAY_MS
        val spans = listOf(
            AppSpan("a", 9 * HOUR_MS, 10 * HOUR_MS),                    // day 0, 1 h
            AppSpan("b", 11 * HOUR_MS, 11 * HOUR_MS + 30 * min),        // day 0, 30 min
            AppSpan("a", day + 20 * HOUR_MS, day + 20 * HOUR_MS + 15 * min), // day 1, 15 min
        )
        val marks = listOf(UsageMark(9 * HOUR_MS, MarkKind.UNLOCK), UsageMark(day + 20 * HOUR_MS, MarkKind.UNLOCK), UsageMark(day + 20 * HOUR_MS, MarkKind.SCREEN_ON))
        val r = AppUsage.report(spans, marks, 0, 3 * day, tz = utc)
        assertEquals(105 * min, r.totalMs)
        assertEquals(listOf("a", "b"), r.apps.map { it.pkg })
        val a = r.apps.first()
        assertEquals(75 * min, a.fgMs)
        assertEquals(2, a.launches)
        assertEquals(HOUR_MS, a.longestMs)
        assertEquals(2, a.activeDays)
        assertEquals(2, r.days.size)
        assertEquals(90 * min, r.days[0].ms)
        assertEquals(15 * min, r.days[1].ms)
        assertEquals(2, r.unlocks)
        assertEquals(1, r.screenOns)
    }

    @Test
    fun spansAreClippedToTheWindowAndSplitAtMidnight() {
        val day = DAY_MS
        // 23:30 -> 00:30 crosses midnight; the window starts at 23:45 of day 0
        val span = AppSpan("a", 23 * HOUR_MS + 30 * min, day + 30 * min)
        val r = AppUsage.report(listOf(span), emptyList(), 23 * HOUR_MS + 45 * min, 2 * day, tz = utc)
        assertEquals(45 * min, r.totalMs) // 15 min before midnight + 30 min after
        assertEquals(15 * min, r.days[0].ms)
        assertEquals(30 * min, r.days[1].ms)
    }

    @Test
    fun hourPatternAveragesOverTheDaysWithUse() {
        val day = DAY_MS
        // 08:00-09:00 on two different days -> 60 minutes in hour 8 on average
        val spans = listOf(AppSpan("a", 8 * HOUR_MS, 9 * HOUR_MS), AppSpan("a", day + 8 * HOUR_MS, day + 9 * HOUR_MS))
        val r = AppUsage.report(spans, emptyList(), 0, 5 * day, tz = utc)
        assertEquals(60.0, r.hourMin[8].toDouble(), 0.01)
        assertEquals(0.0, r.hourMin[9].toDouble(), 0.01)
    }

    @Test
    fun aStretchSpanningTwoHoursIsSplitBetweenThem() {
        val r = AppUsage.report(listOf(AppSpan("a", 8 * HOUR_MS + 30 * min, 9 * HOUR_MS + 30 * min)), emptyList(), 0, DAY_MS, tz = utc)
        assertEquals(30.0, r.hourMin[8].toDouble(), 0.01)
        assertEquals(30.0, r.hourMin[9].toDouble(), 0.01)
    }

    @Test
    fun emptyInputGivesAnEmptyReport() {
        val r = AppUsage.report(emptyList(), emptyList(), 0, DAY_MS, tz = utc)
        assertTrue(r.isEmpty)
        assertEquals(0L, r.totalMs)
        assertEquals(24, r.hourMin.size)
    }

    // ------------------------------------------------------------------ battery drain attribution

    private fun step(ts: Long, stepMs: Long, charging: Boolean = false, delta: Int = -1) = BatteryEvent(
        id = 0, ts = ts, kind = Kind.LEVEL, level = 50 + delta, prevLevel = 50, charging = charging, plug = 0, tempDeci = 300,
        voltageMv = 4000, currentMa = null, uah = 0, screenOn = true, sessionId = 1, stepMs = stepMs,
    )

    @Test
    fun aStepIsSharedByHowLongEachAppWasOnTheScreen() {
        // a 60-minute step: app "a" on screen for 10 minutes, the rest idle; screen-on counts 6 times as much
        // weights: a = 6 * 10 = 60, idle = 50 -> a gets 60/110 of the 1 %
        val spans = listOf(AppSpan("a", 100 * min, 110 * min))
        val d = AppUsage.attributeDrain(listOf(step(160 * min, 60 * min)), spans, 6.0)
        assertEquals(60.0 / 110.0, d.byPkg["a"]!!, 0.001)
        assertEquals(50.0 / 110.0, d.idlePct, 0.001)
        assertEquals(1.0, d.totalPct, 0.001)
        assertEquals(d.totalPct, d.byPkg.values.sum() + d.idlePct, 0.001)
    }

    @Test
    fun twoAppsInOneStepSplitInProportion() {
        val spans = listOf(AppSpan("a", 0, 6 * min), AppSpan("b", 6 * min, 8 * min))
        val d = AppUsage.attributeDrain(listOf(step(10 * min, 10 * min)), spans, 4.0)
        // weights: a = 24, b = 8, idle = 2 -> total 34
        assertEquals(24.0 / 34.0, d.byPkg["a"]!!, 0.001)
        assertEquals(8.0 / 34.0, d.byPkg["b"]!!, 0.001)
    }

    @Test
    fun chargingPartialAndHugeStepsAreSkipped() {
        val spans = listOf(AppSpan("a", 0, 60 * min))
        val events = listOf(
            step(60 * min, 60 * min, charging = true),
            step(60 * min, -1L),
            step(60 * min, 7 * HOUR_MS),
            step(60 * min, 60 * min, delta = 1),
        )
        val d = AppUsage.attributeDrain(events, spans, 6.0)
        assertEquals(0.0, d.totalPct, 0.0001)
        assertNull(d.byPkg["a"])
    }

    @Test
    fun drainShowsUpInTheReport() {
        val spans = listOf(AppSpan("a", 0, 10 * min))
        val drain = AppUsage.attributeDrain(listOf(step(10 * min, 10 * min)), spans, 6.0)
        val r = AppUsage.report(spans, emptyList(), 0, DAY_MS, drain, utc)
        assertNotNull(r.apps.first().drainPct)
        assertEquals(1.0, r.apps.first().drainPct!!, 0.001)
        assertEquals(1.0, r.drainTotalPct!!, 0.001)
    }
}
