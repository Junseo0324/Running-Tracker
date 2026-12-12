package com.devhjs.runningtracker.domain.tracking

import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunStats

/** 두 좌표 사이의 측지 거리 계산만 플랫폼 구현에 위임한다. */
class RunCalculator(private val distanceBetween: (RunPoint, RunPoint) -> Float) {
    fun addPoint(stats: RunStats, previous: RunPoint?, current: RunPoint): RunStats {
        if (previous == null) return stats
        return stats.copy(distanceInMeters = stats.distanceInMeters + distanceBetween(previous, current))
    }

    /** 실시간 누적과 같은 순서로 더하고 일시정지 전후의 점은 연결하지 않는다. */
    fun restore(path: RunPath, durationInMillis: Long): RunStats {
        val distance = path.fold(0f) { total, segment -> segmentLength(segment, total) }
        return RunStats(distance, durationInMillis)
    }

    fun segmentLength(segment: List<RunPoint>, initialMeters: Float = 0f): Float {
        var distance = initialMeters
        for (i in 1 until segment.size) {
            distance += distanceBetween(segment[i - 1], segment[i])
        }
        return distance
    }
}
