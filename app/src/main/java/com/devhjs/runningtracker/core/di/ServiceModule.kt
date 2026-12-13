package com.devhjs.runningtracker.core.di

import com.devhjs.runningtracker.core.util.MapUtils
import com.devhjs.runningtracker.domain.location.TrackingLocationClient
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.tracking.MonotonicClock
import com.devhjs.runningtracker.domain.tracking.RunSessionController
import com.devhjs.runningtracker.domain.tracking.location.RunLocationFilter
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
        locations: TrackingLocationClient,
        clock: MonotonicClock
    ) = RunSessionController.Factory { scope, notify ->
        RunSessionController(
            manager, locations, clock,
            createFilter = { RunLocationFilter(it, MapUtils::distanceBetween) },
            scope = scope,
            notify = notify
        )
    }
}
