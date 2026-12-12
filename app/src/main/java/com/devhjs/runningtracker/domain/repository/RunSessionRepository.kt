package com.devhjs.runningtracker.domain.repository

import com.devhjs.runningtracker.domain.model.RunSessionState
import kotlinx.coroutines.flow.StateFlow

interface RunSessionRepository {
    val sessionState: StateFlow<RunSessionState>

    fun compareAndSet(expected: RunSessionState, updated: RunSessionState): Boolean

    /** 동시 갱신 시 여러 번 실행될 수 있으므로 transform은 부수 효과 없이 작성한다. */
    fun update(transform: (RunSessionState) -> RunSessionState)
}
