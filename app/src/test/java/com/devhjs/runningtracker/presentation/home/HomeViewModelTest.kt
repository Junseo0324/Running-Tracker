package com.devhjs.runningtracker.presentation.home

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.location.LocationClient
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.fake.FakeTempRunDataSource
import com.devhjs.runningtracker.fake.testRunningManager
import com.devhjs.runningtracker.presentation.navigation.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @Test
    fun homeReflectsLiveSessionAndReleasesLocationOnExit() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val manager = testRunningManager(
            RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope),
            FakeTempRunDataSource(),
            RunCalculator { _, _ -> 0f }
        )
        val points = MutableSharedFlow<RunPoint>()
        val home = HomeViewModel(object : LocationClient {
            override fun getLocationFlow() = points
        }, manager)
        try {
            assertFalse(home.state.value.hasSession)
            home.onAction(HomeAction.OnPermissionsResult(true))
            assertEquals(1, points.subscriptionCount.value)
            home.onAction(HomeAction.OnPermissionsResult(false))
            assertEquals(0, points.subscriptionCount.value)
            manager.startResumeRun()
            manager.updateDuration(12500)
            assertEquals(12L, home.state.value.elapsedSeconds)
            assertEquals(RunStatus.RUNNING, home.state.value.status)
            manager.pauseRun()
            assertTrue(home.state.value.hasSession)
            assertEquals(RunStatus.PAUSED, home.state.value.status)
            home.event.test {
                home.onAction(HomeAction.OnStartClick)
                assertEquals(HomeEvent.Navigate(Screen.RunScreen.route), awaitItem())
                manager.finishRun(12500)
                home.onAction(HomeAction.OnStartClick)
                assertEquals(HomeEvent.Navigate(Screen.ResultScreen.route), awaitItem())
            }
            manager.stopRun()
            assertFalse(home.state.value.hasSession)
        } finally {
            home.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
