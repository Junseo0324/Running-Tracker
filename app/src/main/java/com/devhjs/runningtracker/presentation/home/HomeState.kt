package com.devhjs.runningtracker.presentation.home

import androidx.compose.runtime.Stable
import com.devhjs.runningtracker.domain.model.RunStatus
import com.google.android.gms.maps.model.LatLng

@Stable
data class HomeState(
    val isPermissionGranted: Boolean = false,
    val currentLocation: LatLng? = null,
    val isLocationLoading: Boolean = false,
    val isGpsEnabled: Boolean = true,
    val status: RunStatus = RunStatus.IDLE,
    val elapsedSeconds: Long = 0,
    val distanceInMeters: Float = 0f,
    val recovered: Boolean = false,
    val cleanupPending: Boolean = false
) {
    val hasSession get() = status != RunStatus.IDLE
}
