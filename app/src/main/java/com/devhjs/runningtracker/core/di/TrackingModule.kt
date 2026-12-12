package com.devhjs.runningtracker.core.di

import com.devhjs.runningtracker.core.util.AndroidMonotonicClock
import com.devhjs.runningtracker.core.util.AndroidRunThumbnailRenderer
import com.devhjs.runningtracker.core.util.MapUtils
import com.devhjs.runningtracker.domain.repository.MainRepository
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.tracking.MonotonicClock
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.usecase.DiscardRunUseCase
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase
import com.devhjs.runningtracker.domain.usecase.RunResultFinalizer
import com.devhjs.runningtracker.domain.usecase.SaveRunUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object TrackingModule {
    @Provides
    fun provideClock(clock: AndroidMonotonicClock): MonotonicClock = clock

    @Provides
    fun provideRunCalculator() = RunCalculator(MapUtils::distanceBetween)

    @Provides
    fun provideRestoreRunSession(
        sessions: RunSessionRepository,
        checkpoints: RunCheckpointRepository,
        calculator: RunCalculator,
        history: MainRepository
    ) = RestoreRunSessionUseCase(sessions, checkpoints, calculator, history::hasRunForSession)

    @Provides
    fun provideRunResultFinalizer(
        sessions: RunSessionRepository,
        checkpoints: RunCheckpointRepository
    ) = RunResultFinalizer(sessions, checkpoints)

    @Provides
    fun provideSaveRun(
        finalizer: RunResultFinalizer,
        history: MainRepository,
        thumbnails: AndroidRunThumbnailRenderer
    ) = SaveRunUseCase(finalizer, history, thumbnails)

    @Provides
    fun provideDiscardRun(finalizer: RunResultFinalizer) = DiscardRunUseCase(finalizer)
}
