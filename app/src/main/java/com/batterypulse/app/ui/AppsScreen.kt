package com.batterypulse.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batterypulse.app.R
import com.batterypulse.app.data.AppStat
import com.batterypulse.app.data.Fmt
import com.batterypulse.app.data.HOUR_MS
import com.batterypulse.app.data.UsageReport
import com.batterypulse.app.export.Exporter
import com.batterypulse.app.monitor.UsageCollector
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Re-checks the usage-access permission every 1.5 s, so the screen reacts when the user comes back from system settings. */
@Composable
fun rememberUsageAccess(): State<Boolean> {
    val ctx = LocalContext.current
    return produceState(UsageCollector.hasAccess(ctx)) {
        while (true) {
            delay(1500)
            value = UsageCollector.hasAccess(ctx)
        }
    }
}

private fun pct1(v: Double): String = String.format(Locale.US, "%.1f %%", v)

/** Which apps were used, for how long, when, and roughly how much battery each one cost. */
@Composable
fun AppsScreen(vm: MainVM, onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val permitted by rememberUsageAccess()
    val range by vm.usageRange.collectAsStateWithLifecycle()
    val report by vm.usage.collectAsStateWithLifecycle()
    val selected by vm.selectedApp.collectAsStateWithLifecycle()
    val detail by vm.appDetail.collectAsStateWithLifecycle()
    var tracking by remember { mutableStateOf(vm.settings.usageEnabled) }
    var confirmClear by remember { mutableStateOf(false) }

    // Read fresh events whenever this screen is opened or the permission has just been granted.
    LaunchedEffect(permitted) {
        if (permitted) UsageCollector.syncAsync(ctx)
    }
    BackHandler(enabled = selected != null) { vm.selectedApp.value = null }

    val pkg = selected
    if (pkg != null) {
        AppDetail(pkg, detail, report, onBack = { vm.selectedApp.value = null })
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(stringResource(R.string.apps_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        if (!permitted) {
            item {
                Panel {
                    SectionTitle(stringResource(R.string.apps_perm_title))
                    Text(
                        stringResource(R.string.apps_perm_desc), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
                    )
                    FilledTonalButton(
                        onClick = { UsageCollector.openAccessSettings(ctx) },
                        modifier = Modifier.padding(top = 12.dp)
                    ) { Text(stringResource(R.string.apps_perm_button)) }
                }
            }
        } else {
            item {
                ChipRow(
                    listOf(
                        stringResource(R.string.range_today), stringResource(R.string.range_7d),
                        stringResource(R.string.range_30d), stringResource(R.string.range_all)
                    ),
                    range, { vm.usageRange.value = it }
                )
            }
            val r = report
            if (r == null || r.isEmpty) {
                item {
                    Panel {
                        Text(
                            stringResource(R.string.apps_no_data), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val activeDays = r.days.count { it.ms > 0L }.coerceAtLeast(1)
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCard(
                            stringResource(R.string.apps_stat_time), Fmt.duration(ctx, r.totalMs), Brand.Charge,
                            Modifier.weight(1f), sub = stringResource(R.string.apps_stat_per_day, Fmt.duration(ctx, r.totalMs / activeDays))
                        )
                        StatCard(stringResource(R.string.apps_stat_unlocks), r.unlocks.toString(), Brand.Discharge, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCard(stringResource(R.string.apps_stat_apps), r.apps.size.toString(), Brand.Blue, Modifier.weight(1f))
                        StatCard(stringResource(R.string.apps_stat_screen_on), r.screenOns.toString(), Brand.Screen, Modifier.weight(1f))
                    }
                }
                item {
                    Panel {
                        SectionTitle(stringResource(R.string.apps_sec_daily))
                        val days = r.days.takeLast(14)
                        BarChart(
                            values = days.map { it.ms / HOUR_MS.toFloat() },
                            labels = days.map { Fmt.dayShort(it.dayStart) },
                            color = Brand.Charge,
                            modifier = Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp),
                            valueLabel = { String.format(Locale.US, "%.1f", it) }
                        )
                    }
                }
                item {
                    Panel {
                        SectionTitle(stringResource(R.string.apps_sec_hours))
                        BarChart(
                            values = r.hourMin, labels = List(24) { it.toString() }, color = Brand.Discharge,
                            modifier = Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp)
                        )
                    }
                }
                item {
                    Panel {
                        SectionTitle(stringResource(R.string.apps_sec_top))
                        val top = r.apps.take(25)
                        val maxMs = top.first().fgMs.coerceAtLeast(1L)
                        top.forEach { a ->
                            AppRow(
                                a, r.totalMs, maxMs,
                                onClick = { vm.selectedApp.value = a.pkg }
                            )
                        }
                    }
                }
                val drainApps = r.apps.filter { (it.drainPct ?: 0.0) > 0.0 }.sortedByDescending { it.drainPct }.take(15)
                if (drainApps.isNotEmpty()) {
                    item {
                        Panel {
                            SectionTitle(stringResource(R.string.apps_sec_drain))
                            val maxDrain = drainApps.first().drainPct ?: 1.0
                            drainApps.forEach { a ->
                                DrainRow(AppInfo.label(ctx, a.pkg), a.pkg, a.drainPct ?: 0.0, maxDrain)
                            }
                            r.drainIdlePct?.let { idle ->
                                KeyValue(stringResource(R.string.apps_drain_idle), pct1(idle))
                            }
                            r.drainTotalPct?.let { total ->
                                KeyValue(stringResource(R.string.apps_drain_total), pct1(total))
                            }
                            Text(
                                stringResource(R.string.apps_drain_hint), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
                item {
                    OutlinedButton(
                        onClick = {
                            val f = Exporter.csvApps(ctx, r) { p -> AppInfo.label(ctx, p) }
                            shareFile(ctx, f, "text/csv")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.apps_share_csv)) }
                }
            }

            // ---- settings of this feature
            item {
                Panel {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.apps_track_switch), style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = tracking, onCheckedChange = {
                            tracking = it
                            vm.settings.usageEnabled = it
                            if (it) UsageCollector.syncAsync(ctx)
                        })
                    }
                    Text(
                        stringResource(R.string.apps_track_desc), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
                    )
                    OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text(stringResource(R.string.apps_clear))
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.apps_clear)) },
            text = { Text(stringResource(R.string.apps_clear_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.store.clearUsage()
                    confirmClear = false
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

@Composable
private fun AppRow(a: AppStat, totalMs: Long, maxMs: Long, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val share = if (totalMs > 0L) a.fgMs.toDouble() / totalMs else 0.0
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(a.pkg, 40.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                AppInfo.label(ctx, a.pkg), style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Bar(a.fgMs.toFloat() / maxMs, Brand.Charge)
            Text(
                stringResource(R.string.apps_row_sub, Fmt.share(share), a.launches), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(Fmt.duration(ctx, a.fgMs), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DrainRow(label: String, pkg: String, drain: Double, maxDrain: Double) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg, 32.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Bar((drain / maxDrain).toFloat(), Brand.Hot)
        }
        Text(pct1(drain), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

/** A thin horizontal bar filled to [fraction] (0..1). */
@Composable
private fun Bar(fraction: Float, color: androidx.compose.ui.graphics.Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

/** Everything about one app over the chosen period. [detail] holds only this app's stretches, [overall] all apps. */
@Composable
private fun AppDetail(pkg: String, detail: UsageReport?, overall: UsageReport?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val stat = detail?.apps?.firstOrNull { it.pkg == pkg }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) }
                AppIcon(pkg, 48.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        AppInfo.label(ctx, pkg), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        if (stat == null || detail == null) {
            item {
                Panel {
                    Text(
                        stringResource(R.string.apps_no_data), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@LazyColumn
        }
        item {
            Panel {
                KeyValue(stringResource(R.string.apps_detail_total), Fmt.duration(ctx, stat.fgMs))
                val total = overall?.totalMs ?: 0L
                if (total > 0L) KeyValue(stringResource(R.string.apps_detail_share), Fmt.share(stat.fgMs.toDouble() / total))
                KeyValue(stringResource(R.string.apps_detail_opens), stat.launches.toString())
                KeyValue(stringResource(R.string.apps_detail_avg), Fmt.duration(ctx, stat.fgMs / stat.launches.coerceAtLeast(1)))
                KeyValue(stringResource(R.string.apps_detail_longest), Fmt.duration(ctx, stat.longestMs))
                KeyValue(stringResource(R.string.apps_detail_days), stat.activeDays.toString())
                KeyValue(stringResource(R.string.apps_detail_last), Fmt.dateTime(stat.lastUsedMs))
                val drain = stat.drainPct
                KeyValue(stringResource(R.string.apps_detail_drain), if (drain != null) pct1(drain) else "—")
                val hours = stat.fgMs / HOUR_MS.toDouble()
                KeyValue(
                    stringResource(R.string.apps_detail_drain_h),
                    if (drain != null && hours >= 0.1) pct1(drain / hours) else "—"
                )
            }
        }
        item {
            Panel {
                SectionTitle(stringResource(R.string.apps_sec_daily_min))
                val days = detail.days.takeLast(14)
                BarChart(
                    values = days.map { it.ms / 60_000f }, labels = days.map { Fmt.dayShort(it.dayStart) }, color = Brand.Charge,
                    modifier = Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp),
                    valueLabel = { it.roundToInt().toString() }
                )
            }
        }
        item {
            Panel {
                SectionTitle(stringResource(R.string.apps_sec_hours))
                BarChart(
                    values = detail.hourMin, labels = List(24) { it.toString() }, color = Brand.Discharge,
                    modifier = Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp)
                )
            }
        }
    }
}
