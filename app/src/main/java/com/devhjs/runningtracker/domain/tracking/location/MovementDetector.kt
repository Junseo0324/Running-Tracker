package com.devhjs.runningtracker.domain.tracking.location

import com.devhjs.runningtracker.domain.location.LocationFix
import com.devhjs.runningtracker.domain.model.RunPoint
import kotlin.math.max

/** 정지 중에는 후보를 잠시 모은다. 이동 확인 후 첫 걸음부터 반영한다. */
internal class MovementDetector(private val distance: (RunPoint, RunPoint) -> Float) {
    private val window = ArrayDeque<LocationFix>()
    private var moving = false
    private var detached = false

    fun reset(first: LocationFix) {
        window.clear()
        window.add(first)
        moving = false
        detached = false
    }

    fun observe(fix: LocationFix, signal: GpsSignal): LocationDecision {
        val speed = fix.speedMps?.takeIf {
            it.isFinite() && it >= 0f && fix.speedAccuracyMps?.let { error -> error in 0f..0.8f } == true
        }
        if (speed != null && speed < 0.45f) {
            reset(fix)
            // 정지 중 좌표가 서서히 밀려도 다시 이동할 때 그 거리를 더하지 않는다.
            detached = true
            return LocationDecision(signal)
        }

        val last = window.last()
        val step = distance(last.point, fix.point)
        val seconds = (fix.elapsedMillis - last.elapsedMillis) / 1000f
        val reliableMotion = speed != null && speed >= 0.7f &&
            step <= speed * seconds + max(3f, speed * seconds * 0.5f)
        window.add(fix)
        if (window.size > 12) {
            window.removeFirst()
            detached = true
        }

        // 속도 정보가 없는 기기도 한 번의 튐으로 이동을 시작하지 않도록 방향의 일관성을 확인한다.
        val direct = distance(window.first().point, fix.point)
        val accuracy = max(checkNotNull(window.first().point.accuracyMeters), checkNotNull(fix.point.accuracyMeters))
        val threshold = when {
            reliableMotion -> 1f
            moving -> max(2f, accuracy * 0.5f)
            else -> max(4f, accuracy * 1.2f)
        }
        val minPoints = when {
            reliableMotion && moving -> 2
            reliableMotion -> 3
            moving -> 3
            else -> 4
        }
        if (window.size < minPoints || direct < threshold) return LocationDecision(signal)
        val steps = window.zipWithNext { a, b -> distance(a.point, b.point) }
        // 한 번의 위치 보정만으로 누적 대기 구간 전체가 이동으로 바뀌지 않도록 한다.
        val isolatedJump = steps.size > 1 && steps.max() > direct * 0.8f
        if (isolatedJump || direct < steps.sum() * 0.75f) {
            moving = false
            return LocationDecision(signal)
        }
        val points = when {
            reliableMotion && window.size <= 3 -> window.drop(if (detached) 0 else 1).map { it.point }
            detached -> listOf(window.first().point, fix.point)
            else -> listOf(fix.point)
        }
        val decision = LocationDecision(signal, points, newSegment = detached)
        reset(fix)
        moving = true
        return decision
    }
}
