package com.devhjs.runningtracker.data.local

import android.content.ContextWrapper
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.devhjs.runningtracker.data.datasource.TempRunDataSourceImpl
import com.devhjs.runningtracker.data.location.MockGpsStatusClient
import com.devhjs.runningtracker.data.repository.MainRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase
import com.devhjs.runningtracker.domain.usecase.RunResultFinalizer
import com.devhjs.runningtracker.domain.usecase.RunResultOutcome
import com.devhjs.runningtracker.domain.usecase.SaveRunUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class RunSessionPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun historySummariesExcludeImagePayloadsAndPreserveDetails() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RunningDatabase::class.java).build()
        try {
            val dao = db.getRunDao()
            val history = MainRepositoryImpl(dao)
            val bytes = ByteArray(32 * 1024) { it.toByte() }
            repeat(256) { index ->
                dao.insertRun(RunEntity(timestamp = index.toLong(), img = bytes, distanceInMeters = index))
            }
            val noImage = dao.insertRun(RunEntity(timestamp = 256)).toInt()
            val rows = history.getHistorySummaries().first()
            assertEquals(257, rows.size)
            assertTrue(rows.all { it.img == null })
            assertEquals(noImage, rows.first().id)
            assertNull(history.getThumbnail(noImage))
            assertEquals(255, rows[1].distanceInMeters)
            val id = checkNotNull(rows[1].id)
            assertArrayEquals(bytes, history.getThumbnail(id))
            val original = checkNotNull(history.getRunById(id))
            assertArrayEquals(bytes, original.img)
            history.deleteRun(original)
            assertNull(history.getThumbnail(id))
            assertEquals(256, history.getHistorySummaries().first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun freshDatabasePreservesFirstCommitAndEnforcesUniqueSessions() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RunningDatabase::class.java).build()
        try {
            val dao = db.getRunDao()
            val original = RunEntity(sessionId = "same", distanceInMeters = 42, img = byteArrayOf(1, 2))
            dao.insertRunWithPath(original, "original")
            val id = checkNotNull(dao.getAllRunsSortedByDate().first().single().id)
            val retry = original.copy(distanceInMeters = 999, img = byteArrayOf(3))
            dao.insertRunWithPath(retry, "replacement")
            val saved = checkNotNull(dao.getRunById(id))
            assertEquals(42, saved.distanceInMeters)
            assertArrayEquals(original.img, saved.img)
            assertEquals("original", dao.getEncodedPath(id))
            // DAO의 중복 검사 없이 직접 넣어도 DB 고유 인덱스가 막아야 한다.
            val error = runCatching { dao.insertRun(retry) }.exceptionOrNull()
            assertTrue(error is SQLiteConstraintException)
            repeat(2) { dao.insertRun(RunEntity()) }
            (1..8).map {
                async(Dispatchers.IO) { dao.insertRunWithPath(RunEntity(sessionId = "parallel"), "route") }
            }.awaitAll()
            val rows = dao.getAllRunsSortedByDate().first()
            assertEquals(4, rows.size)
            assertEquals(2, rows.count { it.sessionId == null })
            val parallel = rows.single { it.sessionId == "parallel" }
            assertEquals("route", dao.getEncodedPath(checkNotNull(parallel.id)))
            assertNull(dao.getEncodedPath(-1))
        } finally {
            db.close()
        }
    }

    @Test
    fun pathConflictRollsBackEntireRun() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, RunningDatabase::class.java).build()
        try {
            val dao = db.getRunDao()
            dao.insertPath(RunPathEntity(7, "existing"))
            val run = RunEntity(sessionId = "rollback").apply { id = 7 }
            val error = runCatching { dao.insertRunWithPath(run, "new") }.exceptionOrNull()
            assertTrue(error is SQLiteConstraintException)
            assertFalse(dao.hasRunForSession("rollback"))
            assertEquals("existing", dao.getEncodedPath(7))
        } finally {
            db.close()
        }
    }

    // 기본 실행은 DB를 닫았다 다시 열고, 기기 강제 종료 검증은 hold와 recover로 나누어 실행한다.
    @Test
    fun committedSessionDoesNotResumeOrDuplicateAfterRestart() = runBlocking {
        val mode = InstrumentationRegistry.getArguments().getString("checkpointTest")
        val name = "session-restart-test.db"
        val dir = File(context.cacheDir, "session-restart-test").apply { mkdirs() }
        val storage = TempRunDataSourceImpl(object : ContextWrapper(context) {
            override fun getFilesDir() = dir
        })
        val scope = CoroutineScope(Dispatchers.Default)
        val calculator = RunCalculator { _, _ -> 10f }
        fun open() = Room.databaseBuilder(context, RunningDatabase::class.java, name).build()
        val marker = File(dir, "committed")
        try {
            if (mode != "recover") {
                context.deleteDatabase(name)
                marker.delete()
                // 1.6.0 파일에는 세션 ID가 없다. 재개 없이 바로 저장하는 경우도 보호한다.
                File(dir, "temp_run_state.json").writeText(
                    """{"timeInMillis":10000,"pathPoints":[[{"lat":37.0,"lng":127.0}]]}"""
                )
                val db = open()
                try {
                    val history = MainRepositoryImpl(db.getRunDao())
                    val sessions = RunSessionRepositoryImpl(MockGpsStatusClient(), scope)
                    val checkpoints = RunCheckpointRepositoryImpl(sessions, storage)
                    RestoreRunSessionUseCase(sessions, checkpoints, calculator, history::hasRunForSession)()
                    val id = checkNotNull(sessions.sessionState.value.sessionId)
                    val interrupted = object : RunCheckpointRepository by checkpoints {
                        override suspend fun clear() {
                            if (mode == "hold") {
                                marker.writeText("committed")
                                delay(60_000)
                            }
                            throw IOException("interrupted cleanup")
                        }
                    }
                    val save = SaveRunUseCase(RunResultFinalizer(sessions, interrupted), history) { byteArrayOf(1) }
                    assertEquals(RunResultOutcome.CLEANUP_FAILED, save(id))
                } finally {
                    db.close()
                }
            }
            val reopened = open()
            try {
                val history = MainRepositoryImpl(reopened.getRunDao())
                val sessions = RunSessionRepositoryImpl(MockGpsStatusClient(), scope)
                val checkpoints = RunCheckpointRepositoryImpl(sessions, storage)
                val saved = history.getAllRunsSortedByDate().first().single()
                assertNotNull(saved.sessionId)
                assertEquals(saved.sessionId, checkNotNull(checkpoints.load()).sessionId)
                RestoreRunSessionUseCase(sessions, checkpoints, calculator, history::hasRunForSession)()
                assertEquals(RunStatus.IDLE, sessions.sessionState.value.status)
                assertNull(checkpoints.load())
                history.insertRun(saved.copy(id = null, timeInMillis = 1L), emptyList())
                val only = history.getAllRunsSortedByDate().first().single()
                assertEquals(saved.id, only.id)
                assertEquals(10_000L, only.timeInMillis)
                assertEquals(listOf(listOf(RunPoint(37.0, 127.0))), history.getRunPath(checkNotNull(only.id)))
            } finally {
                reopened.close()
            }
        } finally {
            scope.cancel()
            context.deleteDatabase(name)
            marker.delete()
            storage.clearData()
            dir.delete()
        }
    }
}
