package com.devhjs.runningtracker.domain.location

import com.devhjs.runningtracker.domain.model.RunPoint
import kotlinx.coroutines.flow.Flow

/** 세션 내에서만 유효한 측정값. 부팅 기준 시각과 속도는 DB에 저장하지 않는다. */
data class LocationFix(
    val point: RunPoint,
    val elapsedMillis: Long,
    val speedMps: Float? = null,
    val speedAccuracyMps: Float? = null
)

fun interface TrackingLocationClient {
    fun trackingFixes(): Flow<LocationFix>
}
