package com.devhjs.runningtracker.presentation.detail

sealed interface RunDetailEvent {
    data object NavigateUp : RunDetailEvent
}
