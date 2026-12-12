package com.devhjs.runningtracker.domain.repository

import com.devhjs.runningtracker.domain.model.RunCheckpoint

interface RunCheckpointRepository {
    suspend fun saveCurrent(sessionId: String)
    /** 파일이 없을 때만 null을 반환한다. */
    suspend fun load(): RunCheckpoint?
    suspend fun clear()
}
