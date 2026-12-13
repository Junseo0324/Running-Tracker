package com.devhjs.runningtracker.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.devhjs.runningtracker.presentation.detail.RunDetailScreenRoot
import com.devhjs.runningtracker.presentation.history.RunHistoryScreenRoot
import com.devhjs.runningtracker.presentation.home.HomeScreenRoot
import com.devhjs.runningtracker.presentation.result.ResultScreenRoot
import com.devhjs.runningtracker.presentation.run.RunScreenRoot

@Composable
fun Navigation(
    navController: NavHostController = rememberNavController(),
    shouldNavigateToRun: Boolean = false,
    onRunRequestHandled: () -> Unit = {}
) {
    // 알림에서 앱을 열었으면 HomeScreen을 백스택에 유지하면서 RunScreen으로 이동
    LaunchedEffect(shouldNavigateToRun) {
        if (shouldNavigateToRun) {
            // 결과 저장 중인 화면은 유지한다.
            val route = navController.currentDestination?.route
            if (route != Screen.ResultScreen.route && route != Screen.RunScreen.route) {
                navController.navigate(Screen.RunScreen.route) {
                    popUpTo(Screen.HomeScreen.route)
                    launchSingleTop = true
                }
            }
            onRunRequestHandled()
        }
    }
    
    NavHost(
        navController = navController,
        startDestination = Screen.HomeScreen.route
    ) {
        composable(Screen.HomeScreen.route) {
            HomeScreenRoot(
                onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } }
            )
        }
        composable(Screen.RunScreen.route) {
            RunScreenRoot(
                onNavigate = { route -> navController.navigate(route) }
            )
        }
        composable(Screen.ResultScreen.route) {
            ResultScreenRoot(
                onNavigate = { route -> 
                    if(route == Screen.HomeScreen.route) {
                        navController.navigate(route) {
                            popUpTo(Screen.HomeScreen.route) { inclusive = true }
                        }
                    } else {
                        navController.navigate(route)
                    }
                }
            )
        }
        composable(Screen.RunHistoryScreen.route) {
             RunHistoryScreenRoot(
                 onNavigateUp = { navController.navigateUp() },
                 onNavigateToDetail = { runId ->
                     navController.navigate(Screen.RunDetailScreen.createRoute(runId))
                 }
             )
        }
        composable(
            route = Screen.RunDetailScreen.route,
            arguments = listOf(
                navArgument(Screen.RunDetailScreen.ARG_RUN_ID) { type = NavType.IntType }
            )
        ) {
            RunDetailScreenRoot(
                onNavigateUp = { navController.navigateUp() }
            )
        }
    }
}
