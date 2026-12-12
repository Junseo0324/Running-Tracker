package com.devhjs.runningtracker.data.mapper

import android.location.Location
import com.devhjs.runningtracker.domain.model.RunPoint

internal fun Location.toRunPoint() = RunPoint(
    latitude = latitude,
    longitude = longitude,
    timestampMillis = time,
    accuracyMeters = if (hasAccuracy()) accuracy else null
)
