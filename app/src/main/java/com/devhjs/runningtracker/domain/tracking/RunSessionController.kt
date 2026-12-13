package com.devhjs.runningtracker.domain.tracking

import com.devhjs.runningtracker.domain.location.TrackingLocationClient
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.location.RunLocationFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 서비스 수명에 묶인 단일 스레드 scope에서 명령을 처리한다. 세션 상태는 매니저와 공유한다. */
class RunSessionController(
    private val manager: RunningManager,
    private val locations: TrackingLocationClient,
    private val clock: MonotonicClock,
    private val createFilter: (Long) -> RunLocationFilter,
    private val scope: CoroutineScope,
    private val notify: (Event) -> Unit
) {
    fun interface Factory {
        fun create(scope: CoroutineScope, notify: (Event) -> Unit): RunSessionController
    }

    enum class Event { RESTORED, RESTORE_FAILED, SAVE_FAILED, CLEAR_FAILED, LOCATION_DENIED, RESULT_CLOSED }

    private val timer = RunTimer(clock)
    val sessionState = manager.sessionState
    private var trackingJob: Job? = null
    private var saveWarningShown = false
    private var restoreFailed = false
    private var stopping = false

    init {
        // 화면이나 알림이 없어도 결과 처리 후에는 서비스를 정리한다.
        // 명시적인 STOP은 파일 삭제 작업을 기다리는 별도 종료 경로를 사용한다.
        scope.launch {
            var hadResult = false
            sessionState.collect { session ->
                if (hadResult && session.status == RunStatus.IDLE && !stopping) {
                    notify(Event.RESULT_CLOSED)
                }
                hadResult = session.canFinish
            }
        }
    }

    // 시작 명령과 시스템 재생성이 겹쳐도 파일은 한 번만 읽는다.
    private val restoreJob = scope.launch(start = CoroutineStart.LAZY) {
        if (!checkpoint { manager.restoreState() }) {
            restoreFailed = true
            notify(Event.RESTORE_FAILED)
        }
    }

    fun restore() {
        restoreJob.start()
    }

    fun startOrResume() {
        if (trackingJob?.isActive == true) return
        stopping = false
        val wasPaused = sessionState.value.status == RunStatus.PAUSED
        trackingJob = scope.launch {
            restoreJob.join()
            if (restoreFailed) return@launch
            if (!wasPaused && sessionState.value.status == RunStatus.PAUSED) {
                notify(Event.RESTORED)
                return@launch
            }

            manager.startResumeRun()
            val state = sessionState.value
            if (!state.isTracking) return@launch
            timer.restore(state.durationInMillis)
            timer.start()
            val filter = createFilter(clock.nowMillis())
            saveCheckpoint()

            // 시간과 위치는 같은 작업의 수명을 따른다.
            launch {
                try {
                    locations.trackingFixes().collect { fix ->
                        filter.evaluate(fix, clock.nowMillis())?.let(manager::applyLocation)
                    }
                } catch (_: SecurityException) {
                    locationDenied()
                }
            }

            var lastCheckpoint = state.durationInMillis / CHECKPOINT_INTERVAL_MS
            timer.ticks().collect { elapsed ->
                filter.onTick(clock.nowMillis())?.let(manager::applyLocation)
                manager.updateDuration(elapsed)
                val interval = elapsed / CHECKPOINT_INTERVAL_MS
                if (interval > lastCheckpoint) {
                    lastCheckpoint = interval
                    saveCheckpoint()
                }
            }
        }
    }

    fun pause() = halt(finished = false)

    /** 결과 확인 중에는 체크포인트를 유지한다. */
    fun finish() = halt(finished = true)

    fun locationDenied() = halt(finished = false, denied = true)

    private fun halt(finished: Boolean, denied: Boolean = false) {
        trackingJob?.cancel()
        trackingJob = null
        val elapsed = timer.pause()
        val status = sessionState.value.status
        if (status != RunStatus.RUNNING && !(finished && status == RunStatus.PAUSED)) {
            if (denied) notify(Event.LOCATION_DENIED) else restore()
            return
        }
        scope.launch {
            if (finished) manager.finishRun(elapsed) else manager.pauseRun(elapsed)
            // 권한이 사라져 서비스를 내려야 할 때도 마지막 측정값을 먼저 저장한다.
            persist()
            if (denied) notify(Event.LOCATION_DENIED)
        }
    }

    /** 영구 저장 성공 또는 사용자가 직접 폐기한 경우에만 호출한다. */
    fun stop(): Job {
        stopping = true
        trackingJob?.cancel()
        trackingJob = null
        restoreJob.cancel()
        timer.reset()
        return scope.launch {
            if (!checkpoint { manager.stopRun() }) notify(Event.CLEAR_FAILED)
        }
    }

    private fun saveCheckpoint() {
        scope.launch { persist() }
    }

    private suspend fun persist() {
        val saved = checkpoint { manager.persistState() }
        if (!saved && !saveWarningShown) notify(Event.SAVE_FAILED)
        saveWarningShown = !saved
    }

    private suspend fun checkpoint(operation: suspend () -> Unit): Boolean = try {
        operation()
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val CHECKPOINT_INTERVAL_MS = 5_000L
    }
}
