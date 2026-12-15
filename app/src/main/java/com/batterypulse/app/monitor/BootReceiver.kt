package com.batterypulse.app.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.batterypulse.app.BatteryPulseApp

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as BatteryPulseApp
        if (!app.settings.monitoring) return
        if (app.settings.state.value.resumeOnBoot) {
            KeepAlive.tryStart(context)
            KeepAlive.arm(context)
        } else {
            // The user chose not to resume by itself: remove the safety nets so they do not start it anyway.
            KeepAlive.disarm(context)
        }
    }
}
