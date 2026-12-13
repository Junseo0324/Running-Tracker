package com.devhjs.runningtracker.tracking

import android.graphics.BitmapFactory
import android.graphics.Color
import android.location.Location
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.devhjs.runningtracker.core.util.AndroidRunThumbnailRenderer
import com.devhjs.runningtracker.core.util.MapUtils
import com.devhjs.runningtracker.data.local.RunningDatabase
import com.devhjs.runningtracker.data.location.MockGpsStatusClient
import com.devhjs.runningtracker.data.location.MockLocationClient
import com.devhjs.runningtracker.data.manager.RunningManagerImpl
import com.devhjs.runningtracker.data.mapper.toLocationFix
import com.devhjs.runningtracker.data.repository.MainRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunResultPhase
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.tracking.location.GpsSignal
import com.devhjs.runningtracker.domain.tracking.location.LocationDecision
import com.devhjs.runningtracker.domain.tracking.location.RunLocationFilter
import com.devhjs.runningtracker.domain.usecase.DiscardRunUseCase
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase
import com.devhjs.runningtracker.domain.usecase.RunResultFinalizer
import com.devhjs.runningtracker.domain.usecase.SaveRunUseCase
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
    fun androidFixesUseBootTimeEvenWhenCalendarTimeChanges() {
        val filter = RunLocationFilter(20_000L, MapUtils::distanceBetween)
        fun location(t: Long, longitude: Double) = Location("gps").apply {
            latitude = 0.0
            this.longitude = longitude
            time = 100_000L - t
            elapsedRealtimeNanos = t * 1_000_000L
            accuracy = 4f
        }.toLocationFix()
        val before = location(19_910, 0.00185)
        val first = location(20_000, 0.0)
        assertTrue(MapUtils.distanceBetween(before.point, first.point) > 205f)
        assertTrue(filter.evaluate(before, 20_000) == null)
        val points = (0..9).flatMap { i ->
            val fix = location(20_000L + 1000L * i, 0.000027 * i)
            checkNotNull(filter.evaluate(fix, fix.elapsedMillis)).points
        }
        assertEquals(27f, MapUtils.calculatePolylineLength(points), 0.5f)
    }

    @Test
    fun emptyAndStationaryRunsProduceValidThumbnails() = runBlocking {
        val renderer = AndroidRunThumbnailRenderer()
        val point = RunPoint(37.0, 127.0)
        for (segment in listOf(emptyList(), listOf(point), listOf(point, point))) {
            val png = renderer.render(listOf(segment))
            val bitmap = checkNotNull(BitmapFactory.decodeByteArray(png, 0, png.size))
            try {
                assertEquals(400, bitmap.width)
                assertEquals(400, bitmap.height)
                assertEquals(if (segment.isEmpty()) Color.BLACK else Color.GREEN, bitmap.getPixel(200, 200))
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun pauseResumeAndSave_preservesSegmentsAndExcludesPausedTravel() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, RunningDatabase::class.java).build()
        val repository = MainRepositoryImpl(db.getRunDao())
        val gpsScope = CoroutineScope(Dispatchers.Default)
        val sessions = RunSessionRepositoryImpl(MockGpsStatusClient(), gpsScope)
        // 테스트에서 실제 사용자의 임시 기록을 삭제하지 않는다.
        var clears = 0
        val checkpoints = object : RunCheckpointRepository {
            override suspend fun load() = null
            override suspend fun saveCurrent(sessionId: String, expectedPhase: RunResultPhase) = Unit
            override suspend fun clear() { clears++ }
        }
        val calculator = RunCalculator(MapUtils::distanceBetween)
        val manager = RunningManagerImpl(
            sessions, checkpoints, calculator, RestoreRunSessionUseCase(sessions, checkpoints, calculator, repository::hasRunForSession)
        )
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
                segment.forEach { manager.applyLocation(LocationDecision(GpsSignal.GOOD, listOf(it))) }
                manager.updateDuration((index + 1) * 60_000L)
                manager.pauseRun()
                assertFalse(manager.sessionState.value.isTracking)
            }

            val resultDistance = withContext(Dispatchers.Main.immediate) {
                val runVm = RunViewModel(manager)
                val finalizer = RunResultFinalizer(sessions, checkpoints)
                val vm = ResultViewModel(
                    sessions,
                    SaveRunUseCase(finalizer, repository, AndroidRunThumbnailRenderer()),
                    DiscardRunUseCase(finalizer)
                )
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
                            vm.event.take(1).toList()
                        }
                        repeat(2) { vm.onAction(ResultAction.OnSaveClick) }
                        assertEquals(
                            listOf(ResultEvent.Navigate(Screen.HomeScreen.route)),
                            events.await()
                        )
                        result.distanceInMeters
                    }
                } finally {
                    runVm.viewModelScope.cancel()
                    vm.viewModelScope.cancel()
                }
            }

            assertEquals(1, clears)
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
