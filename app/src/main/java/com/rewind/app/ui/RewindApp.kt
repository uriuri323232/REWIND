package com.rewind.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.rewind.app.domain.models.AppSettings
import com.rewind.app.domain.models.ThemeMode
import com.rewind.app.ui.backups.BackupsScreen
import com.rewind.app.ui.components.LogoMark
import com.rewind.app.ui.components.RewindIcons
import com.rewind.app.ui.dashboard.DashboardScreen
import com.rewind.app.ui.folders.FoldersScreen
import com.rewind.app.ui.settings.SettingsScreen
import com.rewind.app.ui.theme.RewindTheme
import com.rewind.app.ui.timeline.TimelineScreen
import com.rewind.app.ui.versions.FileDetailScreen
import com.rewind.app.ui.versions.VersionsScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("dashboard", "בית", RewindIcons.Home),
    Tab("timeline", "ציר זמן", RewindIcons.History),
    Tab("folders", "תיקיות", RewindIcons.Folder),
    Tab("versions", "גרסאות", RewindIcons.Layers),
    Tab("backups", "גיבויים", RewindIcons.Storage)
)

@Composable
fun RewindApp(vm: RewindViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings
    RewindTheme(s?.themeMode ?: ThemeMode.SYSTEM) {
        // האפליקציה בעברית: RTL קבוע, בלי תלות בשפת המכשיר.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                if (s == null) SplashScreen() else MainScaffold(vm, s)
            }
        }
    }
}

// מוצג רק עד שההגדרות נטענו בפועל (אלפיות שנייה). בלי השהיות מלאכותיות.
@Composable
private fun SplashScreen() {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        LogoMark(96.dp)
        Spacer(Modifier.height(20.dp))
        Text("REWIND", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("כל שינוי נשמר. תמיד אפשר לחזור.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MainScaffold(vm: RewindViewModel, settings: AppSettings) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val pickFolder = rememberFolderPicker { vm.addFolder(it) }
    val comingSoon = { vm.notify("התכונה הזו תתווסף בשלב הבא") }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    fun go(r: String) = nav.navigate(r) {
        popUpTo("dashboard") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route, onClick = { go(t.route) },
                            icon = { Icon(t.icon, t.label) }, label = { Text(t.label) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        NavHost(nav, startDestination = "dashboard", modifier = Modifier.padding(pad)) {
            composable("dashboard") {
                DashboardScreen(vm, settings, { nav.navigate("settings") }, { go("timeline") }, pickFolder, comingSoon)
            }
            composable("timeline") { TimelineScreen(vm) }
            composable("folders") { FoldersScreen(vm, pickFolder) }
            composable("versions") { VersionsScreen(vm) { nav.navigate("file/$it") } }
            composable("backups") { BackupsScreen(vm, comingSoon) }
            composable("settings") { SettingsScreen(vm, settings, { nav.popBackStack() }, { vm.notify(it) }) }
            composable("file/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                FileDetailScreen(vm, it.arguments?.getLong("id") ?: 0L) { nav.popBackStack() }
            }
        }
    }
}

@Composable
private fun rememberFolderPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onPicked(uri)
    }
    return { launcher.launch(null) }
}
