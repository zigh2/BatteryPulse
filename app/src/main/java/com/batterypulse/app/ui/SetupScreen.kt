package com.batterypulse.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batterypulse.app.R
import com.batterypulse.app.data.Fmt
import com.batterypulse.app.monitor.BatteryReader
import com.batterypulse.app.monitor.KeepAlive
import com.batterypulse.app.monitor.KeepAliveAdmin
import com.batterypulse.app.monitor.MonitorService
import com.batterypulse.app.monitor.MonitorState
import com.batterypulse.app.monitor.Oem
import com.batterypulse.app.monitor.SetupCheck
import com.batterypulse.app.monitor.SetupState
import com.batterypulse.app.monitor.UsageCollector
import kotlinx.coroutines.delay

/** Re-reads what is allowed every 1.5 s, so the checklist reacts when the user comes back from a system screen. */
@Composable
fun rememberSetupState(): State<SetupState> {
    val ctx = LocalContext.current
    return produceState(SetupCheck.read(ctx)) {
        while (true) {
            delay(1500)
            value = SetupCheck.read(ctx)
        }
    }
}

/** Red card on the start page: something needed for reliable tracking is not allowed yet. */
@Composable
fun SetupBanner(count: Int, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(16.dp)
    ) {
        Text(
            stringResource(R.string.setup_banner, count), style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer
        )
        Text(
            stringResource(R.string.setup_banner_text), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(top = 4.dp)
        )
        FilledTonalButton(onClick = onOpen, modifier = Modifier.padding(top = 10.dp)) {
            Text(stringResource(R.string.setup_open))
        }
    }
}

private fun openNotificationSettings(ctx: Context, channelBlocked: Boolean) {
    val intent = if (channelBlocked && Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, MonitorService.CHANNEL_ID)
    } else {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    }
    try {
        ctx.startActivity(intent)
    } catch (_: Exception) {
        Oem.openAppDetails(ctx)
    }
}

private fun requestIgnoreBatteryOptimisation(ctx: Context) {
    try {
        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
    } catch (_: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
            Oem.openAppDetails(ctx)
        }
    }
}

@Composable
private fun SetupItem(title: String, desc: String, status: String, statusColor: Color, actions: @Composable () -> Unit) {
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Text(status, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = statusColor)
        }
        Text(
            desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        actions()
    }
}

