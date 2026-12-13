package com.devhjs.runningtracker.presentation.history

sealed interface RunHistoryEvent {
    data object NavigateUp: RunHistoryEvent
    data class NavigateToDetail(val runId: Int): RunHistoryEvent
}
