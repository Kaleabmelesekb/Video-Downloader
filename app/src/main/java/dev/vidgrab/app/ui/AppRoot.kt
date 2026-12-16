package dev.vidgrab.app.ui

import android.Manifest
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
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

private class TabDef(val label: String, val on: ImageVector, val off: ImageVector, val index: Int)

private val tabs = listOf(
    TabDef("Home", Icons.Rounded.Home, Icons.Outlined.Home, 0),
    TabDef("Shorts", Icons.Rounded.PlayCircle, Icons.Outlined.PlayCircle, 4),
    TabDef("My Files", Icons.Rounded.Folder, Icons.Outlined.Folder, 2),
    TabDef("Me", Icons.Rounded.Person, Icons.Outlined.Person, 3),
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
    BackHandler(
        enabled = vm.tab != 0 || vm.analyze !is AnalyzeState.Idle || vm.audioOpen || vm.detail != null || vm.searchOpen || vm.searchQuery != null,
    ) {
        when {
            vm.audioOpen -> vm.audioOpen = false
            vm.analyze !is AnalyzeState.Idle -> vm.dismissAnalyze()
            vm.tab == 0 && vm.searchOpen -> vm.searchOpen = false
            vm.tab == 0 && vm.detail != null -> vm.closeDetail()
            vm.tab == 0 && vm.searchQuery != null -> vm.clearSearch()
            vm.tab == 3 && vm.meSub != null -> vm.meSub = null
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
            if (!wide) FloatingNav(vm.tab, activeCount) { vm.tab = it }
            }
        },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            if (wide) NavigationRail(Modifier.fillMaxHeight()) {
                tabs.forEachIndexed { i, t ->
                    NavigationRailItem(
                        selected = vm.tab == t.index, onClick = { vm.tab = t.index },
                        icon = { TabIcon(t, vm.tab == t.index, if (t.index == 2) activeCount else 0) },
                        label = { Text(t.label) },
                    )
                }
            }
            Row(Modifier.weight(1f).fillMaxSize()) {
                when (vm.tab) {
                    0 -> when {
                        vm.searchOpen -> SearchScreen(vm)
                        vm.detail != null -> DetailScreen(vm)
                        else -> HomeScreen(vm)
                    }
                    1 -> BrowserScreen(vm, web)
                    2 -> DownloadsScreen(vm)
                    4 -> ShortsScreen(vm)
                    else -> MeScreen(vm)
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
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    if (badge > 0) BadgedBox(badge = { Badge { Text("$badge") } }) { Icon(if (selected) t.on else t.off, t.label, tint = tint) }
    else Icon(if (selected) t.on else t.off, t.label, tint = tint)
}

/** The rounded bar that floats above the bottom edge: icon over a small label, the open page in the accent colour. */
@Composable
private fun FloatingNav(selected: Int, activeCount: Int, onPick: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 10.dp, tonalElevation = 2.dp) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, t ->
                    val on = selected == t.index
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { onPick(t.index) }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TabIcon(t, on, if (t.index == 2) activeCount else 0)
                        Text(
                            t.label.uppercase(), fontSize = 10.sp, maxLines = 1,
                            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