@Composable
private fun ButtonRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Everything that keeps tracking alive, with the state of each part and a button to fix it. */
@Composable
fun SetupScreen(vm: MainVM, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val st by rememberSetupState()
    val live by MonitorState.flow.collectAsStateWithLifecycle()
    val cap by vm.capacity.collectAsStateWithLifecycle()
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    var oemDone by remember { mutableStateOf(vm.settings.oemDone) }
    var editCapacity by remember { mutableStateOf(false) }
    val detectedMah = remember { BatteryReader.designCapacityMah(ctx) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    val okColor = Brand.Charge
    val badColor = Brand.Hot
    val ok = stringResource(R.string.setup_ok)
    val missing = stringResource(R.string.setup_missing)

    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !st.notifPermission) {
            val activity = ctx as? Activity
            val canAsk = !vm.settings.askedNotif ||
                activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
            if (canAsk) {
                vm.settings.askedNotif = true
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        openNotificationSettings(ctx, st.channelBlocked)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClose) { Text(stringResource(R.string.action_done)) }
            }
        }
        item {
            Text(
                stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (st.missing == 0) {
            item {
                Text(
                    stringResource(R.string.setup_all_ok), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, color = okColor
                )
            }
        }

        // ---- notifications (the most important one)
        item {
            SetupItem(
                stringResource(R.string.setup_notif_title),
                stringResource(R.string.setup_notif_desc) + if (st.notifPermission && !st.notificationsOk) "\n" + stringResource(R.string.setup_notif_blocked) else "",
                if (st.notificationsOk) ok else missing, if (st.notificationsOk) okColor else badColor
            ) {
                if (!st.notificationsOk) {
                    ButtonRow {
                        FilledTonalButton(onClick = { allowNotifications() }) {
                            Text(stringResource(if (st.notifPermission) R.string.setup_notif_settings else R.string.setup_notif_allow))
                        }
                    }
                }
            }
        }

        // ---- battery optimisation
        item {
            SetupItem(
                stringResource(R.string.setup_battery_title), stringResource(R.string.setup_battery_desc),
                if (st.batteryUnrestricted) ok else missing, if (st.batteryUnrestricted) okColor else badColor
            ) {
                if (!st.batteryUnrestricted) {
                    ButtonRow {
                        FilledTonalButton(onClick = { requestIgnoreBatteryOptimisation(ctx) }) {
                            Text(stringResource(R.string.setup_battery_allow))
                        }
                    }
                }
            }
        }

        // ---- background restriction (only shown when it is on)
        if (st.backgroundRestricted) {
            item {
                SetupItem(
                    stringResource(R.string.setup_bg_title), stringResource(R.string.setup_bg_desc), missing, badColor
                ) {
                    ButtonRow {
                        FilledTonalButton(onClick = { Oem.openAppDetails(ctx) }) { Text(stringResource(R.string.setup_open_app)) }
                    }
                }
            }
        }

        // ---- the phone maker's own cleaner (cannot be detected, so the user confirms it)
        if (st.oemAggressive) {
            item {
                SetupItem(
                    stringResource(R.string.setup_oem_title, Build.MANUFACTURER ?: ""), stringResource(R.string.setup_oem_desc),
                    if (oemDone) ok else stringResource(R.string.setup_manual), if (oemDone) okColor else badColor
                ) {
                    ButtonRow {
                        FilledTonalButton(onClick = { if (!Oem.openAutostart(ctx)) Oem.openAppDetails(ctx) }) {
                            Text(stringResource(R.string.setup_oem_open))
                        }
                        if (!oemDone) {
                            OutlinedButton(onClick = {
                                vm.settings.oemDone = true
                                oemDone = true
                            }) { Text(stringResource(R.string.setup_oem_done)) }
                        }
                    }
                }
            }
        }

        // ---- optional device administrator
        item {
            SetupItem(
                stringResource(R.string.setup_admin_title), stringResource(R.string.setup_admin_desc),
                if (st.deviceAdmin) ok else stringResource(R.string.setup_optional),
                if (st.deviceAdmin) okColor else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                ButtonRow {
                    if (st.deviceAdmin) {
                        OutlinedButton(onClick = { KeepAliveAdmin.remove(ctx) }) { Text(stringResource(R.string.setup_admin_remove)) }
                    } else {
                        FilledTonalButton(onClick = {
                            try {
                                adminLauncher.launch(KeepAliveAdmin.requestIntent(ctx, ctx.getString(R.string.setup_admin_explain)))
                            } catch (_: Exception) {
                                Oem.openAppDetails(ctx)
                            }
                        }) { Text(stringResource(R.string.setup_admin_enable)) }
                    }
                }
            }
        }

        // ---- optional: usage access for the Apps tab
        item {
            SetupItem(
                stringResource(R.string.setup_usage_title), stringResource(R.string.setup_usage_desc),
                if (st.usageAccess) ok else stringResource(R.string.setup_optional),
                if (st.usageAccess) okColor else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                if (!st.usageAccess) {
                    ButtonRow {
                        FilledTonalButton(onClick = { UsageCollector.openAccessSettings(ctx) }) {
                            Text(stringResource(R.string.apps_perm_button))
                        }
                    }
                }
            }
        }

        // ---- battery capacity typed by hand
        item {
            SetupItem(
                stringResource(R.string.setup_cap_title), stringResource(R.string.setup_cap_desc),
                if (settings.designMah > 0) "${settings.designMah} mAh" else Fmt.mah(cap.designMah),
                MaterialTheme.colorScheme.onSurface
            ) {
                ButtonRow {
                    FilledTonalButton(onClick = { editCapacity = true }) { Text(stringResource(R.string.action_edit)) }
                }
            }
        }

        // ---- tracking status and restart
        item {
            val statusText = when {
                !live.running && !vm.settings.monitoring -> stringResource(R.string.setup_track_off)
                st.trackingStale -> stringResource(R.string.setup_track_stale, Fmt.duration(ctx, st.heartbeatAgeMs))
                else -> stringResource(R.string.setup_track_ok, Fmt.duration(ctx, st.heartbeatAgeMs))
            }
            SetupItem(
                stringResource(R.string.setup_track_title), statusText,
                if (live.running && !st.trackingStale) ok else missing, if (live.running && !st.trackingStale) okColor else badColor
            ) {
                ButtonRow {
                    FilledTonalButton(onClick = {
                        vm.settings.monitoring = true
                        KeepAlive.tryStart(ctx)
                    }) { Text(stringResource(R.string.setup_track_restart)) }
                }
            }
        }

        item {
            Panel {
                SectionTitle(stringResource(R.string.setup_how_title))
                Text(
                    stringResource(R.string.setup_how_desc), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    if (editCapacity) {
        DesignCapacityDialog(
            current = settings.designMah, detected = detectedMah,
            onSave = { v ->
                vm.settings.update { it.copy(designMah = v) }
                editCapacity = false
            },
            onDismiss = { editCapacity = false }
        )
    }
}
