package com.bltcy.aiart.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.bltcy.aiart.ui.screens.*

@Composable
fun AppNavGraph(navController: NavHostController) {
    NavHost(navController = navController, startDestination = "main") {
        composable("main") {
            MainScreen(
                onNavigateToSettings = { navController.navigate("settings") },
                onNavigateToTaskTracker = { navController.navigate("task_tracker") }
            )
        }
        composable("settings") {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onNavigateToTaskTracker = { navController.navigate("task_tracker") }
            )
        }
        composable("task_tracker") {
            TaskTrackerScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}
