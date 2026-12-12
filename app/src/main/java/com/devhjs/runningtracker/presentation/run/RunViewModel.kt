package com.devhjs.runningtracker.presentation.run

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devhjs.runningtracker.core.Constants
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.presentation.navigation.Screen
import com.devhjs.runningtracker.presentation.util.toLatLng
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RunViewModel @Inject constructor(
    private val runningManager: RunningManager
): ViewModel() {

    private val _state = MutableStateFlow(RunState())
    val state = _state.asStateFlow()

    private val _event = MutableSharedFlow<RunEvent>()
    val event = _event.asSharedFlow()

    init {
        viewModelScope.launch {
            runningManager.sessionState.collect { session ->
                val stats = session.stats
                _state.update {
                    it.copy(
                        isTracking = session.isTracking,
                        canFinish = session.canFinish,
                        isGpsEnabled = session.isGpsEnabled,
                        pathPoints = session.pathPoints,
                        currentLocation = session.pathPoints.lastOrNull()?.lastOrNull()?.toLatLng(),
                        curTimeInMillis = session.durationInMillis,
                        distanceInMeters = stats.distanceInMeters,
                        avgSpeed = stats.avgSpeedInKmh,
                        caloriesBurned = stats.caloriesBurned
                    )
                }
            }
        }
    }

    fun onAction(action: RunAction) {
        when(action) {
            RunAction.OnToggleLock -> {
                _state.update { it.copy(isLocked = !it.isLocked) }
            }
            RunAction.OnResume -> {
                viewModelScope.launch {
                    _event.emit(RunEvent.ServiceAction(Constants.ACTION_START_OR_RESUME_SERVICE))
                }
            }
            RunAction.OnPause -> {
                viewModelScope.launch {
                    _event.emit(RunEvent.ServiceAction(Constants.ACTION_PAUSE_SERVICE))
                }
            }
            RunAction.OnFinish -> {
                if (!runningManager.sessionState.value.canFinish) return
                viewModelScope.launch {
                    _event.emit(RunEvent.ServiceAction(Constants.ACTION_FINISH_SERVICE))
                    _event.emit(RunEvent.Navigate(Screen.ResultScreen.route))
                }
            }
        }
    }
}
