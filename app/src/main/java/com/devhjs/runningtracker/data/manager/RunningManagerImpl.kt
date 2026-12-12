package com.devhjs.runningtracker.data.manager

import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RunningManagerImpl @Inject constructor(
    private val repository: RunSessionRepository,
    private val tempRunDataSource: TempRunDataSource,
    private val calculator: RunCalculator
) : RunningManager {
    override val sessionState = repository.sessionState

    override suspend fun startResumeRun() {
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        repository.update { state ->
            when (state.status) {
                RunStatus.RUNNING, RunStatus.RESTORING -> state
                RunStatus.IDLE, RunStatus.PAUSED -> state.copy(
                    sessionId = state.sessionId ?: newId,
                    startedAt = if (state.sessionId == null) now else state.startedAt,
                    status = RunStatus.RUNNING,
                    pathPoints = state.pathPoints + listOf(emptyList<RunPoint>())
                )
            }
        }
    }

    override suspend fun pauseRun(elapsedMillis: Long?) {
        repository.update { state ->
            if (!state.isTracking) return@update state
            val duration = maxOf(state.durationInMillis, elapsedMillis ?: 0L)
            state.copy(
                status = RunStatus.PAUSED,
                stats = state.stats.copy(durationInMillis = duration)
            )
        }
    }

    override suspend fun stopRun() {
        repository.update { RunSessionState(isGpsEnabled = it.isGpsEnabled) }
        tempRunDataSource.clearData()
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
        val state = sessionState.value
        tempRunDataSource.persistState(RunCheckpoint(state.durationInMillis, state.pathPoints))
    }

    override suspend fun restoreState() {
        // 복구 중 종료되거나 새 세션이 시작되면 늦게 도착한 파일을 적용하지 않는다.
        val id = UUID.randomUUID().toString()
        repository.update {
            if (it.status == RunStatus.IDLE) it.copy(sessionId = id, status = RunStatus.RESTORING) else it
        }
        if (sessionState.value.sessionId != id) return
        try {
            val checkpoint = tempRunDataSource.restoreState() ?: return
            val stats = calculator.restore(checkpoint.pathPoints, checkpoint.timeInMillis)
            // 1.6.0 파일에는 시작 시각이 없으므로 복구 시각으로 대체하지 않는다.
            repository.update {
                if (it.sessionId != id) return@update it
                it.copy(
                    status = RunStatus.PAUSED,
                    stats = stats,
                    pathPoints = checkpoint.pathPoints
                )
            }
        } finally {
            repository.update {
                if (it.sessionId == id && it.status == RunStatus.RESTORING) {
                    RunSessionState(isGpsEnabled = it.isGpsEnabled)
                } else it
            }
        }
    }
}
