package com.devhjs.runningtracker.domain.repository

import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunResultPhase

interface RunCheckpointRepository {
    suspend fun saveCurrent(sessionId: String, expectedPhase: RunResultPhase = RunResultPhase.READY)
    /** 파일이 없을 때만 null을 반환한다. */
    suspend fun load(): RunCheckpoint?
    suspend fun clear()
}
