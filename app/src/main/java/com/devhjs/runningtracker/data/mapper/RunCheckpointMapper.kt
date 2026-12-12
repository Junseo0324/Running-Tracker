package com.devhjs.runningtracker.data.mapper

import com.devhjs.runningtracker.data.local.SerializableLatLng
import com.devhjs.runningtracker.data.local.TempRunState
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint

// 1.6.0 JSON 형식을 유지한다. 좌표 외의 GPS 메타데이터는 저장하지 않는다.
internal fun RunCheckpoint.toTempRunState() = TempRunState(
    timeInMillis = timeInMillis,
    pathPoints = pathPoints.map { segment ->
        segment.map { SerializableLatLng(it.latitude, it.longitude) }
    }
)

internal fun TempRunState.toDomain() = RunCheckpoint(
    timeInMillis = timeInMillis,
    pathPoints = pathPoints.map { segment ->
        segment.map { RunPoint(it.lat, it.lng) }
    }
)
