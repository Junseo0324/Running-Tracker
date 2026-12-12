package com.devhjs.runningtracker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.Constants
import com.devhjs.runningtracker.core.Constants.ACTION_PAUSE_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_START_OR_RESUME_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_STOP_SERVICE
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_CHANNEL_ID
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_ID
import com.devhjs.runningtracker.core.util.LocationUtils
import com.devhjs.runningtracker.core.util.TimeUtils
import com.devhjs.runningtracker.domain.location.LocationClient
import com.devhjs.runningtracker.domain.manager.RunningManager
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.tracking.RunTimer
import com.devhjs.runningtracker.presentation.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * 러닝 기록을 백그라운드에서 추적하기 위한 포그라운드 서비스입니다.
 * 앱이 화면에 보이지 않을 때도 위치를 수집하고, 타이머를 갱신하며, 알림창을 통해 상태를 표시합니다.
 */
@AndroidEntryPoint
class TrackingService : LifecycleService() {

    // 첫 실행 여부 확인 플래그
    var isFirstRun = true
    // 서비스가 강제 종료(kill) 되었는지 확인하는 플래그
    var serviceKilled = false

    @Inject
    lateinit var locationClient: LocationClient
    @Inject
    lateinit var baseNotificationBuilder: NotificationCompat.Builder
    @Inject
    lateinit var runningManager: RunningManager
    @Inject
    lateinit var timer: RunTimer

    private val mainActivityPendingIntent: PendingIntent by lazy {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Constants.ACTION_SHOW_TRACKING_FRAGMENT
        }
        PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // 현재 상태에 따라 업데이트될 알림 빌더
    lateinit var trackingNotificationBuilder: NotificationCompat.Builder

