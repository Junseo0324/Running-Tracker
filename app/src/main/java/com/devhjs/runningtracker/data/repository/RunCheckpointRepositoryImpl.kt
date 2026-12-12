package com.devhjs.runningtracker.data.repository

import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunResultPhase
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RunCheckpointRepositoryImpl @Inject constructor(
    private val sessions: RunSessionRepository,
    private val storage: TempRunDataSource
) : RunCheckpointRepository {
    private val mutex = Mutex()

    override suspend fun saveCurrent(
        sessionId: String,
        expectedPhase: RunResultPhase
    ) = mutex.withLock {
        // 대기 중에 일시정지, 종료 또는 새 운동이 시작될 수 있다.
        val state = sessions.sessionState.value
        if (state.resultPhase != expectedPhase) return@withLock
        if (state.sessionId != sessionId) return@withLock
        if (state.status == RunStatus.IDLE || state.status == RunStatus.RESTORING) return@withLock
        storage.persistState(
            RunCheckpoint(
                timeInMillis = state.durationInMillis,
                pathPoints = state.pathPoints,
                sessionId = sessionId,
                startedAt = state.startedAt,
                status = state.status,
                distanceInMeters = state.stats.distanceInMeters
            )
        )
    }

    override suspend fun load() = mutex.withLock { storage.restoreState() }

    override suspend fun clear() = mutex.withLock { storage.clearData() }
}
