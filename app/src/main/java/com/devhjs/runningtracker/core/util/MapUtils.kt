package com.devhjs.runningtracker.core.util

import android.location.Location
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.tracking.RunCalculator

object MapUtils {
    fun distanceBetween(first: RunPoint, second: RunPoint): Float {
        val result = FloatArray(1)
        Location.distanceBetween(
            first.latitude, first.longitude,
            second.latitude, second.longitude,
            result
        )
        return result[0]
    }

    private val calculator = RunCalculator(::distanceBetween)

    fun calculatePolylineLength(polyline: List<RunPoint>): Float = calculator.segmentLength(polyline)
}
