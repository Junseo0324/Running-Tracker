package com.devhjs.runningtracker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.Constants
import com.devhjs.runningtracker.core.Constants.ACTION_FINISH_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_PAUSE_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_START_OR_RESUME_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_STOP_SERVICE
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_CHANNEL_ID
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_ID
import com.devhjs.runningtracker.core.util.LocationUtils
import com.devhjs.runningtracker.core.util.TimeUtils
import com.devhjs.runningtracker.domain.tracking.RunSessionController
import com.devhjs.runningtracker.domain.tracking.RunSessionController.Event
import com.devhjs.runningtracker.presentation.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class TrackingService : LifecycleService() {
    @Inject lateinit var controllerFactory: RunSessionController.Factory
    @Inject lateinit var notification: NotificationCompat.Builder

    private lateinit var controller: RunSessionController
    private var foreground = false
    private val notifications by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        controller = controllerFactory.create(lifecycleScope, ::onSessionEvent)
        val intent = Intent(this, MainActivity::class.java).setAction(Constants.ACTION_SHOW_TRACKING_FRAGMENT)
        notification.setContentIntent(
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        )
        lifecycleScope.launch {
            controller.sessionState.map { it.durationInMillis }.distinctUntilChanged().collect { elapsed ->
                notification.setContentText(TimeUtils.getFormattedStopWatchTime(elapsed))
                if (foreground) notifications.notify(NOTIFICATION_ID, notification.build())
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            null -> controller.restore()
            ACTION_START_OR_RESUME_SERVICE -> {
                if (ensureForeground()) controller.startOrResume()
            }
            ACTION_PAUSE_SERVICE -> controller.pause()
            ACTION_FINISH_SERVICE -> controller.finish()
            ACTION_STOP_SERVICE -> {
                removeForeground()
                val cleanup = controller.stop()
                lifecycleScope.launch {
                    cleanup.join()
                    stopSelf(startId)
                }
            }
        }
        return START_STICKY
    }

    private fun ensureForeground(): Boolean {
        if (!LocationUtils.hasLocationPermissions(this)) {
            controller.locationDenied()
            return false
        }
        if (foreground) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification.build(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                } else 0
            )
            foreground = true
            true
        } catch (e: SecurityException) {
            Timber.e(e, "포그라운드 서비스 시작 실패")
            controller.locationDenied()
            false
        }
    }

    private fun removeForeground() {
        foreground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun onSessionEvent(event: Event) {
        val message = when (event) {
            Event.RESTORED -> R.string.checkpoint_restored
            Event.RESTORE_FAILED -> R.string.checkpoint_restore_error
            Event.SAVE_FAILED -> R.string.checkpoint_save_error
            Event.CLEAR_FAILED -> R.string.checkpoint_clear_error
            Event.LOCATION_DENIED -> R.string.location_permission_required
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (event == Event.RESTORE_FAILED || event == Event.LOCATION_DENIED) {
            removeForeground()
            stopSelf()
        }
    }
}
