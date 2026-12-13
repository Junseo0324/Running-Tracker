package com.devhjs.runningtracker.presentation.detail

import androidx.compose.runtime.Stable
import com.devhjs.runningtracker.domain.affiliate.CoupangRecommendation
import com.devhjs.runningtracker.domain.model.Run
import com.devhjs.runningtracker.domain.model.RunPath

@Stable
data class RunDetailState(
    val run: Run? = null,
    /** 저장된 이동 경로. 경로 저장 기능 이전의 기록이면 비어있고, 대신 run.img 를 보여준다. */
    val pathPoints: RunPath = emptyList(),
    val isLoaded: Boolean = false,
    val loadFailed: Boolean = false,
    val pathFailed: Boolean = false,
    val deleting: Boolean = false,
    val deleteFailed: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val coupangRecommendation: CoupangRecommendation? = null
)
