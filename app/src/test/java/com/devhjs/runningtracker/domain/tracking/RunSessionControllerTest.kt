package com.devhjs.runningtracker.domain.tracking

import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.location.LocationFix
import com.devhjs.runningtracker.domain.location.TrackingLocationClient
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunSessionController.Event
import com.devhjs.runningtracker.domain.tracking.location.GpsSignal
import com.devhjs.runningtracker.domain.tracking.location.RunLocationFilter
import com.devhjs.runningtracker.domain.usecase.DiscardRunUseCase
import com.devhjs.runningtracker.domain.usecase.RunResultFinalizer
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RunSessionControllerTest {
    private val storage = FakeTempRunDataSource()
    private val events = mutableListOf<Event>()
    private val points = MutableSharedFlow<LocationFix>()
    private val locations = object : TrackingLocationClient {
        override fun trackingFixes() = points
    }

    private fun TestScope.controller(
        source: TempRunDataSource = storage,
        client: TrackingLocationClient = locations
    ) = RunSessionController(
        testRunningManager(
            RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope),
            source,
            RunCalculator { a, b -> kotlin.math.abs(a.latitude - b.latitude).toFloat() }
        ),
        client,
        MonotonicClock { testScheduler.currentTime },
        { RunLocationFilter(it, { a, b -> kotlin.math.abs(a.latitude - b.latitude).toFloat() }) },
        backgroundScope,
        events::add
    )

    @Test
    fun duplicateStartUsesOneLocationCollectorAndOneCheckpointClock() = runTest {
        val controller = controller()
        controller.startOrResume()
        controller.startOrResume()
        runCurrent()
        assertEquals(1, points.subscriptionCount.value)
        assertEquals(1, storage.persistCallCount)
        points.emit(LocationFix(RunPoint(37.0, 127.0, accuracyMeters = 5f), 0))
        advanceTimeBy(2_345)
        controller.startOrResume()
        advanceTimeBy(2_655)
        runCurrent()
        assertEquals(5_000L, storage.savedState?.timeInMillis)
        assertEquals(2, storage.persistCallCount)
        assertEquals(1, storage.savedState?.pathPoints?.single()?.size)
        assertEquals(1, points.subscriptionCount.value)
    }

    @Test
    fun pauseStopsBothJobsAndResumeExcludesPausedTime() = runTest {
        val controller = controller()
        controller.startOrResume()
        advanceTimeBy(3_456)
        controller.pause()
        runCurrent()
        assertEquals(0, points.subscriptionCount.value)
        assertEquals(3_456L, storage.savedState?.timeInMillis)
        assertEquals(RunStatus.PAUSED, storage.savedState?.status)
        advanceTimeBy(60_000)
        assertEquals(2, storage.persistCallCount)
        controller.startOrResume()
        advanceTimeBy(1_544)
        runCurrent()
        assertEquals(5_000L, controller.sessionState.value.durationInMillis)
        assertEquals(4, storage.persistCallCount)
        assertEquals(2, storage.savedState?.pathPoints?.size)
        assertEquals(1, points.subscriptionCount.value)
    }

    @Test
    fun finishKeepsResultUntilExplicitStop() = runTest {
        val controller = controller()
        controller.startOrResume()
        advanceTimeBy(1_234)
        controller.finish()
        runCurrent()
        val result = controller.sessionState.value
        assertEquals(RunStatus.FINISHED, result.status)
        assertEquals(1_234L, result.durationInMillis)
        assertEquals(0, points.subscriptionCount.value)
        assertEquals(RunStatus.FINISHED, storage.savedState?.status)
        controller.pause()
        advanceTimeBy(8_000)
        assertEquals(result, controller.sessionState.value)
        controller.startOrResume()
        runCurrent()
        assertEquals(result.sessionId, controller.sessionState.value.sessionId)
        assertEquals(2, controller.sessionState.value.pathPoints.size)
        controller.stop().join()
        advanceTimeBy(10_000)
        assertEquals(RunStatus.IDLE, controller.sessionState.value.status)
        assertEquals(0, points.subscriptionCount.value)
        assertNull(storage.savedState)
    }

    @Test
    fun restoreRequiresAnotherTapAndDoesNotOverwriteFile() = runTest {
        storage.savedState = RunCheckpoint(12_345L, listOf(emptyList()))
        val controller = controller()
        controller.startOrResume()
        // 1.6.0 거리 복구는 테스트 스케줄러 밖의 Default에서 수행된다.
        controller.sessionState.first { it.status == RunStatus.PAUSED }
        runCurrent()
        assertEquals(listOf(Event.RESTORED), events)
        assertEquals(RunStatus.PAUSED, controller.sessionState.value.status)
        assertEquals(0, points.subscriptionCount.value)
        assertEquals(0, storage.persistCallCount)
        controller.startOrResume()
        runCurrent()
        assertEquals(RunStatus.RUNNING, controller.sessionState.value.status)
        assertEquals(12_345L, controller.sessionState.value.durationInMillis)
    }

    @Test
    fun discardingRestoredSessionWithoutForegroundStartClosesService() = runTest {
        val sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        storage.savedState = RunCheckpoint(12_345L, emptyList(), "previous", distanceInMeters = 0f)
        val manager = testRunningManager(sessions, storage, RunCalculator { _, _ -> 0f })
        val controller = RunSessionController(
            manager, locations, MonotonicClock { 0L },
            { RunLocationFilter(it, { _, _ -> 0f }) }, backgroundScope, events::add
        )
        controller.restore()
        runCurrent()
        assertEquals(RunStatus.PAUSED, controller.sessionState.value.status)
        val checkpoints = RunCheckpointRepositoryImpl(sessions, storage)
        val discard = DiscardRunUseCase(RunResultFinalizer(sessions, checkpoints))
        discard("previous")
        runCurrent()
        assertEquals(listOf(Event.RESULT_CLOSED), events)
    }

    @Test
    fun stopDuringRestorePreventsLateStart() = runTest {
        val read = CompletableDeferred<RunCheckpoint>()
        val controller = controller(object : TempRunDataSource by storage {
            override suspend fun restoreState() = read.await()
        })
        controller.startOrResume()
        runCurrent()
        assertEquals(RunStatus.RESTORING, controller.sessionState.value.status)
        controller.stop().join()
        read.complete(RunCheckpoint(99_000L, emptyList()))
        advanceTimeBy(6_000)
        assertEquals(RunStatus.IDLE, controller.sessionState.value.status)
        assertEquals(0, storage.persistCallCount)
        assertTrue(events.isEmpty())
    }

    @Test
    fun failedReadBlocksStartAndFailedClearIsReported() = runTest {
        val controller = controller(object : TempRunDataSource by storage {
            override suspend fun restoreState(): RunCheckpoint = throw IOException()
            override suspend fun clearData(): Unit = throw IOException()
        })
        controller.startOrResume()
        runCurrent()
        assertEquals(RunStatus.IDLE, controller.sessionState.value.status)
        assertEquals(0, storage.persistCallCount)
        controller.stop().join()
        assertEquals(listOf(Event.RESTORE_FAILED, Event.CLEAR_FAILED), events)
    }

    @Test
    fun repeatedWriteFailuresWarnOnceUntilSuccessfulRetry() = runTest {
        var failing = true
        val controller = controller(object : TempRunDataSource by storage {
            override suspend fun persistState(checkpoint: RunCheckpoint) {
                if (failing) throw IOException()
                storage.persistState(checkpoint)
            }
        })
        controller.startOrResume()
        advanceTimeBy(6_000)
        assertEquals(listOf(Event.SAVE_FAILED), events)
        failing = false
        advanceTimeBy(5_000)
        assertEquals(10_000L, storage.savedState?.timeInMillis)
        failing = true
        advanceTimeBy(5_000)
        assertEquals(listOf(Event.SAVE_FAILED, Event.SAVE_FAILED), events)
        assertTrue(controller.sessionState.value.isTracking)
    }

    @Test
    fun locationPermissionLostWhileTrackingPausesAndSaves() = runTest {
        val controller = controller(client = object : TrackingLocationClient {
            override fun trackingFixes() = flow<LocationFix> {
                emit(LocationFix(RunPoint(37.0, 127.0, accuracyMeters = 5f), 0))
                kotlinx.coroutines.delay(1_230)
                throw SecurityException()
            }
        })
        controller.startOrResume()
        advanceTimeBy(8_000)
        assertEquals(listOf(Event.LOCATION_DENIED), events)
        assertEquals(RunStatus.PAUSED, storage.savedState?.status)
        assertEquals(1_230L, storage.savedState?.timeInMillis)
        assertEquals(1, storage.savedState?.pathPoints?.single()?.size)
    }

    @Test
    fun confirmedMotionPersistsButSignalGapsAndPauseNeverAddDistance() = runTest {
        val controller = controller()
        controller.startOrResume()
        runCurrent()
        suspend fun sample(at: Long = testScheduler.currentTime) {
            points.emit(LocationFix(RunPoint((at / 1000 % 4) * 10.0, 127.0, accuracyMeters = 5f), at, 10f, 0.2f))
            runCurrent()
        }
        sample()
        advanceTimeBy(1_000)
        sample()
        advanceTimeBy(1_000)
        sample()
        assertEquals(20f, controller.sessionState.value.stats.distanceInMeters)
        advanceTimeBy(11_000)
        runCurrent()
        assertEquals(GpsSignal.WEAK, controller.sessionState.value.gpsSignal)
        sample()
        assertEquals(listOf(3, 1), controller.sessionState.value.pathPoints.map { it.size })
        controller.pause()
        runCurrent()
        advanceTimeBy(3_000)
        controller.startOrResume()
        runCurrent()
        assertEquals(GpsSignal.SEARCHING, controller.sessionState.value.gpsSignal)
        sample(testScheduler.currentTime - 1)
        assertTrue(controller.sessionState.value.pathPoints.last().isEmpty())
        sample()
        controller.finish()
        runCurrent()
        assertEquals(listOf(3, 1, 1), storage.savedState!!.pathPoints.map { it.size })
        assertEquals(20f, storage.savedState!!.distanceInMeters)
    }
}
