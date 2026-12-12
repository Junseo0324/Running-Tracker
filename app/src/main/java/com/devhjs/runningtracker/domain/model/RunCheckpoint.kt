package com.devhjs.runningtracker.domain.model

data class RunCheckpoint(
    val timeInMillis: Long,
    val pathPoints: RunPath
)
