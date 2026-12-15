package dev.vidgrab.app.ui

import android.Manifest
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vidgrab.app.data.Downloads

private class TabDef(val label: String, val on: ImageVector, val off: ImageVector)

private val tabs = listOf(
    TabDef("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    TabDef("Browser", Icons.Rounded.Language, Icons.Outlined.Language),
    TabDef("Downloads", Icons.Rounded.Download, Icons.Outlined.Download),
    TabDef("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

@Composable
fun AppRoot(vm: AppVm, web: WebView) {
    val snack = SnackbarHostState()
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val tasks by Downloads.tasks.collectAsStateWithLifecycle()
    val activeCount = tasks.count { it.active }

    // Android 13 and newer ask before showing the progress notification.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snack.showSnackbar(it)
            vm.message = null
        }
    }
    BackHandler(enabled = vm.tab != 0 || vm.analyze !is AnalyzeState.Idle || vm.audioOpen || vm.detail != null) {
        when {
            vm.audioOpen -> vm.audioOpen = false
            vm.analyze !is AnalyzeState.Idle -> vm.dismissAnalyze()
            vm.tab == 0 && vm.detail != null -> vm.closeDetail()
            vm.tab == 1 && web.canGoBack() -> web.goBack()
            else -> vm.tab = 0
        }
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Column {
            if (!vm.audioOpen) MiniPlayer(onOpen = { vm.audioOpen = true })
            if (!wide) NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = vm.tab == i, onClick = { vm.tab = i },
                        icon = { TabIcon(t, vm.tab == i, if (i == 2) activeCount else 0) },
                        label = { Text(t.label) },
                    )
                }
            }
            }
        },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            if (wide) NavigationRail(Modifier.fillMaxHeight()) {
                tabs.forEachIndexed { i, t ->
                    NavigationRailItem(
                        selected = vm.tab == i, onClick = { vm.tab = i },
                        icon = { TabIcon(t, vm.tab == i, if (i == 2) activeCount else 0) },
                        label = { Text(t.label) },
                    )
                }
            }
            Row(Modifier.weight(1f).fillMaxSize()) {
                when (vm.tab) {
                    0 -> if (vm.detail != null) DetailScreen(vm) else HomeScreen(vm)
                    1 -> BrowserScreen(vm, web)
                    2 -> DownloadsScreen(vm)
                    else -> SettingsScreen(vm)
                }
            }
        }
    }
    if (vm.audioOpen) AudioPlayerScreen(onClose = { vm.audioOpen = false })
    }
    AnalyzeSheet(vm)
}

@Composable
private fun TabIcon(t: TabDef, selected: Boolean, badge: Int) {
    if (badge > 0) BadgedBox(badge = { Badge { Text("$badge") } }) { Icon(if (selected) t.on else t.off, t.label) }
    else Icon(if (selected) t.on else t.off, t.label)
}
