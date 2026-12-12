package com.devhjs.runningtracker.core.di

import com.devhjs.runningtracker.domain.location.LocationClient
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.tracking.MonotonicClock
import com.devhjs.runningtracker.domain.tracking.RunSessionController
import com.devhjs.runningtracker.domain.tracking.RunTimer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ServiceComponent

@Module
@InstallIn(ServiceComponent::class)
object ServiceModule {

    @Provides
    fun provideControllerFactory(
        manager: RunningManager,
        locations: LocationClient,
        clock: MonotonicClock
    ) = RunSessionController.Factory { scope, notify ->
        RunSessionController(manager, locations, RunTimer(clock), scope, notify)
    }
}
