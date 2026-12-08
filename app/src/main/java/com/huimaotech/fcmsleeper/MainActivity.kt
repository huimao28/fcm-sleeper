package com.huimaotech.fcmsleeper

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.huimaotech.fcmsleeper.service.SleepMonitorStarter
import com.huimaotech.fcmsleeper.ui.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val pendingDestination = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingDestination.value = intent?.getStringExtra(EXTRA_DESTINATION)
        setContent {
            FcmTheme {
                AppRoot(
                    pendingDestination = pendingDestination,
                    onConsumeDestination = { pendingDestination.value = null },
                    onRequestNotification = { if (android.os.Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                )
            }
        }
        SleepMonitorStarter.sync(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDestination.value = intent.getStringExtra(EXTRA_DESTINATION)
    }

    companion object {
        const val EXTRA_DESTINATION = "com.huimaotech.fcmsleeper.extra.DESTINATION"
        const val DEST_HOME = "home"
        const val DEST_MONITOR = "monitor"
        const val DEST_GROUPS = "groups"
        const val DEST_SETTINGS = "settings"
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "首页", Icons.Default.Home),
    Tab("monitor", "监控", Icons.Default.Timeline),
    Tab("groups", "策略组", Icons.Default.Rule),
    Tab("settings", "设置", Icons.Default.Settings),
)

private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
private fun decode(value: String) = URLDecoder.decode(value, "UTF-8")

@Composable
private fun AppRoot(
    pendingDestination: MutableStateFlow<String?>,
    onConsumeDestination: () -> Unit,
    onRequestNotification: () -> Unit,
) {
    val nav = rememberNavController()
    val destination by pendingDestination.collectAsState()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val topLevel = tabs.any { it.route == route }

    LaunchedEffect(destination, route) {
        val target = destination ?: return@LaunchedEffect
        if (target in tabs.map { it.route } && target != route) {
            nav.navigate(target) { launchSingleTop = true; popUpTo("home") { inclusive = false; saveState = true }; restoreState = true }
            onConsumeDestination()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (topLevel) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                if (route != tab.route) nav.navigate(tab.route) {
                                    launchSingleTop = true
                                    popUpTo("home") { saveState = true }
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable("home") {
                HomeScreen(onOpenApp = { app -> nav.navigate("push/${encode(app.packageName)}") })
            }
            composable("monitor") {
                MonitorScreen(onOpenApp = { pkg -> nav.navigate("sleep/${encode(pkg)}") })
            }
            composable("groups") {
                GroupsScreen(onEditGroup = { id -> nav.navigate("groups/edit/${encode(id)}") })
            }
            composable("settings") {
                SettingsScreen(
                    onRequestNotification = onRequestNotification,
                    onOpenAbout = { nav.navigate("about") },
                )
            }
            composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
            composable("push/{pkg}") { backStack ->
                PushDetailScreen(decode(backStack.arguments?.getString("pkg").orEmpty())) { nav.popBackStack() }
            }
            composable("sleep/{pkg}") { backStack ->
                SleepDetailScreen(decode(backStack.arguments?.getString("pkg").orEmpty())) { nav.popBackStack() }
            }
            composable("groups/edit/{id}") { backStack ->
                GroupEditorScreen(decode(backStack.arguments?.getString("id").orEmpty())) { nav.popBackStack() }
            }
        }
    }
}
