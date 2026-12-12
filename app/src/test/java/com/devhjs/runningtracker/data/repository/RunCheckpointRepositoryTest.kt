package com.devhjs.runningtracker.data.repository

import android.content.Context
import com.devhjs.runningtracker.data.datasource.TempRunDataSourceImpl
import com.devhjs.runningtracker.data.datasource.writeAtomically
import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class RunCheckpointRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = folder.root.resolve("temp_run_state.json")
    private val storage by lazy {
        TempRunDataSourceImpl(mockk<Context> {
            every { filesDir } returns folder.root
            every { noBackupFilesDir } returns folder.root
        })
    }
    private val checkpoint = RunCheckpoint(
        timeInMillis = 12_345L,
        pathPoints = listOf(
            listOf(RunPoint(37.2, 127.0, 123L, 4.5f), RunPoint(37.3, 127.1)),
            emptyList()
        ),
        sessionId = "original",
        startedAt = 100L,
        status = RunStatus.RUNNING,
        distanceInMeters = 123.45f
    )

    @Test
    fun roundTripPreservesMetadataAndAlwaysRestoresPaused() = runTest {
        for (status in listOf(RunStatus.RUNNING, RunStatus.PAUSED, RunStatus.FINISHED)) {
            val saved = checkpoint.copy(status = status)
            storage.persistState(saved)
            assertEquals(saved, storage.restoreState())
            val sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
            val manager = testRunningManager(sessions, storage, RunCalculator { _, _ -> error("recalculated") })
            manager.restoreState()
            val restored = sessions.sessionState.value
            assertEquals(RunStatus.PAUSED, restored.status)
            assertEquals(saved.sessionId, restored.sessionId)
            assertEquals(saved.startedAt, restored.startedAt)
            assertEquals(saved.distanceInMeters, restored.stats.distanceInMeters)
            assertEquals(saved.timeInMillis, restored.durationInMillis)
            assertEquals(saved.pathPoints, restored.pathPoints)
        }
    }

    @Test
    fun partialWriteAndOrphanStagingFileLeaveLastGoodCheckpointReadable() = runTest {
        storage.persistState(checkpoint)
        val failure = runCatching {
            file.writeAtomically {
                it.write(1)
                throw IOException("disk full")
            }
        }
        assertTrue(failure.exceptionOrNull() is IOException)
        folder.root.resolve("temp_run_state.json.new").writeText("{")
        assertEquals(checkpoint, storage.restoreState())
        storage.clearData()
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test
    fun invalidWriteDoesNotReplacePreviousFile() = runTest {
        storage.persistState(checkpoint)
        assertTrue(runCatching { storage.persistState(checkpoint.copy(timeInMillis = -1)) }.isFailure)
        assertEquals(checkpoint, storage.restoreState())
    }

    @Test
    fun corruptOrUnsupportedFileIsPreservedAndReportedSeparatelyFromMissing() = runTest {
        val sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val manager = testRunningManager(sessions, storage, RunCalculator { _, _ -> 0f })
        val inputs = listOf(
            "{",
            """{"timeInMillis":1,"pathPoints":[],"version":99}""",
            """{"timeInMillis":1,"pathPoints":[[{"lat":95,"lng":0}]]}"""
        )
        for (input in inputs) {
            file.writeText(input)
            assertTrue(runCatching { manager.restoreState() }.exceptionOrNull() is IOException)
            assertEquals(RunSessionState(), sessions.sessionState.value)
            assertNull(storage.restoreState())
        }
        storage.persistState(checkpoint)
        assertEquals(inputs.sorted(), folder.root.listFiles()!!.filter { it != file }.map { it.readText() }.sorted())
    }

    @Test
    fun cancelledReadResetsRestoringAndReleasesLock() = runTest {
        val sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val pending = CompletableDeferred<RunCheckpoint>()
        val source = object : TempRunDataSource by FakeTempRunDataSource() {
            override suspend fun restoreState() = pending.await()
        }
        val manager = testRunningManager(sessions, source, RunCalculator { _, _ -> 0f })
        val reading = launch(start = CoroutineStart.UNDISPATCHED) { manager.restoreState() }
        assertEquals(RunStatus.RESTORING, sessions.sessionState.value.status)
        reading.cancelAndJoin()
        assertEquals(RunSessionState(), sessions.sessionState.value)
        manager.stopRun()
    }

    @Test
    fun stopWaitsForInFlightWriteAndOldRequestsCannotOverwriteNextSession() = runTest {
        val sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val release = CompletableDeferred<Unit>()
        val fake = FakeTempRunDataSource()
        val source = object : TempRunDataSource by fake {
            override suspend fun persistState(checkpoint: RunCheckpoint) {
                release.await()
                fake.persistState(checkpoint)
            }
        }
        val repo = RunCheckpointRepositoryImpl(sessions, source)
        sessions.update { it.copy(sessionId = "first", status = RunStatus.RUNNING) }
        val writing = launch(start = CoroutineStart.UNDISPATCHED) { repo.saveCurrent("first") }
        sessions.update { RunSessionState() }
        val clearing = launch(start = CoroutineStart.UNDISPATCHED) { repo.clear() }
        assertFalse(clearing.isCompleted)
        release.complete(Unit)
        writing.join()
        clearing.join()
        assertNull(repo.load())
        repo.saveCurrent("first")
        assertNull(repo.load())
        sessions.update { it.copy(sessionId = "second", status = RunStatus.PAUSED) }
        repo.saveCurrent("second")
        repo.saveCurrent("first")
        assertEquals("second", repo.load()?.sessionId)
        assertEquals(2, fake.persistCallCount)
    }
}
