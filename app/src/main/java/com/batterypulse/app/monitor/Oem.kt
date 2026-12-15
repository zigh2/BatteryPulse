package com.batterypulse.app.monitor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Many phone makers add their own "autostart" / "app launch" screens that kill background apps even when Android's own
 * battery optimisation is off. There is no API for them, so this opens the known screens and falls back to the app's page.
 */
object Oem {

    private val aggressive = setOf(
        "xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "realme", "oneplus", "vivo", "iqoo",
        "samsung", "meizu", "asus", "tecno", "infinix", "itel", "nubia", "zte",
    )

    private fun brand(): String = (Build.MANUFACTURER ?: "").lowercase()

    /** True for makers whose Android is known to stop background apps aggressively. */
    fun isAggressive(): Boolean = brand() in aggressive

    private fun component(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))

    private fun candidates(): List<Intent> = when (brand()) {
        "xiaomi", "redmi", "poco" -> listOf(
            component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        )
        "huawei", "honor" -> listOf(
            component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        )
        "oppo", "realme", "oneplus" -> listOf(
            component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            component("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        )
        "vivo", "iqoo" -> listOf(
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
        )
        "samsung" -> listOf(
            component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        )
        "asus" -> listOf(
            component("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
            component("com.asus.mobilemanager", "com.asus.mobilemanager.powersaver.PowerSaverSettings"),
        )
        "meizu" -> listOf(component("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"))
        "tecno", "infinix", "itel" -> listOf(
            component("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            component("com.itel.autobootmanager", "com.itel.autobootmanager.activity.AutoBootMgrActivity"),
        )
        else -> emptyList()
    }

    /** Opens the maker's autostart screen when one is known and present. Returns false when nothing opened. */
    fun openAutostart(ctx: Context): Boolean {
        for (intent in candidates()) {
            try {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    /** The system page of this app (Battery, Notifications, Permissions...). */
    fun openAppDetails(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
        }
    }
}
