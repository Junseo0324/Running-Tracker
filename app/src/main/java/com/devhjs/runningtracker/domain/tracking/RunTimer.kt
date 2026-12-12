package com.devhjs.runningtracker.domain.tracking

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 서비스 한 인스턴스에서 단일 스레드로 제어한다. 실행 작업의 수명은 호출자가 관리한다. */
class RunTimer(private val clock: MonotonicClock) {
    private var accumulatedMillis = 0L
    private var startedAt: Long? = null

    fun start() {
        if (startedAt == null) startedAt = clock.nowMillis()
    }

    fun elapsedMillis(): Long {
        val start = startedAt ?: return accumulatedMillis
        return accumulatedMillis + (clock.nowMillis() - start)
    }

    fun pause(): Long {
        accumulatedMillis = elapsedMillis()
        startedAt = null
        return accumulatedMillis
    }

    fun restore(durationMillis: Long) {
        startedAt = null
        accumulatedMillis = durationMillis.coerceAtLeast(0L)
    }

    fun reset() = restore(0L)

    /** 재개 시 남은 초의 일부만 기다린다. 지연된 틱은 현재 경과 시간 한 번으로 따라잡는다. */
    fun ticks(): Flow<Long> = flow {
        var lastSecond = accumulatedMillis / SECOND
        while (startedAt != null) {
            val elapsed = elapsedMillis()
            if (elapsed / SECOND > lastSecond) {
                lastSecond = elapsed / SECOND
                emit(elapsed)
            } else {
                delay(SECOND - elapsed % SECOND)
            }
        }
    }

    private companion object {
        const val SECOND = 1_000L
    }
}
