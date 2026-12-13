package com.devhjs.runningtracker.domain.usecase

import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStats
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class RestoreRunSessionUseCase(
    private val sessions: RunSessionRepository,
    private val checkpoints: RunCheckpointRepository,
    private val calculator: RunCalculator,
    private val isSessionSaved: suspend (String) -> Boolean
) {
    suspend operator fun invoke() {
        val token = UUID.randomUUID().toString()
        sessions.update {
            if (it.status == RunStatus.IDLE) it.copy(sessionId = token, status = RunStatus.RESTORING) else it
        }
        if (sessions.sessionState.value.sessionId != token) return
        try {
            val saved = checkpoints.load() ?: return
            // DB 커밋 후 파일 정리 전에 종료된 경우 이미 완료된 운동을 다시 재개하지 않는다.
            if (saved.sessionId != null && isSessionSaved(saved.sessionId)) {
                val current = sessions.sessionState.value
                if (current.status == RunStatus.RESTORING && current.sessionId == token) checkpoints.clear()
                return
            }
            // 1.6.0은 거리와 시작 시각이 없다. 구간별로 거리를 계산하고 시작 시각은 비워 둔다.
            val stats = saved.distanceInMeters?.let { RunStats(it, saved.timeInMillis) }
                ?: withContext(Dispatchers.Default) { calculator.restore(saved.pathPoints, saved.timeInMillis) }
            sessions.update {
                if (it.status != RunStatus.RESTORING || it.sessionId != token) return@update it
                it.copy(
                    sessionId = saved.sessionId ?: token,
                    startedAt = saved.startedAt,
                    status = RunStatus.PAUSED,
                    isRecovered = true,
                    stats = stats,
                    pathPoints = saved.pathPoints
                )
            }
        } finally {
            sessions.update {
                if (it.sessionId == token && it.status == RunStatus.RESTORING) {
                    RunSessionState(isGpsEnabled = it.isGpsEnabled)
                } else it
            }
        }
    }
}
