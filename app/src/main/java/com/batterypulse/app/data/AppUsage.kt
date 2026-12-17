package com.batterypulse.app.data

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min

/** The kinds of Android usage events this feature needs (same numbers as android.app.usage.UsageEvents.Event). */
object UsageEvType {
    const val RESUME = 1       // an activity of the app came to the foreground
    const val PAUSE = 2        // ... went to the background
    const val SCREEN_ON = 15   // the screen became interactive
    const val SCREEN_OFF = 16
    const val LOCK = 17        // keyguard shown
    const val UNLOCK = 18      // keyguard hidden = the phone was unlocked
}

object MarkKind {
    const val UNLOCK = 1
    const val SCREEN_ON = 2
}

data class UsageEv(val ts: Long, val type: Int, val pkg: String)

/** One continuous stretch during which [pkg] was the app on the screen. */
data class AppSpan(val pkg: String, val startMs: Long, val endMs: Long) {
    val ms: Long get() = endMs - startMs
}

/** A moment worth counting: the phone was unlocked or the screen was turned on. */
data class UsageMark(val ts: Long, val kind: Int)

/** What the events of one sync window turned into, and which app is still open at its end. */
data class SpanResult(val spans: List<AppSpan>, val marks: List<UsageMark>, val openPkg: String?, val openStart: Long)

data class AppStat(
    val pkg: String,
    val fgMs: Long,
    /** Times the app was opened (a stretch of use, joined when less than 5 seconds apart). */
    val launches: Int,
    val longestMs: Long,
    val lastUsedMs: Long,
    val activeDays: Int,
    /** Estimated share of the battery (percent points) used while this app was on the screen. */
    val drainPct: Double?,
)

data class DayUsage(val dayStart: Long, val ms: Long, val unlocks: Int, val screenOns: Int)

data class UsageReport(
    val from: Long = 0L,
    val to: Long = 0L,
    val totalMs: Long = 0L,
    val apps: List<AppStat> = emptyList(),
    val days: List<DayUsage> = emptyList(),
    /** Average minutes of app use in each hour of the day (0..23), over the days that have any use. */
    val hourMin: List<Float> = List(24) { 0f },
    val unlocks: Int = 0,
    val screenOns: Int = 0,
    /** Battery percent points that could be attributed, and the part of them while no app was on the screen. */
    val drainTotalPct: Double? = null,
    val drainIdlePct: Double? = null,
) {
    val isEmpty: Boolean get() = apps.isEmpty()
}

data class DrainAttribution(val byPkg: Map<String, Double>, val idlePct: Double, val totalPct: Double)

object AppUsage {

    private const val MIN_SPAN_MS = 1_000L
    private const val JOIN_GAP_MS = 5_000L

    /** System surfaces that show up as "foreground apps" but are not something the user opened. */
    private fun isNoise(pkg: String): Boolean = pkg.isEmpty() || pkg == "android" || pkg == "com.android.systemui"

    /**
     * Turns usage events into foreground spans. [openPkg] and [openStart] describe the app that was already open when
     * the window began (from the previous sync). An app still open at [windowEnd] is cut there and carried over, so
     * nothing is counted twice and nothing is lost between two syncs.
     */
    fun buildSpans(events: List<UsageEv>, openPkg: String?, openStart: Long, windowEnd: Long): SpanResult {
        val spans = ArrayList<AppSpan>()
        val marks = ArrayList<UsageMark>()
        var cur = openPkg
        var curStart = openStart

        fun close(at: Long) {
            val p = cur
            if (p != null && at - curStart >= MIN_SPAN_MS) spans.add(AppSpan(p, curStart, at))
            cur = null
        }

        for (e in events.sortedBy { it.ts }) {
            when (e.type) {
                UsageEvType.RESUME -> {
                    if (isNoise(e.pkg) || e.pkg == cur) continue
                    if (cur != null) close(e.ts)
                    cur = e.pkg
                    curStart = e.ts
                }
                UsageEvType.PAUSE -> if (e.pkg == cur) close(e.ts)
                UsageEvType.SCREEN_OFF, UsageEvType.LOCK -> if (cur != null) close(e.ts)
                UsageEvType.SCREEN_ON -> marks.add(UsageMark(e.ts, MarkKind.SCREEN_ON))
                UsageEvType.UNLOCK -> marks.add(UsageMark(e.ts, MarkKind.UNLOCK))
            }
        }
        val open = cur
        if (open != null && windowEnd - curStart >= MIN_SPAN_MS) {
            spans.add(AppSpan(open, curStart, windowEnd))
            curStart = windowEnd
        }
        return SpanResult(spans, marks, cur, curStart)
    }

    /** Joins stretches of the same app that are less than [gapMs] apart (a switch between two screens of one app). */
    fun mergeSpans(spans: List<AppSpan>, gapMs: Long = JOIN_GAP_MS): List<AppSpan> {
        val out = ArrayList<AppSpan>()
        for ((_, list) in spans.groupBy { it.pkg }) {
            var cur: AppSpan? = null
            for (s in list.sortedBy { it.startMs }) {
                val c = cur
                if (c != null && s.startMs - c.endMs <= gapMs) {
                    cur = AppSpan(c.pkg, c.startMs, max(c.endMs, s.endMs))
                } else {
                    if (c != null) out.add(c)
                    cur = s
                }
            }
            cur?.let { out.add(it) }
        }
        return out.sortedBy { it.startMs }
    }

