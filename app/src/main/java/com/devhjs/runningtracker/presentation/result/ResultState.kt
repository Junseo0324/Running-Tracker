package com.devhjs.runningtracker.presentation.result

import androidx.compose.runtime.Immutable
import com.devhjs.runningtracker.domain.affiliate.CoupangRecommendation
import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.model.RunResultPhase
import com.devhjs.runningtracker.domain.usecase.RunResultOutcome

@Immutable
data class ResultState(
    val distanceInMeters: Float = 0f,
    val timeInMillis: Long = 0L,
    val avgSpeed: Float = 0f,
    val caloriesBurned: Int = 0,
    val pathPoints: RunPath = emptyList(),
    val showDiscardDialog: Boolean = false,
    val phase: RunResultPhase = RunResultPhase.READY,
    val error: RunResultOutcome? = null,
    val coupangRecommendation: CoupangRecommendation? = null
) {
    val busy get() = phase == RunResultPhase.SAVING || phase == RunResultPhase.DISCARDING
    val cleanupPending get() = phase == RunResultPhase.SAVED_PENDING_CLEANUP
}
