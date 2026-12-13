package com.devhjs.runningtracker.data.manager

import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunResultPhase
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RunningManagerImpl @Inject constructor(
    private val repository: RunSessionRepository,
    private val checkpoints: RunCheckpointRepository,
    private val calculator: RunCalculator,
    private val restoreSession: RestoreRunSessionUseCase
) : RunningManager {
    private val restoreMutex = Mutex()
    override val sessionState = repository.sessionState

    override fun toggleControlsLock() {
        repository.update { state ->
            if (state.isTracking) state.copy(controlsLocked = !state.controlsLocked) else state
        }
    }

    override suspend fun startResumeRun() {
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        repository.update { state ->
            if (state.resultPhase != RunResultPhase.READY) return@update state
            when (state.status) {
                RunStatus.RUNNING, RunStatus.RESTORING -> state
                RunStatus.IDLE, RunStatus.PAUSED, RunStatus.FINISHED -> state.copy(
                    sessionId = state.sessionId ?: newId,
                    startedAt = if (state.sessionId == null) now else state.startedAt,
                    status = RunStatus.RUNNING,
                    isRecovered = false,
                    pathPoints = state.pathPoints + listOf(emptyList<RunPoint>())
                )
            }
        }
    }

    override suspend fun pauseRun(elapsedMillis: Long?) = halt(RunStatus.PAUSED, elapsedMillis)

    override suspend fun finishRun(elapsedMillis: Long) = halt(RunStatus.FINISHED, elapsedMillis)

    private fun halt(target: RunStatus, elapsedMillis: Long?) {
        repository.update { state ->
            if (state.resultPhase != RunResultPhase.READY) return@update state
            val finishingPaused = target == RunStatus.FINISHED && state.status == RunStatus.PAUSED
            if (!state.isTracking && !finishingPaused) return@update state
            val duration = maxOf(state.durationInMillis, elapsedMillis ?: 0L)
            state.copy(
                status = target,
                controlsLocked = false,
                stats = state.stats.copy(durationInMillis = duration)
            )
        }
    }

    override suspend fun stopRun() {
        val sessionId = sessionState.value.sessionId
        while (true) {
            val current = sessionState.value
            if (current.sessionId != sessionId || current.resultPhase != RunResultPhase.READY) return
            if (repository.compareAndSet(current, RunSessionState(isGpsEnabled = current.isGpsEnabled))) break
        }
        checkpoints.clear()
    }

    override suspend fun addLocation(location: RunPoint?) {
        if (location == null) return
        repository.update { state ->
            if (!state.isTracking) return@update state
            val segments = state.pathPoints
            val last = segments.lastOrNull().orEmpty()
            state.copy(
                pathPoints = segments.dropLast(1) + listOf(last + location),
                stats = calculator.addPoint(state.stats, last.lastOrNull(), location)
            )
        }
    }

    override suspend fun updateDuration(timeInMillis: Long) {
        repository.update {
            if (it.isTracking) it.copy(stats = it.stats.copy(durationInMillis = timeInMillis)) else it
        }
    }

    override suspend fun persistState() {
        checkpoints.saveCurrent(sessionState.value.sessionId ?: return)
    }

    // 앱 진입과 서비스 재생성이 겹치면 먼저 시작된 복구가 끝난 뒤 상태를 확인한다.
    override suspend fun restoreState() = restoreMutex.withLock { restoreSession() }
}
