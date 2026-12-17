package com.batterypulse.app.monitor

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.batterypulse.app.BatteryPulseApp

/**
 * Safety nets that bring the tracking service back when the system or a vendor "cleaner" stops it.
 * The service itself is a sticky foreground service; on top of that this object arms
 *  - an inexact alarm every ~10 minutes (also set a few seconds ahead when the app is swiped away), and
 *  - a persisted periodic job (every ~15 minutes, survives reboots).
 * Both only restart the service when it should be running and no heartbeat was written for a while.
 */
object KeepAlive {

    const val ACTION_WATCHDOG = "com.batterypulse.app.WATCHDOG"
    private const val ALARM_REQUEST = 4101
    private const val JOB_ID = 4102
    private const val ALARM_EVERY_MS = 10 * 60_000L
    private const val JOB_EVERY_MS = 15 * 60_000L

    /** No heartbeat for this long while the service should be running means it is stuck or dead. */
    const val STALE_MS = 3 * 60_000L

    /**
     * Starts the tracking service and never throws: from the background Android 12+ only allows this for apps
     * that are excluded from battery optimisation, and refuses (with an exception) for everyone else.
     */
    fun tryStart(ctx: Context): Boolean = try {
        MonitorService.start(ctx)
        true
    } catch (_: Throwable) {
        false
    }

    /** Arms every safety net. Safe to call again and again. */
    fun arm(ctx: Context) {
        scheduleAlarm(ctx, ALARM_EVERY_MS)
        scheduleJob(ctx)
    }

    /** Removes the alarm and the job (monitoring was stopped on purpose). */
    fun disarm(ctx: Context) {
        try {
            ctx.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(ctx))
        } catch (_: Throwable) {
        }
        try {
            ctx.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        } catch (_: Throwable) {
        }
    }

    fun scheduleAlarm(ctx: Context, delayMs: Long) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            // Inexact on purpose: needs no special permission and is allowed while the phone is dozing.
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs, alarmIntent(ctx)
            )
        } catch (_: Throwable) {
        }
    }

    private fun scheduleJob(ctx: Context) {
        try {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, WatchdogJobService::class.java))
                .setPeriodic(JOB_EVERY_MS)
                .setPersisted(true)
                .build()
            js.schedule(job)
        } catch (_: Throwable) {
        }
    }

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, ALARM_REQUEST, Intent(ctx, WatchdogReceiver::class.java).setAction(ACTION_WATCHDOG),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** True when monitoring is meant to run but the service is not running or has stopped writing heartbeats. */
    fun needsRestart(ctx: Context, now: Long = System.currentTimeMillis()): Boolean {
        val settings = (ctx.applicationContext as BatteryPulseApp).settings
        if (!settings.monitoring) return false
        val stale = now - settings.lastHeartbeat > STALE_MS
        return !MonitorState.flow.value.running || stale
    }

    /** What the alarm and the job do each time they fire. Returns true when a restart was attempted. */
    fun check(ctx: Context): Boolean {
        val settings = (ctx.applicationContext as BatteryPulseApp).settings
        if (!settings.monitoring) {
            disarm(ctx)
            return false
        }
        UsageCollector.syncIfDue(ctx)
        if (needsRestart(ctx)) {
            tryStart(ctx)
            return true
        }
        return false
    }
}

/** Fired by the watchdog alarm: restart the service if needed and set the next alarm. */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        KeepAlive.check(context)
        val settings = (context.applicationContext as BatteryPulseApp).settings
        if (settings.monitoring) KeepAlive.arm(context)
    }
}

/** Periodic job (persisted across reboots) that does the same check as the alarm. */
class WatchdogJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        KeepAlive.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}
