package com.devhjs.runningtracker.core.di

import com.devhjs.runningtracker.core.util.AndroidMonotonicClock
import com.devhjs.runningtracker.core.util.MapUtils
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.tracking.MonotonicClock
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase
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
        calculator: RunCalculator
    ) = RestoreRunSessionUseCase(sessions, checkpoints, calculator)
}
