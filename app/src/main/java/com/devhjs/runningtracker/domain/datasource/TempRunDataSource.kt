package com.devhjs.runningtracker.domain.datasource

import com.devhjs.runningtracker.domain.model.RunCheckpoint
import java.io.IOException

/** 해석할 수 없어 별도 보관한 파일은 재시도해도 다시 읽지 않는다. */
class ArchivedCheckpointException : IOException("Unreadable checkpoint preserved")

/** 진행 중인 운동을 임시 저장하고 복구한다. */
interface TempRunDataSource {
    suspend fun persistState(checkpoint: RunCheckpoint)
    suspend fun restoreState(): RunCheckpoint?
    suspend fun clearData()
}
