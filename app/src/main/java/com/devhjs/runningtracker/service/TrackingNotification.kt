package com.devhjs.runningtracker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.Constants.ACTION_SHOW_TRACKING_FRAGMENT
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_CHANNEL_ID
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_ID
import com.devhjs.runningtracker.core.util.TimeUtils
import com.devhjs.runningtracker.presentation.MainActivity
import dagger.hilt.android.scopes.ServiceScoped
import javax.inject.Inject

/** 서비스 한 인스턴스의 포그라운드 알림만 관리한다. */
@ServiceScoped
class TrackingNotification @Inject constructor(private val service: Service) {
    private val manager = service.getSystemService(NotificationManager::class.java)
    private val builder by lazy {
        val intent = Intent(service, MainActivity::class.java)
            .setAction(ACTION_SHOW_TRACKING_FRAGMENT)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openRun = PendingIntent.getActivity(
            service, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        NotificationCompat.Builder(service, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.workout_run)
            .setContentTitle(service.getString(R.string.notification_title))
            .setContentIntent(openRun)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
    }
    private var foreground = false

    fun start(elapsed: Long) {
        if (foreground) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    service.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else 0
        ServiceCompat.startForeground(service, NOTIFICATION_ID, build(elapsed), type)
        foreground = true
    }

    fun update(elapsed: Long) {
        if (foreground && manager.areNotificationsEnabled()) {
            manager.notify(NOTIFICATION_ID, build(elapsed))
        }
    }

    fun stop() {
        foreground = false
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun build(elapsed: Long) = builder
        .setContentText(TimeUtils.getFormattedStopWatchTime(elapsed))
        .build()
}
