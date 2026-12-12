package com.devhjs.runningtracker.data.manager

import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.location.GpsStatusClient
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.model.RunPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RunningManagerImpl @Inject constructor(
    gpsStatusClient: GpsStatusClient,
    private val tempRunDataSource: TempRunDataSource,
    externalScope: CoroutineScope
) : RunningManager {

    private val _isTracking = MutableStateFlow(false)
    override val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private val _pathPoints = MutableStateFlow<RunPath>(emptyList())
    override val pathPoints: StateFlow<RunPath> = _pathPoints.asStateFlow()

    private val _durationInMillis = MutableStateFlow(0L)
    override val durationInMillis: StateFlow<Long> = _durationInMillis.asStateFlow()

    /**
     * GPS 상태 감지
     * SharingStarted.Eagerly : 구독자가 없어도 항상 감시
     * stateIn : Flow -> StateFlow 로 변환해 UI 가 구독하기 편하게 변경
     */
    override val isGpsEnabled: StateFlow<Boolean> = gpsStatusClient.getGpsStatusFlow()
        .stateIn(
            scope = externalScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )

    override suspend fun startResumeRun() {
        _isTracking.value = true
    }

    override suspend fun pauseRun() {
        _isTracking.value = false
    }

    // 기록 종료 & 데이터 초기화
    override suspend fun stopRun() {
        _isTracking.value = false
        _pathPoints.value = emptyList()
        _durationInMillis.value = 0L
        tempRunDataSource.clearData()
    }

    override suspend fun addLocation(location: RunPoint?) {
        if (location == null) return
        _pathPoints.update { segments ->
            val updated = segments.lastOrNull().orEmpty() + location
            segments.dropLast(1) + listOf(updated)
        }
    }

    override suspend fun addEmptyPolyline() {
        _pathPoints.update { it + listOf(emptyList<RunPoint>()) }
    }

    override suspend fun updateDuration(timeInMillis: Long) {
        _durationInMillis.value = timeInMillis
    }

    override suspend fun persistState() {
        tempRunDataSource.persistState(RunCheckpoint(_durationInMillis.value, _pathPoints.value))
    }

    override suspend fun restoreState() {
        tempRunDataSource.restoreState()?.let { state ->
            _durationInMillis.value = state.timeInMillis
            _pathPoints.value = state.pathPoints
        }
    }
}
