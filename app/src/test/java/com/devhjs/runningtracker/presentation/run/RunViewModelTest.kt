package com.devhjs.runningtracker.presentation.run

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import com.devhjs.runningtracker.presentation.navigation.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RunViewModelTest {
    @Test
    fun lockSurvivesReentryAndClearsWhenTrackingStops() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val manager = testRunningManager(
            RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope),
            FakeTempRunDataSource(),
            RunCalculator { _, _ -> 0f }
        )
        val first = RunViewModel(manager)
        manager.startResumeRun()
        first.onAction(RunAction.OnToggleLock)
        first.viewModelScope.cancel()
        val reopened = RunViewModel(manager)
        try {
            assertTrue(reopened.state.value.isLocked)
            reopened.event.test {
                reopened.onAction(RunAction.OnPause)
                expectNoEvents()
                reopened.onAction(RunAction.OnToggleLock)
                reopened.onAction(RunAction.OnPause)
                assertEquals(RunEvent.Pause, awaitItem())
            }
            reopened.onAction(RunAction.OnToggleLock)
            manager.pauseRun() // 위치 권한이 사라지면 서비스가 강제로 중단할 수 있다.
            assertFalse(reopened.state.value.isLocked)
            assertTrue(reopened.state.value.canFinish)
            manager.startResumeRun()
            assertFalse(reopened.state.value.isLocked)
            reopened.onAction(RunAction.OnToggleLock)
            manager.stopRun()
            manager.startResumeRun()
            assertFalse(reopened.state.value.isLocked)
        } finally {
            reopened.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `시작 일시정지 재개 후 종료하면 측정을 멈추고 결과로 이동한다`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val manager = testRunningManager(
            RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope),
            FakeTempRunDataSource(),
            calculator = RunCalculator { _, _ -> 10f }
        )
        val vm = RunViewModel(manager)
        try {
            vm.event.test {
                val start = RunEvent.StartOrResume
                val pause = RunEvent.Pause

                vm.onAction(RunAction.OnFinish)
                expectNoEvents()
                vm.onAction(RunAction.OnResume)
                assertEquals(start, awaitItem())
                manager.startResumeRun()
                vm.onAction(RunAction.OnFinish)
                expectNoEvents()
                vm.onAction(RunAction.OnPause)
                assertEquals(pause, awaitItem())
                manager.pauseRun()
                vm.onAction(RunAction.OnResume)
                assertEquals(start, awaitItem())
                manager.startResumeRun()
                vm.onAction(RunAction.OnPause)
                assertEquals(pause, awaitItem())
                manager.pauseRun()
                vm.onAction(RunAction.OnFinish)
                assertEquals(RunEvent.Finish, awaitItem())
                assertEquals(RunEvent.Navigate(Screen.ResultScreen.route), awaitItem())
                expectNoEvents()
            }
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
