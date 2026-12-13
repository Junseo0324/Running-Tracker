package com.devhjs.runningtracker.data.mapper

import android.location.Location
import android.os.Build
import com.devhjs.runningtracker.domain.location.LocationFix
import com.devhjs.runningtracker.domain.model.RunPoint

internal fun Location.toRunPoint() = RunPoint(
    latitude = latitude,
    longitude = longitude,
    timestampMillis = time,
    accuracyMeters = if (hasAccuracy()) accuracy else null
)

internal fun Location.toLocationFix() = LocationFix(
    point = toRunPoint(),
    elapsedMillis = elapsedRealtimeNanos / 1_000_000L,
    speedMps = if (hasSpeed()) speed else null,
    speedAccuracyMps = if (Build.VERSION.SDK_INT >= 26 && hasSpeedAccuracy()) {
        speedAccuracyMetersPerSecond
    } else null
)
