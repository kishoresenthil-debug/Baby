package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.BabyViewModel
import com.example.ui.components.BabyAmbientBackground
import com.example.ui.screens.EnrollmentScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ScreenInspectScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.BABYTheme
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepBlueContainer
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.TextMuted

private const val ROUTE_HOME = "home"
private const val ROUTE_SCREEN = "screen"
private const val ROUTE_MEMORY = "memory"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_ENROLLMENT = "enrollment"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TOP_DESTINATIONS = listOf(
    NavDestinationItem(ROUTE_HOME, "Assistant", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    NavDestinationItem(ROUTE_SCREEN, "Screen", Icons.Filled.Visibility, Icons.Outlined.Visibility),
    NavDestinationItem(ROUTE_MEMORY, "Memory", Icons.Filled.Memory, Icons.Outlined.Memory),
    NavDestinationItem(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent BEFORE UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val container = BabyAppContainer(applicationContext)

        setContent {
            BABYTheme {
                val babyViewModel: BabyViewModel = viewModel(
                    factory = BabyViewModel.Factory(applicationContext, container)
                )
                BabyRootApp(viewModel = babyViewModel)
            }
        }
    }
}

@Composable
private fun BabyRootApp(viewModel: BabyViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: ROUTE_HOME

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val requestMic: () -> Unit = remember {
        { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }
    val requestNotif: () -> Unit = remember {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val showChrome = prefs.onboardingCompleted && currentRoute != ROUTE_ENROLLMENT

    BabyAmbientBackground(modifier = Modifier.fillMaxSize()) {
        if (!prefs.onboardingCompleted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.TopCenter
            ) {
                EnrollmentScreen(
                    viewModel = viewModel,
                    isOnboarding = true,
                    onRequestMicPermission = requestMic,
                    onFinish = {}
                )
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                val navigateTop: (String) -> Unit = { target ->
                    navController.navigate(target) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (showChrome && !useRail) {
                            NavigationBar(containerColor = GlassSurface.copy(alpha = 0.96f)) {
                                TOP_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTop(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        },
                                        label = { Text(dest.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = CyanGlow,
                                            selectedTextColor = CyanGlow,
                                            indicatorColor = DeepBlueContainer,
                                            unselectedIconColor = TextMuted,
                                            unselectedTextColor = TextMuted
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (showChrome && useRail) {
                            NavigationRail(containerColor = GlassSurface.copy(alpha = 0.94f)) {
                                TOP_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTop(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        },
                                        label = { Text(dest.label) }
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_HOME
                            ) {
                                composable(ROUTE_HOME) {
                                    HomeScreen(
                                        viewModel = viewModel,
                                        onOpenEnrollment = { navController.navigate(ROUTE_ENROLLMENT) },
                                        onOpenScreenInspect = { navigateTop(ROUTE_SCREEN) },
                                        onRequestMicPermission = requestMic
                                    )
                                }
                                composable(ROUTE_SCREEN) {
                                    ScreenInspectScreen(viewModel = viewModel)
                                }
                                composable(ROUTE_MEMORY) {
                                    MemoryScreen(viewModel = viewModel)
                                }
                                composable(ROUTE_SETTINGS) {
                                    SettingsScreen(
                                        viewModel = viewModel,
                                        onOpenEnrollment = { navController.navigate(ROUTE_ENROLLMENT) },
                                        onRequestMicPermission = requestMic,
                                        onRequestNotifPermission = requestNotif
                                    )
                                }
                                composable(ROUTE_ENROLLMENT) {
                                    EnrollmentScreen(
                                        viewModel = viewModel,
                                        isOnboarding = false,
                                        onRequestMicPermission = requestMic,
                                        onFinish = { navController.popBackStack() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
