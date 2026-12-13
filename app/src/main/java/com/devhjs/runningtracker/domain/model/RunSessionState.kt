package com.devhjs.runningtracker.domain.model

import com.devhjs.runningtracker.domain.tracking.location.GpsSignal

enum class RunResultPhase { READY, SAVING, DISCARDING, SAVED_PENDING_CLEANUP }

/** 운동 상태와 해당 시점의 경로 및 통계를 함께 발행한다. */
data class RunSessionState(
    val sessionId: String? = null,
    val startedAt: Long? = null,
    val status: RunStatus = RunStatus.IDLE,
    val gpsSignal: GpsSignal = GpsSignal.SEARCHING,
    val isGpsEnabled: Boolean = true,
    val stats: RunStats = RunStats(),
    val pathPoints: RunPath = emptyList(),
    val resultPhase: RunResultPhase = RunResultPhase.READY,
    // 현재 측정 중에만 유효하다. 중단 후 복구 시에는 일시정지로 돌아온다.
    val controlsLocked: Boolean = false,
    val isRecovered: Boolean = false
) {
    val isTracking: Boolean get() = status == RunStatus.RUNNING
    val canFinish: Boolean get() = status == RunStatus.PAUSED || status == RunStatus.FINISHED
    val durationInMillis: Long get() = stats.durationInMillis
}
