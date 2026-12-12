package com.devhjs.runningtracker.domain.usecase

class DiscardRunUseCase(private val finalizer: RunResultFinalizer) {
    suspend operator fun invoke(sessionId: String) = finalizer.complete(sessionId, save = null)
}
