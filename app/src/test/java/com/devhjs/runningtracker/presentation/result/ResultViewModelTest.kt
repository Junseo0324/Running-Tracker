package com.devhjs.runningtracker.presentation.result

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.region.CountryProvider
import com.devhjs.runningtracker.domain.repository.MainRepository
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.usecase.DiscardRunUseCase
import com.devhjs.runningtracker.domain.usecase.RunResultFinalizer
import com.devhjs.runningtracker.domain.usecase.RunResultOutcome
import com.devhjs.runningtracker.domain.usecase.SaveRunUseCase
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.devhjs.runningtracker.presentation.navigation.Screen
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ResultViewModelTest {
    private val history = mockk<MainRepository>(relaxUnitFun = true)
    private val checkpoints = mockk<RunCheckpointRepository>(relaxUnitFun = true)
    private lateinit var vm: ResultViewModel

    private fun TestScope.setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val sessions = RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope)
        sessions.update { RunSessionState(sessionId = "run", status = RunStatus.FINISHED) }
        val finalizer = RunResultFinalizer(sessions, checkpoints)
        vm = ResultViewModel(
            sessions,
            SaveRunUseCase(finalizer, history) { byteArrayOf(1) },
            DiscardRunUseCase(finalizer),
            object : CountryProvider {
                override fun currentCountryCode() = "US"
            }
        )
    }

    @After
    fun tearDown() {
        if (::vm.isInitialized) vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun discardNeedsConfirmationAndDismissalKeepsResult() = runTest {
        setup()
        vm.event.test {
            vm.onAction(ResultAction.OnDiscardConfirm)
            vm.onAction(ResultAction.OnDiscardClick)
            assertTrue(vm.state.value.showDiscardDialog)
            vm.onAction(ResultAction.OnDiscardDismiss)
            assertFalse(vm.state.value.showDiscardDialog)
            expectNoEvents()
            coVerify(exactly = 0) { checkpoints.clear() }
            vm.onAction(ResultAction.OnDiscardClick)
            vm.onAction(ResultAction.OnDiscardConfirm)
            assertEquals(ResultEvent.Navigate(Screen.HomeScreen.route), awaitItem())
            coVerify(exactly = 1) { checkpoints.clear() }
            coVerify(exactly = 0) { history.insertRun(any(), any()) }
        }
    }

    @Test
    fun saveFailureStaysOnScreenAndRetryNavigatesOnce() = runTest {
        setup()
        coEvery { history.insertRun(any(), any()) } throws IOException() andThen Unit
        vm.event.test {
            vm.onAction(ResultAction.OnSaveClick)
            expectNoEvents()
            assertFalse(vm.state.value.busy)
            assertEquals(RunResultOutcome.SAVE_FAILED, vm.state.value.error)
            vm.onAction(ResultAction.OnSaveClick)
            assertEquals(ResultEvent.Navigate(Screen.HomeScreen.route), awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun discardFailureRestoresControlsAndDoesNotNavigate() = runTest {
        setup()
        coEvery { checkpoints.clear() } throws IOException()
        vm.event.test {
            vm.onAction(ResultAction.OnDiscardClick)
            vm.onAction(ResultAction.OnDiscardConfirm)
            expectNoEvents()
            assertFalse(vm.state.value.busy)
            assertEquals(RunResultOutcome.CLEANUP_FAILED, vm.state.value.error)
        }
    }
}
