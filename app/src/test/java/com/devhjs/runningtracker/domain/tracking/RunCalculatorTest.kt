package com.devhjs.runningtracker.domain.tracking

import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunStats
import org.junit.Assert.assertEquals
import org.junit.Test

class RunCalculatorTest {
    @Test
    fun `한 구간에 점이 하나 이하인 경우 거리를 계산하지 않는다`() {
        val calculator = RunCalculator { _, _ -> error("구간 사이의 이동은 제외해야 함") }
        val path = listOf(emptyList(), listOf(RunPoint(37.0, 127.0)), listOf(RunPoint(38.0, 128.0)))
        assertEquals(RunStats(), calculator.restore(path, 0L))
    }

    @Test
    fun `일시정지 직후 첫 점은 건너뛰고 인접 좌표만 한 번씩 측정한다`() {
        val a = RunPoint(37.0, 127.0)
        val b = RunPoint(37.1, 127.0)
        val c = RunPoint(38.0, 128.0)
        val d = RunPoint(38.1, 128.0)
        val measured = mutableListOf<Pair<RunPoint, RunPoint>>()
        val calculator = RunCalculator { first, second ->
            measured.add(first to second)
            2_500f
        }

        var stats = RunStats()
        stats = calculator.addPoint(stats, null, a)
        stats = calculator.addPoint(stats, a, b)
        stats = calculator.addPoint(stats, null, c)
        stats = calculator.addPoint(stats, c, d)
        stats = stats.copy(durationInMillis = 1_800_000L)
        assertEquals(listOf(a to b, c to d), measured)
        assertEquals(5_000f, stats.distanceInMeters, 0f)
        assertEquals(10f, stats.avgSpeedInKmh, 0.001f)
        assertEquals(300, stats.caloriesBurned)
    }

    @Test
    fun `세 시간 분량의 경로는 실시간 누적과 파일 복구 시 같은 통계를 만든다`() {
        val path = List(3) { segment ->
            List(3_600) { i -> RunPoint(37.0 + segment + i * 0.00001, 127.0) }
        }
        var calls = 0
        val calculator = RunCalculator { _, _ -> calls++; 2.73f }
        var live = RunStats(durationInMillis = 10_800_000L)
        path.forEach { segment ->
            segment.forEachIndexed { i, point ->
                live = calculator.addPoint(live, segment.getOrNull(i - 1), point)
            }
        }
        assertEquals(10_797, calls)
        val restored = calculator.restore(path, live.durationInMillis)
        assertEquals(live, restored)
        assertEquals(10_797 * 2, calls)
    }
}
