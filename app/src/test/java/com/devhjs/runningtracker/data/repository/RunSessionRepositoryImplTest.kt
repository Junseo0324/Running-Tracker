package com.devhjs.runningtracker.data.repository

import app.cash.turbine.test
import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStats
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.tracking.location.GpsSignal
import com.devhjs.runningtracker.domain.tracking.location.LocationDecision
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RunSessionRepositoryImplTest {
    private val calculator = RunCalculator { _, _ -> 10f }

    @Test
    fun `시작과 구간 생성은 하나의 상태로 발행하고 중복 시작은 무시한다`() = runTest {
        val repository = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val manager = testRunningManager(repository, FakeTempRunDataSource(), calculator)
        assertSame(repository.sessionState, manager.sessionState)
        repository.sessionState.test {
            assertEquals(RunSessionState(), awaitItem())
            manager.startResumeRun()
            val first = awaitItem()
            assertEquals(RunStatus.RUNNING, first.status)
            assertNotNull(first.sessionId)
            assertNotNull(first.startedAt)
            assertTrue(first.pathPoints.single().isEmpty())

            manager.startResumeRun()
            expectNoEvents()
            manager.pauseRun()
            assertEquals(first.copy(status = RunStatus.PAUSED), awaitItem())
            manager.startResumeRun()
            val resumed = awaitItem()
            assertEquals(first.sessionId, resumed.sessionId)
            assertEquals(first.startedAt, resumed.startedAt)
            assertEquals(2, resumed.pathPoints.size)
        }
    }

    @Test
    fun `마지막 초 미만의 시간까지 일시정지 상태와 함께 발행한다`() = runTest {
        val repository = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val manager = testRunningManager(repository, FakeTempRunDataSource(), calculator)
        manager.startResumeRun()
        manager.updateDuration(1_000L)
        manager.sessionState.test {
            val running = awaitItem()
            manager.pauseRun(1_743L)
            val paused = awaitItem()
            assertEquals(RunStatus.PAUSED, paused.status)
            assertEquals(1_743L, paused.durationInMillis)
            assertEquals(running.sessionId, paused.sessionId)
            manager.pauseRun(8_000L)
            expectNoEvents()
        }
        manager.startResumeRun()
        assertEquals(1_743L, manager.sessionState.value.durationInMillis)
    }

    @Test
    fun `일시정지 후 늦게 도착한 좌표와 시간은 반영하지 않는다`() = runTest {
        val repository = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val manager = testRunningManager(repository, FakeTempRunDataSource(), calculator)
        manager.startResumeRun()
        manager.updateDuration(3_000L)
        manager.applyLocation(LocationDecision(GpsSignal.GOOD, listOf(RunPoint(37.5, 127.0))))
        manager.pauseRun()
        val paused = manager.sessionState.value
        manager.applyLocation(LocationDecision(GpsSignal.GOOD, listOf(RunPoint(37.8, 127.0))))
        manager.updateDuration(9_000L)
        assertEquals(paused, manager.sessionState.value)
    }

    @Test
    fun `GPS 변경은 운동을 유지하고 종료는 GPS 상태만 남긴다`() = runTest {
        val gps = FakeGpsStatusClient()
        val repository = RunSessionRepositoryImpl(gps, backgroundScope)
        val manager = testRunningManager(repository, FakeTempRunDataSource(), calculator)
        manager.startResumeRun()
        manager.updateDuration(5_000L)
        val running = manager.sessionState.value
        gps.emit(false)
        assertEquals(running.copy(isGpsEnabled = false), manager.sessionState.first { !it.isGpsEnabled })
        manager.stopRun()
        assertEquals(RunSessionState(isGpsEnabled = false), manager.sessionState.value)
        manager.startResumeRun()
        assertNotEquals(running.sessionId, manager.sessionState.value.sessionId)
    }

    @Test
    fun `복구할 파일이 없으면 대기 상태로 돌아간다`() = runTest {
        val repository = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val manager = testRunningManager(repository, FakeTempRunDataSource(), calculator)
        manager.restoreState()
        assertEquals(RunSessionState(), manager.sessionState.value)
    }

    @Test
    fun `복구 완료 시 시간과 경로를 함께 발행하고 자동 재개하지 않는다`() = runTest {
        val repository = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val path = listOf(listOf(RunPoint(37.5, 127.0)))
        val storage = FakeTempRunDataSource().apply { savedState = RunCheckpoint(9_000L, path) }
        val manager = testRunningManager(repository, storage, calculator)
        manager.sessionState.test {
            assertEquals(RunStatus.IDLE, awaitItem().status)
            manager.restoreState()
            assertEquals(RunStatus.RESTORING, awaitItem().status)
            val restored = awaitItem()
            assertEquals(RunStatus.PAUSED, restored.status)
            assertEquals(9_000L, restored.durationInMillis)
            assertEquals(path, restored.pathPoints)
            assertNull(restored.startedAt)
        }
    }

    @Test
    fun `이미 종료한 세션의 복구가 늦게 끝나도 새 운동을 덮어쓰지 않는다`() = runTest {
        val repository = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        val pending = CompletableDeferred<RunCheckpoint>()
        val storage = object : TempRunDataSource by FakeTempRunDataSource() {
            override suspend fun restoreState() = pending.await()
        }
        val manager = testRunningManager(repository, storage, calculator)
        val restoring = launch { manager.restoreState() }
        manager.sessionState.first { it.status == RunStatus.RESTORING }
        val stopping = launch { manager.stopRun() }
        manager.sessionState.first { it.status == RunStatus.IDLE }
        manager.startResumeRun()
        val running = manager.sessionState.value
        pending.complete(RunCheckpoint(90_000L, listOf(listOf(RunPoint(37.5, 127.0)))))
        restoring.join()
        stopping.join()
        assertEquals(running, manager.sessionState.value)
    }

    @Test
    fun `시간만 바뀌면 거리는 유지하고 평균 속도만 다시 계산한다`() {
        val stats = RunStats(distanceInMeters = 5_000f, durationInMillis = 0L)
        assertEquals(0f, stats.avgSpeedInKmh, 0f)
        val finished = stats.copy(durationInMillis = 1_800_000L)
        assertEquals(10f, finished.avgSpeedInKmh, 0.001f)
        assertEquals(300, finished.caloriesBurned)
    }
}
