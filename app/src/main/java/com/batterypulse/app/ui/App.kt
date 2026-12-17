package com.batterypulse.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batterypulse.app.R
import com.batterypulse.app.monitor.MonitorService
import com.batterypulse.app.monitor.MonitorState
import com.batterypulse.app.monitor.SetupCheck
import kotlinx.coroutines.launch

@Composable
fun AppRoot(vm: MainVM) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val live by MonitorState.flow.collectAsStateWithLifecycle()
    val onMessage: (String) -> Unit = { m -> scope.launch { snack.showSnackbar(m) } }

    // On Android 13+ ask for the notification permission, then start regardless of the answer.
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.settings.askedNotif = true
        MonitorService.start(ctx)
    }
    val startMonitoring: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            MonitorService.start(ctx)
        }
    }
    val onToggle: () -> Unit = {
        if (live.running) MonitorService.stop(ctx) else startMonitoring()
    }

    // First launch: start tracking right away, a battery log is useless if nobody starts it.
    LaunchedEffect(Unit) {
        if (!vm.settings.firstRunDone) {
            vm.settings.firstRunDone = true
            if (!live.running) startMonitoring()
        }
        // Once, right after the first start: show what still has to be allowed (notifications first).
        if (!vm.settings.setupShown) {
            vm.settings.setupShown = true
            if (SetupCheck.read(ctx).missing > 0) showSetup = true
        }
    }
    BackHandler(enabled = showSetup) { showSetup = false }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                val colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer)
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0; showSetup = false }, colors = colors,
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_dashboard)) }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1; showSetup = false }, colors = colors,
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_history)) }
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2; showSetup = false }, colors = colors,
                    icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_reports)) }
                )
                NavigationBarItem(
                    selected = tab == 3, onClick = { tab = 3; showSetup = false }, colors = colors,
                    icon = { Icon(AppsIcon, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_apps)) }
                )
                NavigationBarItem(
                    selected = tab == 4, onClick = { tab = 4; showSetup = false }, colors = colors,
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) }
                )
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            if (showSetup) {
                SetupScreen(vm) { showSetup = false }
            } else {
                when (tab) {
                    0 -> DashboardScreen(vm, onToggle) { showSetup = true }
                    1 -> HistoryScreen(vm, onMessage)
                    2 -> ReportsScreen(vm, onMessage)
                    3 -> AppsScreen(vm, onMessage)
                    else -> SettingsScreen(vm, onMessage) { showSetup = true }
                }
            }
        }
    }
}

/** The "apps" grid icon (not part of the core icon set). */
private val AppsIcon: ImageVector = ImageVector.Builder(
    name = "Apps", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
).path(fill = SolidColor(Color.Black)) {
    for (x in listOf(4f, 10f, 16f)) {
        for (y in listOf(4f, 10f, 16f)) {
            moveTo(x, y)
            horizontalLineToRelative(4f)
            verticalLineToRelative(4f)
            horizontalLineToRelative(-4f)
            close()
        }
    }
}.build()
