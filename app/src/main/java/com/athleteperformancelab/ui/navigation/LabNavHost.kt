package com.athleteperformancelab.ui.navigation

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.athleteperformancelab.fit.FitImportScreen
import com.athleteperformancelab.ui.screens.DashboardScreen
import com.athleteperformancelab.ui.screens.DeviceCenterScreen
import com.athleteperformancelab.ui.screens.ManualEntryScreen
import com.athleteperformancelab.ui.screens.ManualEntryViewModel

object Routes {
    const val DASHBOARD = "dashboard"
    const val MANUAL = "manual"
    const val DEVICES = "devices"
    const val FIT_IMPORT = "fit_import"
}

@Composable
fun LabNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.DASHBOARD) {
        composable(Routes.DASHBOARD) { DashboardScreen() }
        composable(Routes.MANUAL) {
            val vm: ManualEntryViewModel = hiltViewModel()
            ManualEntryScreen(onSave = { session ->
                vm.save(session) { navController.popBackStack() }
            })
        }
        composable(Routes.DEVICES) { DeviceCenterScreen() }
        composable(Routes.FIT_IMPORT) { FitImportScreen() }
    }
}
