package com.devhjs.runningtracker.presentation.navigation

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.datasource.ArchivedCheckpointException
import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.location.LocationClient
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import com.devhjs.runningtracker.presentation.home.HomeAction
import com.devhjs.runningtracker.presentation.home.HomeEvent
import com.devhjs.runningtracker.presentation.home.HomeViewModel
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RecoveryViewModelTest {
    private val checkpoint = RunCheckpoint(
        timeInMillis = 45_000, pathPoints = emptyList(), sessionId = "original",
        status = RunStatus.RUNNING, distanceInMeters = 125f
    )

    private fun TestScope.manager(storage: TempRunDataSource) = testRunningManager(
        RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope),
        storage,
        RunCalculator { _, _ -> 0f }
    )

    @After
    fun reset() = Dispatchers.resetMain()

    @Test
    fun recoveredRunCanBeReviewedWithoutTrackingOrLocationAccess() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val storage = FakeTempRunDataSource().apply { savedState = checkpoint }
        val manager = manager(storage)
        val vm = RecoveryViewModel(manager)
        val home = HomeViewModel(mockk<LocationClient>(), manager)
        try {
            assertEquals(RecoveryStatus.READY, vm.status.value)
            assertTrue(home.state.value.recovered)
            assertEquals(RunStatus.PAUSED, home.state.value.status)
            assertEquals(45L, home.state.value.elapsedSeconds)
            assertEquals(125f, home.state.value.distanceInMeters)
            home.event.test {
                home.onAction(HomeAction.OnReviewClick)
                assertEquals(HomeEvent.Navigate(Screen.ResultScreen.route), awaitItem())
                home.onAction(HomeAction.OnStartClick)
                assertEquals(HomeEvent.Navigate(Screen.RunScreen.route), awaitItem())
                assertEquals(checkpoint, storage.savedState)
                assertEquals(0, storage.clearCallCount)
                assertEquals(0, storage.persistCallCount)
                manager.startResumeRun()
                assertEquals("original", manager.sessionState.value.sessionId)
                assertFalse(home.state.value.recovered)
                home.onAction(HomeAction.OnReviewClick)
                expectNoEvents()
            }
        } finally {
            home.viewModelScope.cancel()
        }
    }

    @Test
    fun concurrentServiceAndUiWaitForTheSameCheckpoint() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var reads = 0
        val pending = CompletableDeferred<RunCheckpoint>()
        val manager = manager(object : TempRunDataSource by FakeTempRunDataSource() {
            override suspend fun restoreState(): RunCheckpoint {
                reads++
                return pending.await()
            }
        })
        val service = launch { manager.restoreState() }
        runCurrent()
        val vm = RecoveryViewModel(manager)
        assertEquals(RecoveryStatus.CHECKING, vm.status.value)
        pending.complete(checkpoint)
        service.join()
        runCurrent()
        assertEquals(RecoveryStatus.READY, vm.status.value)
        assertEquals(1, reads)
        assertEquals(RunStatus.PAUSED, manager.sessionState.value.status)
    }

    @Test
    fun transientFailureRetriesWithoutStartingANewSession() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var reads = 0
        val manager = manager(object : TempRunDataSource by FakeTempRunDataSource() {
            override suspend fun restoreState(): RunCheckpoint {
                if (++reads == 1) throw IOException()
                return checkpoint
            }
        })
        val vm = RecoveryViewModel(manager)
        assertEquals(RecoveryStatus.RETRY, vm.status.value)
        vm.acknowledgeArchive()
        assertEquals(RecoveryStatus.RETRY, vm.status.value)
        vm.retry()
        vm.retry()
        assertEquals(2, reads)
        assertEquals("original", manager.sessionState.value.sessionId)
        assertEquals(RecoveryStatus.READY, vm.status.value)
    }

    @Test
    fun archivedFileRequiresAcknowledgementInsteadOfRetry() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val manager = manager(object : TempRunDataSource by FakeTempRunDataSource() {
            override suspend fun restoreState(): RunCheckpoint = throw ArchivedCheckpointException()
        })
        val vm = RecoveryViewModel(manager)
        vm.retry()
        assertEquals(RecoveryStatus.ARCHIVED, vm.status.value)
        vm.acknowledgeArchive()
        assertEquals(RecoveryStatus.READY, vm.status.value)
        assertEquals(RunStatus.IDLE, manager.sessionState.value.status)
    }
}
