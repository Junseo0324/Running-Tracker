package com.devhjs.runningtracker.domain.manager

import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.tracking.location.LocationDecision
import kotlinx.coroutines.flow.StateFlow

/** 서비스의 운동 명령을 처리하고 저장소의 읽기 전용 상태를 화면에 전달한다. */
interface RunningManager {
    val sessionState: StateFlow<RunSessionState>

    fun toggleControlsLock()

    /** 시작과 재개 시 새 구간을 열어 일시정지 중의 이동을 제외한다. */
    suspend fun startResumeRun()
    /** 마지막 표시 틱 이후의 시간까지 일시정지 상태와 함께 반영한다. */
    suspend fun pauseRun(elapsedMillis: Long? = null)
    suspend fun finishRun(elapsedMillis: Long)
    suspend fun stopRun()
    fun applyLocation(decision: LocationDecision)
    suspend fun updateDuration(timeInMillis: Long)
    suspend fun persistState()
    suspend fun restoreState()
}
