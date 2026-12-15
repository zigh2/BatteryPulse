package com.batterypulse.app.monitor

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Optional "device administrator" role. It asks for no policies at all and gives the app no power over the phone.
 * Its only effect is that Android then disables "Force stop" and "Uninstall" for the app in system settings until the
 * role is removed (from the app or from Settings > Security > Device admin apps).
 */
class KeepAliveAdminReceiver : DeviceAdminReceiver()

object KeepAliveAdmin {

    private fun component(ctx: Context) = ComponentName(ctx, KeepAliveAdminReceiver::class.java)

    private fun dpm(ctx: Context): DevicePolicyManager? = ctx.getSystemService(DevicePolicyManager::class.java)

    fun isActive(ctx: Context): Boolean = try {
        dpm(ctx)?.isAdminActive(component(ctx)) == true
    } catch (_: Throwable) {
        false
    }

    /** The system screen that asks the user to activate the role. */
    fun requestIntent(ctx: Context, explanation: String): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(ctx))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, explanation)

    fun remove(ctx: Context) {
        try {
            dpm(ctx)?.removeActiveAdmin(component(ctx))
        } catch (_: Throwable) {
        }
    }
}