    override fun onCreate() {
        super.onCreate()
        trackingNotificationBuilder = baseNotificationBuilder
        
        // 시작 명령에서는 먼저 기존 일시정지 여부를 확인한 뒤 join으로 복구를 시작한다.
        restoreJob = lifecycleScope.launch(start = CoroutineStart.LAZY) {
            if (!checkpointOperation(R.string.checkpoint_restore_error) { runningManager.restoreState() }) {
                restoreFailed = true
                ServiceCompat.stopForeground(this@TrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        lifecycleScope.launch {
            runningManager.sessionState
                .map { it.isTracking }
                .distinctUntilChanged()
                .collect { isTracking ->
                    updateLocationTracking(isTracking)
                    updateNotificationTrackingState()
                }
        }
    }

    // 서비스 시작 명령(Intent Action) 처리
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // START_STICKY 재생성 시에는 사용자 명령 없이 복구만 한다.
        if (intent == null || intent.action == ACTION_PAUSE_SERVICE) restoreJob.start()
        intent?.let {
            when (it.action) {
                ACTION_START_OR_RESUME_SERVICE -> {
                    serviceKilled = false
                    if (isFirstRun) {
                        if (startForegroundService()) {
                            isFirstRun = false
                        }
                    } else {
                        Timber.d("Resuming service...")
                        startTimer()
                    }
                }
                ACTION_PAUSE_SERVICE -> {
                    Timber.d("Paused service")
                    pauseService()
                }
                ACTION_STOP_SERVICE -> {
                    Timber.d("Stopped service")
                    killService(startId)
                }
            }
        }
        super.onStartCommand(intent, flags, startId)
        return START_STICKY // 시스템에 의해 강제 종료 시 서비스 재생성 시도
    }

    private var restoreFailed = false
    private lateinit var restoreJob: Job
    private var timerJob: Job? = null

    private fun startTimer() {
        if (timerJob?.isActive == true) return
        timerJob = lifecycleScope.launch {
            val alreadyPaused = runningManager.sessionState.value.status == RunStatus.PAUSED
            restoreJob.join()
            if (restoreFailed) return@launch
            // 새 운동을 시작하려던 첫 탭으로 이전 운동까지 자동 재개하지 않는다.
            val restored = runningManager.sessionState.value
            if (!alreadyPaused && restored.status == RunStatus.PAUSED) {
                updateNotificationTime(restored.durationInMillis)
                Toast.makeText(this@TrackingService, R.string.checkpoint_restored, Toast.LENGTH_LONG).show()
                return@launch
            }
            runningManager.startResumeRun()
            val baseline = runningManager.sessionState.value.durationInMillis
            var lastCheckpoint = baseline / CHECKPOINT_INTERVAL_MS
            timer.restore(baseline)
            timer.start()
            saveCheckpoint()
            timer.ticks().collect { elapsed ->
                runningManager.updateDuration(elapsed)
                updateNotificationTime(elapsed)
                // 절전 등으로 5초 경계를 건너뛰어도 최신 상태만 한 번 저장한다.
                val checkpoint = elapsed / CHECKPOINT_INTERVAL_MS
                if (checkpoint > lastCheckpoint) {
                    lastCheckpoint = checkpoint
                    saveCheckpoint()
                }
            }
        }
    }

    // 알림창에 표시되는 러닝 시간 업데이트
    private fun updateNotificationTime(timeInMillis: Long) {
        if (!serviceKilled) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notification = trackingNotificationBuilder
                .setContentText(TimeUtils.getFormattedStopWatchTime(timeInMillis))
            notificationManager.notify(NOTIFICATION_ID, notification.build())
        }
    }

    // 서비스 일시 정지 (타이머 중지)
    private fun pauseService() {
        timerJob?.cancel()
        timerJob = null
        val elapsed = timer.pause()
        lifecycleScope.launch {
            runningManager.pauseRun(elapsed)
            saveCheckpoint()
        }
    }

    private var saveWarningShown = false

    private fun saveCheckpoint() {
        lifecycleScope.launch {
            val saved = checkpointOperation(R.string.checkpoint_save_error, !saveWarningShown) {
                runningManager.persistState()
            }
            saveWarningShown = !saved
        }
    }

    private suspend fun checkpointOperation(
        message: Int,
        notify: Boolean = true,
        operation: suspend () -> Unit
    ): Boolean = try {
        operation()
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.e("Checkpoint operation failed: %s", failure.javaClass.simpleName)
        if (notify) Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        false
    }

    private fun killService(startId: Int) {
        serviceKilled = true
        isFirstRun = true
        restoreJob.cancel()
        timer.reset()
        timerJob?.cancel()
        timerJob = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        lifecycleScope.launch {
            checkpointOperation(R.string.checkpoint_clear_error) { runningManager.stopRun() }
            stopSelf(startId)
        }
    }

    private var locationJob: Job? = null

    // 위치 추적 업데이트 로직 (권한 필요)
    private fun updateLocationTracking(isTracking: Boolean) {
        if (isTracking) {
            if (LocationUtils.hasLocationPermissions(this)) {
                // 기존 작업 취소 후 새로운 위치 수집 시작
                locationJob?.cancel()
                locationJob = lifecycleScope.launch {
                    locationClient.getLocationFlow()
                        .collect { location ->
                            // 타이머가 작동 중일 때만 위치 데이터 저장
                            if (runningManager.sessionState.value.isTracking) {
                                runningManager.addLocation(location)
                                Timber.d("NEW LOCATION: ${location.latitude}, ${location.longitude}")
                            }
                        }
                }
            }
        } else {
            // 추적 중지 시 위치 수집 작업 취소
            locationJob?.cancel()
            locationJob = null
        }
    }

    // 포그라운드 서비스 시작 및 알림 채널 생성
    // @return 포그라운드 승격 성공 여부
    private fun startForegroundService(): Boolean {
        if (!LocationUtils.hasLocationPermissions(this)) {
            Timber.e("위치 권한이 없어 포그라운드 서비스를 시작할 수 없습니다. 서비스를 중지합니다.")
            stopSelf()
            return false
        }

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            createNotificationChannel(notificationManager)
        }

        return try {
            // 매니페스트의 foregroundServiceType 과 일치시켜 명시적으로 승격한다.
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                baseNotificationBuilder.build(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                } else {
                    0
                }
            )
            startTimer()
            true
        } catch (e: SecurityException) {
            Timber.e(e, "startForeground 호출 중 SecurityException 발생, 서비스를 중지합니다.")
            pauseService()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            false
        }
    }

    // 러닝 상태에 따라 알림창 업데이트 (시간만 표시)
    private fun updateNotificationTrackingState() {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val currentTimeInMillis = runningManager.sessionState.value.durationInMillis
        val formattedTime = TimeUtils.getFormattedStopWatchTime(currentTimeInMillis)

        trackingNotificationBuilder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setAutoCancel(false)
            .setOngoing(true)
            .setSmallIcon(R.drawable.workout_run)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(formattedTime)
            .setContentIntent(mainActivityPendingIntent)

        if (!serviceKilled) {
            notificationManager.notify(NOTIFICATION_ID, trackingNotificationBuilder.build())
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun createNotificationChannel(notificationManager: NotificationManager) {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        notificationManager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHECKPOINT_INTERVAL_MS = 5_000L
    }
}
