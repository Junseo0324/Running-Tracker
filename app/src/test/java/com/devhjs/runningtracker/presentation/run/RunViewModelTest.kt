package com.devhjs.runningtracker.presentation.run

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.devhjs.runningtracker.core.Constants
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
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RunViewModelTest {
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
                val start = RunEvent.ServiceAction(Constants.ACTION_START_OR_RESUME_SERVICE)
                val pause = RunEvent.ServiceAction(Constants.ACTION_PAUSE_SERVICE)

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
                assertEquals(RunEvent.ServiceAction(Constants.ACTION_FINISH_SERVICE), awaitItem())
                assertEquals(RunEvent.Navigate(Screen.ResultScreen.route), awaitItem())
                expectNoEvents()
            }
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
