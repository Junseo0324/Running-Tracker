package com.devhjs.runningtracker.domain.usecase

import com.devhjs.runningtracker.domain.model.Run
import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.repository.MainRepository

fun interface RunThumbnailRenderer {
    suspend fun render(path: RunPath): ByteArray
}

class SaveRunUseCase(
    private val finalizer: RunResultFinalizer,
    private val history: MainRepository,
    private val thumbnails: RunThumbnailRenderer
) {
    suspend operator fun invoke(sessionId: String) = finalizer.complete(sessionId) { session ->
        val stats = session.stats
        val run = Run(
            sessionId = sessionId,
            timestamp = session.startedAt ?: System.currentTimeMillis(),
            avgSpeedInKMH = stats.avgSpeedInKmh,
            distanceInMeters = stats.distanceInMeters.toInt(),
            timeInMillis = session.durationInMillis,
            caloriesBurned = stats.caloriesBurned,
            img = thumbnails.render(session.pathPoints)
        )
        history.insertRun(run, session.pathPoints)
    }
}
