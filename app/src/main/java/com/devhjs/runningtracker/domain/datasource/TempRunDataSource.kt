package com.devhjs.runningtracker.domain.datasource

import com.devhjs.runningtracker.domain.model.RunCheckpoint

/** 진행 중인 운동을 임시 저장하고 복구한다. */
interface TempRunDataSource {
    suspend fun persistState(checkpoint: RunCheckpoint)
    suspend fun restoreState(): RunCheckpoint?
    suspend fun clearData()
}
