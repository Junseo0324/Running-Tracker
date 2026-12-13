package com.devhjs.runningtracker.presentation.run

import androidx.compose.runtime.Immutable
import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.tracking.location.GpsSignal
import com.google.android.gms.maps.model.LatLng

@Immutable
data class RunState(
    val isTracking: Boolean = false,
    val canFinish: Boolean = false,
    val cleanupPending: Boolean = false,
    val pathPoints: RunPath = emptyList(),
    val curTimeInMillis: Long = 0L,
    val isLocked: Boolean = false,
    val distanceInMeters: Float = 0f,
    val caloriesBurned: Int = 0,
    val avgSpeed: Float = 0f,
    val currentLocation: LatLng? = null,
    val gpsSignal: GpsSignal = GpsSignal.SEARCHING,
    val isGpsEnabled: Boolean = true
)
