package com.devhjs.runningtracker.presentation.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    recoveryViewModel: RecoveryViewModel = hiltViewModel(),
    shouldNavigateToRun: Boolean = false,
    onRunRequestHandled: () -> Unit = {}
) {
    val recovery by recoveryViewModel.status.collectAsStateWithLifecycle()

    // 알림에서 앱을 열었으면 HomeScreen을 백스택에 유지하면서 RunScreen으로 이동
    LaunchedEffect(shouldNavigateToRun, recovery) {
        if (recovery == RecoveryStatus.CHECKING) return@LaunchedEffect
        if (recovery != RecoveryStatus.READY) {
            if (shouldNavigateToRun) onRunRequestHandled()
            return@LaunchedEffect
        }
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
                recovery = recovery,
                onRetry = recoveryViewModel::retry,
                onAcknowledge = recoveryViewModel::acknowledgeArchive,
                onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } }
            )
        }
        composable(Screen.RunScreen.route) {
            if (recovery != RecoveryStatus.READY) {
                AwaitRecovery(recovery, navController)
                return@composable
            }
            RunScreenRoot(
                onNavigate = { route -> navController.navigate(route) }
            )
        }
        composable(Screen.ResultScreen.route) {
            if (recovery != RecoveryStatus.READY) {
                AwaitRecovery(recovery, navController)
                return@composable
            }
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

// 프로세스가 종료된 뒤 Android가 운동·결과 경로를 복원해도 빈 세션으로 화면을 만들지 않는다.
@Composable
private fun AwaitRecovery(status: RecoveryStatus, navController: NavHostController) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
    LaunchedEffect(status) {
        if (status != RecoveryStatus.CHECKING) {
            navController.popBackStack(Screen.HomeScreen.route, inclusive = false)
        }
    }
}
