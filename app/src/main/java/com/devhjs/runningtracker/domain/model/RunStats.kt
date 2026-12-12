package com.devhjs.runningtracker.domain.model

/** 화면별 반올림은 표시할 때만 적용한다. */
data class RunStats(
    val distanceInMeters: Float = 0f,
    val durationInMillis: Long = 0L
) {
    val avgSpeedInKmh: Float = if (durationInMillis > 0L) {
        (distanceInMeters / 1000f) / (durationInMillis / 1000f / 3600f)
    } else 0f

    val caloriesBurned: Int = (distanceInMeters / 1000f * 60).toInt()
}
