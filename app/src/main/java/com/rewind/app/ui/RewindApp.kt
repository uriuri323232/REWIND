package com.rewind.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.rewind.app.domain.models.AppSettings
import com.rewind.app.domain.models.ThemeMode
import com.rewind.app.ui.backups.BackupsScreen
import com.rewind.app.ui.components.LogoMark
import com.rewind.app.ui.components.OperationDialog
import com.rewind.app.ui.components.RewindIcons
import com.rewind.app.ui.dashboard.DashboardScreen
import com.rewind.app.ui.folders.FoldersScreen
import com.rewind.app.ui.guide.GuideScreen
import com.rewind.app.ui.guide.CreditBanner
import com.rewind.app.ui.restore.RestoreScreen
import com.rewind.app.ui.settings.SettingsScreen
import com.rewind.app.ui.storage.StorageScreen
import com.rewind.app.ui.theme.RewindTheme
import com.rewind.app.ui.timeline.TimelineScreen
import com.rewind.app.ui.versions.CompareScreen
import com.rewind.app.ui.versions.FileDetailScreen
import com.rewind.app.ui.versions.VersionsScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("dashboard", "בית", RewindIcons.Home),
    Tab("timeline", "ציר זמן", RewindIcons.History),
    Tab("folders", "תיקיות", RewindIcons.Folder),
    Tab("versions", "גרסאות", RewindIcons.Layers),
    Tab("restore", "שחזור", RewindIcons.Restore)
)

/** פעולות ניווט שמסכים צריכים, בלי לחשוף את ה-NavController עצמו. */
class Nav(
    val open: (String) -> Unit,
    val tab: (String) -> Unit,
    val back: () -> Unit,
    val pickFolder: () -> Unit
) {
    fun file(id: Long) = open("file/$id")
    fun compare(a: Long, b: Long) = open("compare/$a/$b")
    fun folderTimeline(id: Long) = open("folder_timeline/$id")
}

@Composable
fun RewindApp(vm: MainViewModel) {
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
        Spacer(Modifier.height(28.dp))
        CreditBanner(Modifier.padding(horizontal = 32.dp))
    }
}

@Composable
private fun MainScaffold(vm: MainViewModel, settings: AppSettings) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.c.messages.collect { snackbar.showSnackbar(it) } }

    val pickFolder = rememberFolderPicker { vm.addFolder(it) }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    fun go(r: String) = nav.navigate(r) {
        popUpTo("dashboard") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    val actions = remember(nav) {
        Nav(open = { nav.navigate(it) }, tab = { go(it) }, back = { nav.popBackStack() }, pickFolder = pickFolder)
    }

    val restoreOp by vm.restoreOperation.collectAsStateWithLifecycle()
    val maintOp by vm.maintenanceOperation.collectAsStateWithLifecycle()
    (restoreOp ?: maintOp)?.let { OperationDialog(it) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route, onClick = { go(t.route) },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label, maxLines = 1, overflow = TextOverflow.Clip) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        NavHost(nav, startDestination = "dashboard", modifier = Modifier.padding(pad)) {
            composable("dashboard") { DashboardScreen(vm, settings, actions) }
            composable("timeline") { TimelineScreen(null, actions) }
            composable(
                "folder_timeline/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { TimelineScreen(it.arguments?.getLong("id"), actions) }
            composable("folders") { FoldersScreen(vm, actions) }
            composable("versions") { VersionsScreen(actions) }
            composable("restore") { RestoreScreen(vm, actions) }
            composable("backups") { BackupsScreen(actions) }
            composable("storage") { StorageScreen(vm, settings, actions) }
            composable("guide") { GuideScreen(actions) }
            composable("settings") { SettingsScreen(vm, settings, actions) }
            composable("file/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                FileDetailScreen(it.arguments?.getLong("id") ?: 0L, actions)
            }
            composable(
                "compare/{a}/{b}",
                arguments = listOf(navArgument("a") { type = NavType.LongType }, navArgument("b") { type = NavType.LongType })
            ) {
                CompareScreen(it.arguments?.getLong("a") ?: 0L, it.arguments?.getLong("b") ?: 0L, actions)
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
