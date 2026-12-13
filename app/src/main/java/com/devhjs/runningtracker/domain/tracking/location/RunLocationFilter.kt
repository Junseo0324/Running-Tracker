package com.devhjs.runningtracker.domain.tracking.location

import com.devhjs.runningtracker.domain.location.LocationFix
import com.devhjs.runningtracker.domain.model.RunPoint

enum class GpsSignal { SEARCHING, GOOD, WEAK }

data class LocationDecision(
    val signal: GpsSignal,
    val points: List<RunPoint> = emptyList(),
    val newSegment: Boolean = false
)

/** 실측 조정 대상. 달리기뿐 아니라 느린 걷기와 짧은 전력 질주도 허용한다. */
data class LocationFilterConfig(
    val maxAgeMillis: Long = 5_000,
    val gapMillis: Long = 10_000,
    val goodAccuracyMeters: Float = 10f,
    val maxAccuracyMeters: Float = 30f,
    val maxSpeedMps: Float = 13f
)

/** 한 번의 시작/재개마다 인스턴스를 새로 만들고 컨트롤러의 단일 스레드에서 호출한다. */
class RunLocationFilter(
    private val startMillis: Long,
    private val distance: (RunPoint, RunPoint) -> Float,
    private val config: LocationFilterConfig = LocationFilterConfig()
) {
    private var lastSeen = startMillis - 1
    private var previous: LocationFix? = null
    private var outlier: LocationFix? = null
    private val movement = MovementDetector(distance)
    private var timedOut = false

    fun onTick(now: Long): LocationDecision? {
        if (timedOut || now - (previous?.elapsedMillis ?: startMillis) < config.gapMillis) return null
        timedOut = true
        return LocationDecision(GpsSignal.WEAK)
    }

    fun evaluate(fix: LocationFix, now: Long): LocationDecision? {
        val time = fix.elapsedMillis
        if (time <= lastSeen || time > now || now - time > config.maxAgeMillis) return null
        lastSeen = time
        val point = fix.point
        val accuracy = point.accuracyMeters
        if (point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0 ||
            accuracy == null || accuracy !in 0f..config.maxAccuracyMeters
        ) return LocationDecision(GpsSignal.WEAK)

        val signal = if (accuracy <= config.goodAccuracyMeters) GpsSignal.GOOD else GpsSignal.WEAK
        val last = previous
        var reset = last == null || timedOut || time - last.elapsedMillis >= config.gapMillis
        if (!reset && last != null && !plausible(last, fix)) {
            // 한 번 튄 좌표는 버리고, 새 위치가 연속 확인되면 이전 위치와 연결하지 않고 재시작한다.
            val candidate = outlier
            outlier = fix
            if (candidate == null || !plausible(candidate, fix)) return LocationDecision(GpsSignal.WEAK)
            reset = true
        }
        previous = fix
        outlier = null
        timedOut = false
        if (reset) {
            movement.reset(fix)
            return LocationDecision(signal, listOf(point), newSegment = last != null)
        }
        return movement.observe(fix, signal)
    }

    private fun plausible(a: LocationFix, b: LocationFix): Boolean {
        val seconds = (b.elapsedMillis - a.elapsedMillis) / 1000f
        return distance(a.point, b.point) <= config.maxSpeedMps * seconds + 2f
    }
}
