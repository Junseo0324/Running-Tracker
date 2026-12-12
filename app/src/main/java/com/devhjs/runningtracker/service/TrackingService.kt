package com.devhjs.runningtracker.service

import android.content.Intent
import android.widget.Toast
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.util.LocationUtils
import com.devhjs.runningtracker.domain.tracking.RunSessionController
import com.devhjs.runningtracker.domain.tracking.RunSessionController.Event
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class TrackingService : LifecycleService() {
    @Inject lateinit var controllerFactory: RunSessionController.Factory
    @Inject lateinit var notification: TrackingNotification

    private lateinit var controller: RunSessionController

    override fun onCreate() {
        super.onCreate()
        controller = controllerFactory.create(lifecycleScope, ::onSessionEvent)
        lifecycleScope.launch {
            controller.sessionState.map { it.durationInMillis }
                .distinctUntilChanged()
                .collect(notification::update)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (TrackingCommand.fromAction(intent?.action)) {
            null -> if (intent == null) controller.restore()
            TrackingCommand.START_OR_RESUME -> startTracking()
            TrackingCommand.PAUSE -> controller.pause()
            TrackingCommand.FINISH -> controller.finish()
            TrackingCommand.STOP -> {
                notification.stop()
                val cleanup = controller.stop()
                lifecycleScope.launch {
                    cleanup.join()
                    stopSelf(startId)
                }
            }
        }
        return START_STICKY
    }

    private fun startTracking() {
        if (!LocationUtils.hasLocationPermissions(this)) {
            controller.locationDenied()
            return
        }
        try {
            notification.start(controller.sessionState.value.durationInMillis)
        } catch (error: SecurityException) {
            Timber.e(error, "포그라운드 서비스 권한 오류")
            controller.locationDenied()
            return
        } catch (error: IllegalStateException) {
            Timber.e(error, "포그라운드 서비스 시작 제한")
            Toast.makeText(this, R.string.tracking_command_error, Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        controller.startOrResume()
    }

    private fun onSessionEvent(event: Event) {
        val message = when (event) {
            Event.RESULT_CLOSED -> {
                notification.stop()
                stopSelf()
                return
            }
            Event.RESTORED -> R.string.checkpoint_restored
            Event.RESTORE_FAILED -> R.string.checkpoint_restore_error
            Event.SAVE_FAILED -> R.string.checkpoint_save_error
            Event.CLEAR_FAILED -> R.string.checkpoint_clear_error
            Event.LOCATION_DENIED -> R.string.location_permission_required
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (event == Event.RESTORE_FAILED || event == Event.LOCATION_DENIED) {
            notification.stop()
            stopSelf()
        }
    }
}
