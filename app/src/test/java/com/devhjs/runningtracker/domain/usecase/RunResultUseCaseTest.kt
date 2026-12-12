package com.devhjs.runningtracker.domain.usecase

import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.model.Run
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunResultPhase
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStats
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.repository.MainRepository
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RunResultUseCaseTest {
    private val history = mockk<MainRepository>(relaxUnitFun = true)
    private val storage = FakeTempRunDataSource()
    private val original = RunSessionState(
        sessionId = "run",
        startedAt = 1234L,
        status = RunStatus.FINISHED,
        stats = RunStats(1234.5f, 600_000L),
        pathPoints = listOf(listOf(RunPoint(37.0, 127.0)), listOf(RunPoint(37.1, 127.0)))
    )
    private lateinit var sessions: RunSessionRepositoryImpl
    private lateinit var checkpoints: RunCheckpointRepositoryImpl
    private lateinit var save: SaveRunUseCase
    private lateinit var discard: DiscardRunUseCase

    private suspend fun TestScope.prepare(renderer: RunThumbnailRenderer = RunThumbnailRenderer { byteArrayOf(1) }) {
        sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        sessions.update { original }
        checkpoints = RunCheckpointRepositoryImpl(sessions, storage)
        checkpoints.saveCurrent("run")
        save = SaveRunUseCase(RunResultFinalizer(sessions, checkpoints), history, renderer)
        discard = DiscardRunUseCase(RunResultFinalizer(sessions, checkpoints))
    }

    @Test
    fun saveUsesOneSnapshotAndClearsOnlyAfterInsert() = runTest {
        prepare()
        val record = slot<Run>()
        coEvery { history.insertRun(capture(record), original.pathPoints) } coAnswers {
            assertNotNull(storage.savedState)
            sessions.update { it.copy(isGpsEnabled = false) }
        }
        assertEquals(RunResultOutcome.COMPLETED, save("run"))
        assertEquals("run", record.captured.sessionId)
        assertEquals(1234L, record.captured.timestamp)
        assertEquals(1234, record.captured.distanceInMeters)
        assertEquals(600_000L, record.captured.timeInMillis)
        assertEquals(original.stats.avgSpeedInKmh, record.captured.avgSpeedInKMH, 0f)
        assertEquals(original.stats.caloriesBurned, record.captured.caloriesBurned)
        assertNull(storage.savedState)
        assertEquals(RunSessionState(isGpsEnabled = false), sessions.sessionState.value)
        assertEquals(RunResultOutcome.IGNORED, save("run"))
        coVerify(exactly = 1) { history.insertRun(any(), any()) }
    }

    @Test
    fun competingSaveDiscardAndResumeCannotReplaceInFlightResult() = runTest {
        val rendering = CompletableDeferred<ByteArray>()
        prepare { rendering.await() }
        val first = async(start = CoroutineStart.UNDISPATCHED) { save("run") }
        assertEquals(RunResultPhase.SAVING, sessions.sessionState.value.resultPhase)
        assertEquals(RunResultOutcome.IGNORED, save("run"))
        assertEquals(RunResultOutcome.IGNORED, discard("run"))
        val manager = testRunningManager(sessions, storage, RunCalculator { _, _ -> 0f })
        manager.startResumeRun()
        manager.stopRun()
        assertEquals(RunStatus.FINISHED, sessions.sessionState.value.status)
        assertNotNull(storage.savedState)
        rendering.complete(byteArrayOf(1))
        assertEquals(RunResultOutcome.COMPLETED, first.await())
        coVerify(exactly = 1) { history.insertRun(any(), original.pathPoints) }
        assertEquals(1, storage.clearCallCount)
    }

    @Test
    fun insertFailurePreservesCheckpointAndAllowsRetry() = runTest {
        prepare()
        coEvery { history.insertRun(any(), any()) } throws IOException("disk full") andThen Unit
        assertEquals(RunResultOutcome.SAVE_FAILED, save("run"))
        assertEquals(original, sessions.sessionState.value)
        assertNotNull(storage.savedState)
        assertEquals(0, storage.clearCallCount)
        assertEquals(RunResultOutcome.COMPLETED, save("run"))
        assertEquals(1, storage.clearCallCount)
    }

    @Test
    fun thumbnailFailureCannotDeleteOrInsert() = runTest {
        prepare { throw IOException() }
        assertEquals(RunResultOutcome.SAVE_FAILED, save("run"))
        assertEquals(original, sessions.sessionState.value)
        assertNotNull(storage.savedState)
        coVerify(exactly = 0) { history.insertRun(any(), any()) }
    }

    @Test
    fun cleanupRetryAfterCommitDoesNotRenderOrInsertAgain() = runTest {
        prepare()
        val cleanup = mockk<RunCheckpointRepository>()
        coEvery { cleanup.clear() } throws IOException() andThen Unit
        val finalizer = RunResultFinalizer(sessions, cleanup)
        var renders = 0
        val saveToDb = SaveRunUseCase(finalizer, history) {
            renders++
            byteArrayOf(1)
        }
        assertEquals(RunResultOutcome.CLEANUP_FAILED, saveToDb("run"))
        assertEquals(RunResultPhase.SAVED_PENDING_CLEANUP, sessions.sessionState.value.resultPhase)
        assertEquals(RunResultOutcome.IGNORED, discard("run"))
        assertEquals(RunResultOutcome.COMPLETED, saveToDb("run"))
        assertEquals(1, renders)
        coVerify(exactly = 1) { history.insertRun(any(), any()) }
        assertEquals(RunStatus.IDLE, sessions.sessionState.value.status)
    }

    @Test
    fun staleOrActiveSessionCannotBeSavedOrDiscarded() = runTest {
        prepare()
        assertEquals(RunResultOutcome.IGNORED, discard("old"))
        assertEquals(RunResultOutcome.IGNORED, save("old"))
        sessions.update { it.copy(status = RunStatus.RUNNING) }
        assertEquals(RunResultOutcome.IGNORED, save("run"))
        assertEquals(RunResultOutcome.IGNORED, discard("run"))
        assertNotNull(storage.savedState)
        assertEquals(0, storage.clearCallCount)
        coVerify(exactly = 0) { history.insertRun(any(), any()) }
    }

    @Test
    fun discardOnlyClearsCheckpointAndSession() = runTest {
        prepare()
        assertEquals(RunResultOutcome.COMPLETED, discard("run"))
        assertEquals(RunResultOutcome.IGNORED, discard("run"))
        assertEquals(1, storage.clearCallCount)
        assertEquals(RunStatus.IDLE, sessions.sessionState.value.status)
        coVerify(exactly = 0) { history.insertRun(any(), any()) }
    }

    @Test
    fun leavingScreenDuringCommitDoesNotInterruptCleanup() = runTest {
        prepare()
        val commit = CompletableDeferred<Unit>()
        coEvery { history.insertRun(any(), any()) } coAnswers { commit.await() }
        val request = launch(start = CoroutineStart.UNDISPATCHED) { save("run") }
        request.cancel()
        commit.complete(Unit)
        request.join()
        assertTrue(request.isCancelled)
        assertEquals(RunStatus.IDLE, sessions.sessionState.value.status)
        assertNull(storage.savedState)
    }
}
