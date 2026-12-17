package com.batterypulse.app.monitor

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import com.batterypulse.app.BatteryPulseApp

/** What is and is not allowed for the tracking service right now. */
data class SetupState(
    /** The runtime notification permission (Android 13+); always true below that. */
    val notifPermission: Boolean = true,
    /** Notifications of the app as a whole are switched on in system settings. */
    val notifEnabled: Boolean = true,
    /** The tracking notification channel was switched off by the user. */
    val channelBlocked: Boolean = false,
    val batteryUnrestricted: Boolean = true,
    val backgroundRestricted: Boolean = false,
    val deviceAdmin: Boolean = false,
    /** The maker is known for stopping background apps, so its autostart screen should be checked. */
    val oemAggressive: Boolean = false,
    /** The user confirmed they already enabled the maker's autostart / app-launch option. */
    val oemDone: Boolean = false,
    /** The "usage access" permission for the Apps tab (optional). */
    val usageAccess: Boolean = false,
    /** True when the service should be running but has stopped writing heartbeats. */
    val trackingStale: Boolean = false,
    /** Milliseconds since the last heartbeat, 0 when none was ever written. */
    val heartbeatAgeMs: Long = 0L,
) {
    /** Notifications work: permission, app switch and channel. */
    val notificationsOk: Boolean get() = notifPermission && notifEnabled && !channelBlocked

    /** Items that must be fixed for reliable tracking (notifications, battery, background restriction). */
    val criticalMissing: Int
        get() = (if (notificationsOk) 0 else 1) + (if (batteryUnrestricted) 0 else 1) + (if (backgroundRestricted) 1 else 0)

    /** Everything the start page warns about, critical items plus the maker's autostart screen. */
    val missing: Int get() = criticalMissing + (if (oemAggressive && !oemDone) 1 else 0)
}

object SetupCheck {

    fun read(ctx: Context): SetupState {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val app = ctx.applicationContext as? BatteryPulseApp

        val permission = Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val enabled = try { nm?.areNotificationsEnabled() ?: true } catch (_: Throwable) { true }
        val blocked = try {
            nm?.getNotificationChannel(MonitorService.CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        } catch (_: Throwable) {
            false
        }
        val unrestricted = try { pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true } catch (_: Throwable) { true }
        val restricted = try { Build.VERSION.SDK_INT >= 28 && am?.isBackgroundRestricted == true } catch (_: Throwable) { false }

        val now = System.currentTimeMillis()
        val hb = app?.settings?.lastHeartbeat ?: 0L
        val monitoring = app?.settings?.monitoring ?: false
        return SetupState(
            notifPermission = permission,
            notifEnabled = enabled,
            channelBlocked = blocked,
            batteryUnrestricted = unrestricted,
            backgroundRestricted = restricted,
            deviceAdmin = KeepAliveAdmin.isActive(ctx),
            oemAggressive = Oem.isAggressive(),
            oemDone = app?.settings?.oemDone ?: false,
            usageAccess = UsageCollector.hasAccess(ctx),
            trackingStale = monitoring && hb > 0L && now - hb > KeepAlive.STALE_MS,
            heartbeatAgeMs = if (hb > 0L) (now - hb).coerceAtLeast(0L) else 0L,
        )
    }
}
