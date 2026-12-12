package com.devhjs.runningtracker.domain.usecase

import com.devhjs.runningtracker.domain.model.RunResultPhase
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

enum class RunResultOutcome { COMPLETED, IGNORED, SAVE_FAILED, CLEANUP_FAILED }

/** 여러 결과 화면이 같은 운동을 처리하더라도 세션을 먼저 확보한 요청만 실행한다. */
class RunResultFinalizer(
    private val sessions: RunSessionRepository,
    private val checkpoints: RunCheckpointRepository
) {
    internal suspend fun complete(
        sessionId: String,
        save: (suspend (RunSessionState) -> Unit)?
    ): RunResultOutcome {
        val snapshot = claim(sessionId, save != null) ?: return RunResultOutcome.IGNORED
        // 화면이 닫혀도 로컬 DB 커밋과 임시 파일 정리 사이에서 취소되지 않도록 한다.
        return withContext(NonCancellable) {
            var saved = snapshot.resultPhase == RunResultPhase.SAVED_PENDING_CLEANUP
            var cleared = false
            try {
                if (save != null && !saved) {
                    // 1.6.0 임시 기록은 시작 시각과 세션 ID가 없다. DB 커밋 전에 발급한 ID를 남긴다.
                    if (snapshot.startedAt == null) {
                        checkpoints.saveCurrent(sessionId, RunResultPhase.SAVING)
                    }
                    save(snapshot)
                    saved = true
                }
                checkpoints.clear()
                cleared = true
                RunResultOutcome.COMPLETED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (save != null && !saved) RunResultOutcome.SAVE_FAILED else RunResultOutcome.CLEANUP_FAILED
            } finally {
                sessions.update { current ->
                    when {
                        current.sessionId != sessionId -> current
                        cleared -> RunSessionState(isGpsEnabled = current.isGpsEnabled)
                        saved -> current.copy(resultPhase = RunResultPhase.SAVED_PENDING_CLEANUP)
                        else -> current.copy(resultPhase = RunResultPhase.READY)
                    }
                }
            }
        }
    }

    private fun claim(sessionId: String, saving: Boolean): RunSessionState? {
        val phase = if (saving) RunResultPhase.SAVING else RunResultPhase.DISCARDING
        while (true) {
            val current = sessions.sessionState.value
            if (current.sessionId != sessionId || !current.canFinish) return null
            when (current.resultPhase) {
                RunResultPhase.READY -> Unit
                RunResultPhase.SAVED_PENDING_CLEANUP -> if (!saving) return null
                RunResultPhase.SAVING, RunResultPhase.DISCARDING -> return null
            }
            if (sessions.compareAndSet(current, current.copy(resultPhase = phase))) return current
        }
    }
}
