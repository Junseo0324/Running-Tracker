package com.devhjs.runningtracker.presentation.run

sealed interface RunEvent {
    data class Navigate(val route: String): RunEvent
    data object StartOrResume : RunEvent
    data object Pause : RunEvent
    data object Finish : RunEvent
}
