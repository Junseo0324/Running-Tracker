package com.devhjs.runningtracker.core.di

import android.content.Context
import androidx.core.app.NotificationCompat
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_CHANNEL_ID
import com.devhjs.runningtracker.domain.tracking.MonotonicClock
import com.devhjs.runningtracker.domain.tracking.RunTimer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ServiceComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped

@Module
@InstallIn(ServiceComponent::class)
object ServiceModule {

    @ServiceScoped
    @Provides
    fun provideRunTimer(clock: MonotonicClock) = RunTimer(clock)

    @ServiceScoped
    @Provides
    fun provideBaseNotificationBuilder(
        @ApplicationContext app: Context
    ) = NotificationCompat.Builder(app, NOTIFICATION_CHANNEL_ID)
        .setAutoCancel(false)
        .setOngoing(true)
        .setSmallIcon(R.drawable.workout_run)
        .setContentTitle(app.getString(R.string.notification_title))
        .setContentText("00:00:00")
}
