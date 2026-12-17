package com.batterypulse.app.monitor

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.batterypulse.app.BatteryPulseApp
import com.batterypulse.app.data.AppUsage
import com.batterypulse.app.data.DAY_MS
import com.batterypulse.app.data.SettingsStore
import com.batterypulse.app.data.Store
import com.batterypulse.app.data.UsageEv
import com.batterypulse.app.data.UsageEvType
import java.util.concurrent.Executors

/**
 * Reads which app was on the screen, from Android's usage statistics, and keeps it in BatteryPulse's own database
 * (the system only keeps about a week). Needs the "usage access" permission, which the user grants in system settings;
 * it is unrelated to the optional device-administrator role. Nothing leaves the phone.
 */
object UsageCollector {

    /** Read the events again after this long (the service tick and the watchdog both call [syncIfDue]). */
    private const val EVERY_MS = 15 * 60_000L

    /** The first read goes back as far as the system still remembers events (about a week). */
    private const val FIRST_LOOKBACK_MS = 7 * DAY_MS

    private val worker = Executors.newSingleThreadExecutor()

    fun hasAccess(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (_: Throwable) {
        false
    }

    /** Opens the system screen where the user allows usage access for this app (or the list of apps as a fallback). */
    fun openAccessSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        } catch (_: Throwable) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (_: Throwable) {
                Oem.openAppDetails(ctx)
            }
        }
    }

    /** Reads new events in the background when the last read is older than 15 minutes. */
    fun syncIfDue(ctx: Context) {
        val app = ctx.applicationContext as? BatteryPulseApp ?: return
        if (!app.settings.usageEnabled) return
        if (System.currentTimeMillis() - app.settings.usageLastTs < EVERY_MS) return
        syncAsync(ctx)
    }

    fun syncAsync(ctx: Context) {
        val app = ctx.applicationContext as? BatteryPulseApp ?: return
        worker.execute {
            try {
                sync(ctx.applicationContext, app.store, app.settings)
            } catch (_: Throwable) {
            }
        }
    }

    /** Reads the events since the last read and stores them. Returns false when nothing could be read. */
    @Synchronized
    fun sync(ctx: Context, store: Store, settings: SettingsStore, now: Long = System.currentTimeMillis()): Boolean {
        if (!settings.usageEnabled || !hasAccess(ctx)) return false
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return false
        var from = settings.usageLastTs
        if (from <= 0L) from = now - FIRST_LOOKBACK_MS
        if (now - from < 20_000L) return false

        val events = ArrayList<UsageEv>()
        val result = usm.queryEvents(from, now)
        val e = UsageEvents.Event()
        while (result.hasNextEvent()) {
            result.getNextEvent(e)
            val t = e.eventType
            if (t == UsageEvType.RESUME || t == UsageEvType.PAUSE || t == UsageEvType.SCREEN_ON ||
                t == UsageEvType.SCREEN_OFF || t == UsageEvType.LOCK || t == UsageEvType.UNLOCK
            ) {
                events.add(UsageEv(e.timeStamp, t, e.packageName ?: ""))
            }
        }
        val openPkg = settings.usageOpenPkg.ifBlank { null }
        val openStart = if (settings.usageOpenStart > 0L) settings.usageOpenStart else from
        val r = AppUsage.buildSpans(events, openPkg, openStart, now)
        store.insertUsage(r.spans, r.marks)
        settings.usageLastTs = now
        settings.usageOpenPkg = r.openPkg ?: ""
        settings.usageOpenStart = r.openStart
        return true
    }
}
