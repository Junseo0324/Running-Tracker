package com.devhjs.runningtracker.data.mapper

import com.devhjs.runningtracker.data.local.SerializableLatLng
import com.devhjs.runningtracker.data.local.TempRunState
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.model.RunStatus

// 세션 ID가 없는 1.6.0 파일은 원래 형식으로도 다시 쓸 수 있다.
internal fun RunCheckpoint.toTempRunState(): TempRunState {
    val legacy = sessionId == null
    return TempRunState(
        timeInMillis = timeInMillis,
        pathPoints = pathPoints.map { segment ->
            segment.map {
                if (legacy) SerializableLatLng(it.latitude, it.longitude)
                else SerializableLatLng(it.latitude, it.longitude, it.timestampMillis, it.accuracyMeters)
            }
        },
        version = if (legacy) 1 else 2,
        sessionId = sessionId,
        startedAt = startedAt,
        status = if (legacy) null else status.name,
        distanceInMeters = distanceInMeters
    ).validated()
}

internal fun TempRunState.toDomain(): RunCheckpoint {
    validated()
    return RunCheckpoint(
        timeInMillis = timeInMillis,
        pathPoints = pathPoints.map { segment ->
            segment.map { RunPoint(it.lat, it.lng, it.timestampMillis, it.accuracyMeters) }
        },
        sessionId = sessionId,
        startedAt = startedAt,
        status = status?.let(RunStatus::valueOf) ?: RunStatus.PAUSED,
        distanceInMeters = distanceInMeters
    )
}

private fun TempRunState.validated() = apply {
    require(timeInMillis >= 0)
    when (version) {
        1 -> require(sessionId == null && status == null && startedAt == null && distanceInMeters == null)
        2 -> {
            require(!sessionId.isNullOrBlank())
            require(status in listOf(RunStatus.RUNNING.name, RunStatus.PAUSED.name, RunStatus.FINISHED.name))
            require(distanceInMeters != null && distanceInMeters.isFinite() && distanceInMeters >= 0f)
        }
        else -> throw IllegalArgumentException("Unsupported checkpoint version")
    }
    pathPoints.forEach { segment ->
        segment.forEach {
            require(it.lat in -90.0..90.0 && it.lng in -180.0..180.0)
            require(it.accuracyMeters == null || (it.accuracyMeters.isFinite() && it.accuracyMeters >= 0))
        }
    }
}
