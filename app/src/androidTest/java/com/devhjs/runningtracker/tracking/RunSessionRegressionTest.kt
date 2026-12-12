package com.devhjs.runningtracker.tracking

import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.devhjs.runningtracker.core.Constants
import com.devhjs.runningtracker.core.util.MapUtils
import com.devhjs.runningtracker.data.datasource.TempRunDataSourceImpl
import com.devhjs.runningtracker.data.local.RunningDatabase
import com.devhjs.runningtracker.data.location.MockGpsStatusClient
import com.devhjs.runningtracker.data.location.MockLocationClient
import com.devhjs.runningtracker.data.manager.RunningManagerImpl
import com.devhjs.runningtracker.data.repository.MainRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.region.CountryProvider
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase
import com.devhjs.runningtracker.presentation.navigation.Screen
import com.devhjs.runningtracker.presentation.result.ResultAction
import com.devhjs.runningtracker.presentation.result.ResultEvent
import com.devhjs.runningtracker.presentation.result.ResultViewModel
import com.devhjs.runningtracker.presentation.run.RunViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RunSessionRegressionTest {
    @Test
    fun pauseResumeAndSave_preservesSegmentsAndExcludesPausedTravel() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, RunningDatabase::class.java).build()
        val repository = MainRepositoryImpl(db.getRunDao())
        val gpsScope = CoroutineScope(Dispatchers.Default)
        val sessions = RunSessionRepositoryImpl(MockGpsStatusClient(), gpsScope)
        val checkpoints = RunCheckpointRepositoryImpl(sessions, TempRunDataSourceImpl(context))
        val calculator = RunCalculator(MapUtils::distanceBetween)
        val manager = RunningManagerImpl(
            sessions, checkpoints, calculator, RestoreRunSessionUseCase(sessions, checkpoints, calculator)
        )
        val country = object : CountryProvider {
            override fun currentCountryCode() = "US"
        }
        try {
            // 첫 좌표만 사용한다. 두 번째부터는 무작위 이동이므로 구간별 이동량을 고정한다.
            val start = MockLocationClient().getLocationFlow().first()
            fun pointAt(offset: Double) = start.copy(latitude = start.latitude + offset)
            val segments = listOf(
                listOf(start, pointAt(0.001)),
                listOf(pointAt(0.100), pointAt(0.101))
            )
            for ((index, segment) in segments.withIndex()) {
                manager.startResumeRun()
                assertTrue(manager.sessionState.value.isTracking)
                segment.forEach { manager.addLocation(it) }
                manager.updateDuration((index + 1) * 60_000L)
                manager.pauseRun()
                assertFalse(manager.sessionState.value.isTracking)
            }

            val resultDistance = withContext(Dispatchers.Main.immediate) {
                val runVm = RunViewModel(manager)
                val vm = ResultViewModel(repository, manager, country)
                try {
                    withTimeout(10_000) {
                        val result = vm.state.first { it.timeInMillis == 120_000L && it.pathPoints.size == 2 }
                        val run = runVm.state.first { it.curTimeInMillis == 120_000L }
                        assertEquals(run.pathPoints, result.pathPoints)
                        assertEquals(run.distanceInMeters, result.distanceInMeters, 0f)
                        assertEquals(run.avgSpeed, result.avgSpeed, 0f)
                        assertEquals(run.caloriesBurned, result.caloriesBurned)
                        // 두 구간은 각각 약 111m. 일시정지 중 이동한 약 11km는 제외한다.
                        assertEquals(222f, result.distanceInMeters, 1f)
                        val events = async(start = CoroutineStart.UNDISPATCHED) {
                            vm.event.take(2).toList()
                        }
                        vm.onAction(ResultAction.OnSaveClick)
                        assertEquals(
                            listOf(
                                ResultEvent.StopService(Constants.ACTION_STOP_SERVICE),
                                ResultEvent.Navigate(Screen.HomeScreen.route)
                            ),
                            events.await()
                        )
                        result.distanceInMeters
                    }
                } finally {
                    runVm.viewModelScope.cancel()
                    vm.viewModelScope.cancel()
                }
            }

            val saved = repository.getAllRunsSortedByDate().first().single()
            assertEquals(120_000L, saved.timeInMillis)
            assertEquals(resultDistance.toInt(), saved.distanceInMeters)
            assertEquals(6.66f, saved.avgSpeedInKMH, 0.02f)
            assertEquals(13, saved.caloriesBurned)
            assertTrue(checkNotNull(saved.img).isNotEmpty())
            val restored = repository.getRunPath(checkNotNull(saved.id))
            assertEquals(listOf(2, 2), restored.map { it.size })
            segments.flatten().zip(restored.flatten()).forEach { (original, decoded) ->
                assertEquals(original.latitude, decoded.latitude, 0.00001)
                assertEquals(original.longitude, decoded.longitude, 0.00001)
            }
        } finally {
            gpsScope.cancel()
            db.close()
        }
    }
}
