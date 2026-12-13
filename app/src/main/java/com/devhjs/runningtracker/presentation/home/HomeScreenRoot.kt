package com.devhjs.runningtracker.presentation.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.util.LocationUtils
import com.devhjs.runningtracker.presentation.navigation.RecoveryStatus
import com.devhjs.runningtracker.presentation.util.LocationSettingsDialog
import com.devhjs.runningtracker.presentation.util.SystemBarIcons
import com.devhjs.runningtracker.presentation.util.checkLocationEnabled

@Composable
fun HomeScreenRoot(
    recovery: RecoveryStatus,
    onRetry: () -> Unit,
    onAcknowledge: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
    onNavigate: (String) -> Unit
) {
    SystemBarIcons(darkIcons = true)
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.onAction(HomeAction.OnPermissionsResult(LocationUtils.hasLocationPermissions(context)))
        onPauseOrDispose { viewModel.onAction(HomeAction.OnPermissionsResult(false)) }
    }

    LaunchedEffect(viewModel) {
        viewModel.event.collect { event ->
            when (event) {
                is HomeEvent.Navigate -> onNavigate(event.route)
            }
        }
    }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(context, R.string.run_without_notifications, Toast.LENGTH_SHORT).show()
        viewModel.onAction(HomeAction.OnStartClick)
    }

    fun openPreparation() {
        // 알림 거부는 운동을 막지 않는다. 새 운동마다 다시 묻지 않는다.
        val prefs = context.getSharedPreferences("run_permissions", Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("notification_requested", false)
        ) {
            prefs.edit { putBoolean("notification_requested", true) }
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.onAction(HomeAction.OnStartClick)
        }
    }

    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (LocationUtils.hasLocationPermissions(context)) openPreparation() else showSettings = true
    }

    if (showSettings) LocationSettingsDialog { showSettings = false }

    HomeScreen(state = state, recovery = recovery) { action ->
        when {
            action == HomeAction.OnHistoryClick -> viewModel.onAction(action)
            recovery == RecoveryStatus.CHECKING -> Unit
            recovery == RecoveryStatus.RETRY -> onRetry()
            recovery == RecoveryStatus.ARCHIVED -> onAcknowledge()
            action != HomeAction.OnStartClick || state.hasSession -> viewModel.onAction(action)
            !context.checkLocationEnabled() -> Unit
            LocationUtils.hasLocationPermissions(context) -> openPreparation()
            else -> location.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
        }
    }
}
