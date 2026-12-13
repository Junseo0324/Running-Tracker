package com.devhjs.runningtracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RunDAO {

    /** @return 저장된 기록의 id */
    @Insert
    suspend fun insertRun(run: RunEntity): Long

    @Delete
    suspend fun deleteRun(run: RunEntity)

    @Insert
    suspend fun insertPath(path: RunPathEntity)

    @Query("DELETE FROM run_path WHERE runId = :runId")
    suspend fun deletePathByRunId(runId: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM running_table WHERE sessionId = :sessionId)")
    suspend fun hasRunForSession(sessionId: String): Boolean

    /** 같은 세션의 재시도는 성공으로 처리하되 기존 기록과 경로를 절대 교체하지 않는다. */
    @Transaction
    suspend fun insertRunWithPath(run: RunEntity, encodedPath: String) {
        run.sessionId?.let { sessionId ->
            require(sessionId.isNotBlank())
            if (hasRunForSession(sessionId)) return
        }
        // 세션 중복 외의 충돌은 실패시켜 기록과 경로를 모두 롤백한다.
        val runId = insertRun(run).toInt()
        if (encodedPath.isNotEmpty()) {
            insertPath(RunPathEntity(runId = runId, encodedPath = encodedPath))
        }
    }

    /** 기록과 경로를 한 트랜잭션으로 지운다. */
    @Transaction
    suspend fun deleteRunWithPath(run: RunEntity) {
        run.id?.let { deletePathByRunId(it) }
        deleteRun(run)
    }

    @Query("SELECT * FROM running_table WHERE id = :id")
    suspend fun getRunById(id: Int): RunEntity?

    @Query("SELECT encodedPath FROM run_path WHERE runId = :runId")
    suspend fun getEncodedPath(runId: Int): String?

    // 목록은 이미지 BLOB을 Cursor와 StateFlow에 적재하지 않는다.
    @Query("""
        SELECT id, timestamp, avgSpeedInKMH, distanceInMeters, timeInMillis,
               caloriesBurned, sessionId, NULL AS img
        FROM running_table ORDER BY timestamp DESC, id DESC
    """)
    fun getHistorySummaries(): Flow<List<RunEntity>>

    @Query("SELECT img FROM running_table WHERE id = :id")
    suspend fun getThumbnail(id: Int): ByteArray?

    @Query("SELECT * FROM running_table ORDER BY timestamp DESC")
    fun getAllRunsSortedByDate(): Flow<List<RunEntity>>

    @Query("SELECT * FROM running_table ORDER BY timeInMillis DESC")
    fun getAllRunsSortedByTimeInMillis(): Flow<List<RunEntity>>

    @Query("SELECT * FROM running_table ORDER BY caloriesBurned DESC")
    fun getAllRunsSortedByCaloriesBurned(): Flow<List<RunEntity>>

    @Query("SELECT * FROM running_table ORDER BY avgSpeedInKMH DESC")
    fun getAllRunsSortedByAvgSpeed(): Flow<List<RunEntity>>

    @Query("SELECT * FROM running_table ORDER BY distanceInMeters DESC")
    fun getAllRunsSortedByDistance(): Flow<List<RunEntity>>

    @Query("SELECT SUM(timeInMillis) FROM running_table")
    fun getTotalTimeInMillis(): Flow<Long>

    @Query("SELECT SUM(caloriesBurned) FROM running_table")
    fun getTotalCaloriesBurned(): Flow<Int>

    @Query("SELECT SUM(distanceInMeters) FROM running_table")
    fun getTotalDistance(): Flow<Int>

    @Query("SELECT AVG(avgSpeedInKMH) FROM running_table")
    fun getTotalAvgSpeed(): Flow<Float>
}
