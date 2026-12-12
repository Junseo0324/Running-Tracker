package com.devhjs.runningtracker.domain.usecase

import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RestoreSavedSessionTest {
    private val pending = RunCheckpoint(
        timeInMillis = 42_000L,
        pathPoints = emptyList(),
        sessionId = "original",
        status = RunStatus.FINISHED,
        distanceInMeters = 123f
    )
    private val storage = FakeTempRunDataSource().apply { savedState = pending }
    private lateinit var sessions: RunSessionRepositoryImpl

    private fun TestScope.restoreWith(lookup: suspend (String) -> Boolean): RestoreRunSessionUseCase {
        sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        return RestoreRunSessionUseCase(
            sessions, RunCheckpointRepositoryImpl(sessions, storage), RunCalculator { _, _ -> 0f }, lookup
        )
    }

    @Test
    fun failedDatabaseLookupPreservesCheckpointForRetry() = runTest {
        val restore = restoreWith { throw IOException("unavailable") }
        assertTrue(runCatching { restore() }.exceptionOrNull() is IOException)
        assertEquals(RunStatus.IDLE, sessions.sessionState.value.status)
        assertEquals(pending, storage.savedState)
        assertEquals(0, storage.clearCallCount)
    }

    @Test
    fun finishedButUncommittedSessionRemainsRecoverable() = runTest {
        val restore = restoreWith { id ->
            assertEquals("original", id)
            false
        }
        restore()
        assertEquals(RunStatus.PAUSED, sessions.sessionState.value.status)
        assertEquals("original", sessions.sessionState.value.sessionId)
        assertEquals(42_000L, sessions.sessionState.value.durationInMillis)
        assertEquals(pending, storage.savedState)
    }

    @Test
    fun staleLookupCannotClearANewerSession() = runTest {
        val found = CompletableDeferred<Boolean>()
        val restore = restoreWith { found.await() }
        val reading = launch(start = CoroutineStart.UNDISPATCHED) { restore() }
        assertEquals(RunStatus.RESTORING, sessions.sessionState.value.status)
        val newer = pending.copy(sessionId = "new", status = RunStatus.RUNNING)
        sessions.update { RunSessionState(sessionId = "new", status = RunStatus.RUNNING) }
        storage.savedState = newer
        found.complete(true)
        reading.join()
        assertEquals(newer, storage.savedState)
        assertEquals("new", sessions.sessionState.value.sessionId)
        assertEquals(0, storage.clearCallCount)
    }
}
