package com.devhjs.runningtracker.domain.model

data class RunCheckpoint(
    val timeInMillis: Long,
    val pathPoints: RunPath,
    val sessionId: String? = null,
    val startedAt: Long? = null,
    val status: RunStatus = RunStatus.PAUSED,
    val distanceInMeters: Float? = null
)
