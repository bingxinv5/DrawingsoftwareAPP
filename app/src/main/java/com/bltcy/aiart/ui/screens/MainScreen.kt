package com.bltcy.aiart.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

@Composable
fun MainScreen(
    onNavigateToSettings: () -> Unit,
    onNavigateToTaskTracker: () -> Unit
) {
    val bottomNavController = rememberNavController()
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    
    val items = listOf(
        BottomNavItem("创作", "create", Icons.Default.ColorLens),
        BottomNavItem("视频", "video", Icons.Default.Videocam),
        BottomNavItem("对话", "chat", Icons.Default.ChatBubbleOutline),
        BottomNavItem("我的", "profile", Icons.Default.PersonOutline)
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!imeVisible) {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                windowInsets = WindowInsets(0),
                modifier = Modifier.height(58.dp)
            ) {
                val navBackStackEntry by bottomNavController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                items.forEach { item ->
                    NavigationBarItem(
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = null,
                        selected = currentRoute == item.route,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        onClick = {
                            bottomNavController.navigate(item.route) {
                                popUpTo(bottomNavController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = bottomNavController,
            startDestination = "create",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            composable("create") {
                val activity = LocalContext.current as ComponentActivity
                GenerateScreen(viewModel = hiltViewModel(activity))
            }
            composable("video") {
                val activity = LocalContext.current as ComponentActivity
                VideoScreen(viewModel = hiltViewModel(activity))
            }
            composable("chat") {
                val activity = LocalContext.current as ComponentActivity
                ChatScreen(viewModel = hiltViewModel(activity))
            }
            composable("profile") {
                ProfileScreen(
                    onNavigateToSettings = onNavigateToSettings,
                    onNavigateToTaskTracker = onNavigateToTaskTracker
                )
            }
        }
    }
}

data class BottomNavItem(val label: String, val route: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
