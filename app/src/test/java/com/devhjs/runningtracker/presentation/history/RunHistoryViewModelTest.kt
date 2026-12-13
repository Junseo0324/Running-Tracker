package com.devhjs.runningtracker.presentation.history

import com.devhjs.runningtracker.domain.model.Run
import com.devhjs.runningtracker.domain.region.CountryProvider
import com.devhjs.runningtracker.domain.repository.MainRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RunHistoryViewModelTest {
    @Test
    fun failedHistoryQueryCanBeRetried() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val repository = mockk<MainRepository>()
            val country = mockk<CountryProvider>()
            every { country.currentCountryCode() } returns "US"
            every { repository.getHistorySummaries() } returns kotlinx.coroutines.flow.flow {
                throw java.io.IOException()
            }
            val vm = RunHistoryViewModel(repository, country)
            assertTrue(vm.state.value.loadFailed)
            assertTrue(!vm.state.value.isLoaded)
            every { repository.getHistorySummaries() } returns flowOf(emptyList())
            vm.onAction(RunHistoryAction.OnRetryLoad)
            assertTrue(!vm.state.value.loadFailed)
            assertTrue(vm.state.value.isLoaded)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun historyLoadsOnlyRequestedThumbnail() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val repository = mockk<MainRepository>()
            val country = mockk<CountryProvider>()
            every { country.currentCountryCode() } returns "US"
            val rows = (1..100).map { Run(it, 1L, 10f, 1000, 360000L, 60) }
            every { repository.getHistorySummaries() } returns flowOf(rows)
            val image = byteArrayOf(1, 2)
            coEvery { repository.getThumbnail(42) } returns image

            val viewModel = RunHistoryViewModel(repository, country)
            assertTrue(viewModel.state.value.isLoaded)
            assertEquals(rows, viewModel.state.value.runs)
            coVerify(exactly = 0) { repository.getThumbnail(any()) }
            assertArrayEquals(image, viewModel.loadThumbnail(42))
            coVerify(exactly = 1) { repository.getThumbnail(42) }
            assertTrue(viewModel.state.value.runs.all { it.img == null })
        } finally {
            Dispatchers.resetMain()
        }
    }
}
