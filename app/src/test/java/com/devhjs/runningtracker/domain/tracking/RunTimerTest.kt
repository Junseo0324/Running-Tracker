package com.devhjs.runningtracker.domain.tracking

import com.devhjs.runningtracker.fake.FakeMonotonicClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RunTimerTest {
    private val clock = FakeMonotonicClock()
    private val timer = RunTimer(clock)

    @Test
    fun `시작 전 대기와 중복 시작은 누적 시간에 영향을 주지 않는다`() {
        clock.advanceBy(13_000)
        assertEquals(0L, timer.elapsedMillis())
        timer.start()
        clock.advanceBy(347)
        timer.start()
        clock.advanceBy(500)
        assertEquals(847L, timer.pause())
    }

    @Test
    fun `짧은 운동과 일시정지를 반복해도 초 미만의 시간이 사라지지 않는다`() {
        repeat(100) {
            timer.start()
            clock.advanceBy(137)
            timer.pause()
            clock.advanceBy(2_000)
            timer.pause()
        }
        assertEquals(13_700L, timer.elapsedMillis())
    }

    @Test
    fun `복구는 이전 시계 기준을 버리고 재개 전까지 정지한다`() {
        timer.start()
        clock.advanceBy(700)
        timer.restore(90_501)
        clock.advanceBy(3_600_000)
        assertEquals(90_501L, timer.elapsedMillis())
        timer.start()
        clock.advanceBy(499)
        assertEquals(91_000L, timer.elapsedMillis())
    }

    @Test
    fun `초기화 이후 새 운동은 0부터 시작한다`() {
        timer.start()
        clock.advanceBy(90_000)
        timer.reset()
        clock.advanceBy(2_000)
        assertEquals(0L, timer.elapsedMillis())
        timer.start()
        clock.advanceBy(123)
        assertEquals(123L, timer.elapsedMillis())
    }

    @Test
    fun `재개 시 다음 정수 초까지 남은 시간만 기다린다`() = runTest {
        val timer = RunTimer { testScheduler.currentTime }
        timer.restore(4_999)
        timer.start()
        assertEquals(listOf(5_000L, 6_000L), timer.ticks().take(2).toList())
        assertEquals(1_001L, testScheduler.currentTime)
    }

    @Test
    fun `갱신이 지연되면 누락된 초를 연속 발행하지 않고 현재 시간으로 복귀한다`() = runTest {
        val timer = RunTimer { testScheduler.currentTime }
        timer.start()
        val ticks = mutableListOf<Long>()
        timer.ticks().take(3).collect {
            ticks.add(it)
            if (ticks.size == 1) delay(5_250)
        }
        assertEquals(listOf(1_000L, 6_250L, 7_000L), ticks)
    }

    @Test
    fun `세 시간 동안 초당 한 번만 갱신하고 누적 오차가 없다`() = runTest {
        val timer = RunTimer { testScheduler.currentTime }
        timer.start()
        var count = 0
        timer.ticks().take(10_800).collect { elapsed ->
            assertEquals(++count * 1_000L, elapsed)
        }
        assertEquals(10_800, count)
        assertEquals(10_800_000L, timer.pause())
    }
}