    private fun dayStart(ts: Long, tz: TimeZone): Long {
        val c = Calendar.getInstance(tz)
        c.timeInMillis = ts
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun addDays(ts: Long, n: Int, tz: TimeZone): Long {
        val c = Calendar.getInstance(tz)
        c.timeInMillis = ts
        c.add(Calendar.DAY_OF_YEAR, n)
        return c.timeInMillis
    }

    private fun hourOf(ts: Long, tz: TimeZone): Int {
        val c = Calendar.getInstance(tz)
        c.timeInMillis = ts
        return c.get(Calendar.HOUR_OF_DAY)
    }

    /**
     * Which apps ran the battery down. Each 1 % step of a discharge is shared between the apps that were on the screen
     * during it and the time with no app on the screen. A minute with an app open counts [onOffRatio] times as much as a
     * minute without one, because that is how much faster the battery drains with the screen on. It is an estimate:
     * it cannot see what runs in the background.
     */
    fun attributeDrain(events: List<BatteryEvent>, spans: List<AppSpan>, onOffRatio: Double): DrainAttribution {
        val ratio = onOffRatio.coerceIn(2.0, 30.0)
        val sorted = mergeSpans(spans).sortedBy { it.startMs }
        val by = HashMap<String, Double>()
        var idle = 0.0
        var total = 0.0
        var idx = 0
        for (e in events.sortedBy { it.ts }) {
            if (e.kind != Kind.LEVEL || e.charging || e.delta >= 0 || e.stepMs <= 0L || e.stepMs > 6 * HOUR_MS) continue
            val pct = (-e.delta).toDouble()
            val a = e.ts - e.stepMs
            val b = e.ts
            while (idx < sorted.size && sorted[idx].endMs <= a) idx++
            var covered = 0L
            val parts = ArrayList<Pair<String, Long>>()
            var j = idx
            while (j < sorted.size && sorted[j].startMs < b) {
                val s = sorted[j]
                val ov = min(s.endMs, b) - max(s.startMs, a)
                if (ov > 0L) {
                    parts.add(s.pkg to ov)
                    covered += ov
                }
                j++
            }
            val idleMs = (e.stepMs - covered).coerceAtLeast(0L).toDouble()
            val weightSum = idleMs + parts.sumOf { ratio * it.second }
            if (weightSum <= 0.0) continue
            for ((pkg, ov) in parts) by[pkg] = (by[pkg] ?: 0.0) + pct * (ratio * ov) / weightSum
            idle += pct * idleMs / weightSum
            total += pct
        }
        return DrainAttribution(by, idle, total)
    }

    /** Statistics of the foreground spans and marks inside [from]..[to]. */
    fun report(
        spans: List<AppSpan>,
        marks: List<UsageMark>,
        from: Long,
        to: Long,
        drain: DrainAttribution? = null,
        tz: TimeZone = TimeZone.getDefault(),
    ): UsageReport {
        val clipped = spans.mapNotNull { s ->
            val a = max(s.startMs, from)
            val b = min(s.endMs, to)
            if (b > a) AppSpan(s.pkg, a, b) else null
        }
        val merged = mergeSpans(clipped)

        val apps = merged.groupBy { it.pkg }.map { (pkg, list) ->
            AppStat(
                pkg = pkg,
                fgMs = list.sumOf { it.ms },
                launches = list.size,
                longestMs = list.maxOf { it.ms },
                lastUsedMs = list.maxOf { it.endMs },
                activeDays = list.map { dayStart(it.startMs, tz) }.distinct().size,
                drainPct = drain?.byPkg?.get(pkg),
            )
        }.sortedByDescending { it.fgMs }

        // time per day and per hour of the day, splitting stretches that cross a boundary
        val dayMs = java.util.TreeMap<Long, Long>()
        val hourMs = LongArray(24)
        for (s in merged) {
            var t = s.startMs
            while (t < s.endMs) {
                val ds = dayStart(t, tz)
                val nextDay = addDays(ds, 1, tz)
                val piece = min(s.endMs, nextDay) - t
                dayMs[ds] = (dayMs[ds] ?: 0L) + piece
                // hours inside this piece
                var h = t
                while (h < min(s.endMs, nextDay)) {
                    val hour = hourOf(h, tz)
                    val c = Calendar.getInstance(tz)
                    c.timeInMillis = h
                    c.set(Calendar.MINUTE, 0)
                    c.set(Calendar.SECOND, 0)
                    c.set(Calendar.MILLISECOND, 0)
                    c.add(Calendar.HOUR_OF_DAY, 1)
                    val hourEnd = c.timeInMillis
                    val slice = min(min(s.endMs, nextDay), hourEnd) - h
                    hourMs[hour] += slice
                    h += max(slice, 1L)
                }
                t = nextDay
            }
        }

        val inMarks = marks.filter { it.ts in from..to }
        val unlocksByDay = inMarks.filter { it.kind == MarkKind.UNLOCK }.groupingBy { dayStart(it.ts, tz) }.eachCount()
        val screenByDay = inMarks.filter { it.kind == MarkKind.SCREEN_ON }.groupingBy { dayStart(it.ts, tz) }.eachCount()
        val allDays = (dayMs.keys + unlocksByDay.keys + screenByDay.keys).toSortedSet()
        val days = allDays.map { DayUsage(it, dayMs[it] ?: 0L, unlocksByDay[it] ?: 0, screenByDay[it] ?: 0) }

        val activeDays = max(1, dayMs.size)
        return UsageReport(
            from = from,
            to = to,
            totalMs = merged.sumOf { it.ms },
            apps = apps,
            days = days,
            hourMin = hourMs.map { it / 60_000f / activeDays },
            unlocks = unlocksByDay.values.sum(),
            screenOns = screenByDay.values.sum(),
            drainTotalPct = drain?.totalPct,
            drainIdlePct = drain?.idlePct,
        )
    }
}
