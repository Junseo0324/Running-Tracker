package com.devhjs.runningtracker.tracking

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_CHANNEL_ID
import com.devhjs.runningtracker.core.Constants.NOTIFICATION_ID
import com.devhjs.runningtracker.core.util.TimeUtils
import com.devhjs.runningtracker.data.datasource.TempRunDataSourceImpl
import com.devhjs.runningtracker.debug.DemoDataReceiver
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.domain.usecase.RunResultOutcome
import com.devhjs.runningtracker.presentation.MainActivity
import com.devhjs.runningtracker.service.TrackingCommand
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** dev 전용. 실제 서비스를 실행하되 위치는 Hilt로 연결된 MockLocationClient에서 받는다. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 28)
class TrackingServiceTest {
    @Test
    fun installedApplicationOpensV3Database() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = EntryPointAccessors.fromApplication(
            context, DemoDataReceiver.DemoEntryPoint::class.java
        ).database().openHelper.readableDatabase
        assertEquals(3, db.version)
        db.query("PRAGMA integrity_check").use {
            assertTrue(it.moveToFirst())
            assertEquals("ok", it.getString(0))
        }
    }

    @Test
    fun pauseAndResume_keepElapsedTimeAndStartANewSegment() = exerciseService(false)

    @Test
    fun interruptedRun_waitsForExplicitResume() = exerciseService(true)

    private fun exerciseService(restore: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dependencies = EntryPointAccessors.fromApplication(
            context, DemoDataReceiver.DemoEntryPoint::class.java
        )
        val session = dependencies.runningManager().sessionState
        assumeTrue("기존 세션 보호", session.value.status == RunStatus.IDLE)
        assumeTrue("기존 임시 파일 보호", !context.getFileStreamPath("temp_run_state.json").exists())
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName, Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))
        fun currentNotification() = notifications.activeNotifications.singleOrNull {
            it.id == NOTIFICATION_ID
        }?.notification

        suspend fun assertNotification(elapsed: Long) {
            val expected = TimeUtils.getFormattedStopWatchTime(elapsed)
            var active = currentNotification()
            while (active == null || active.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() != expected) {
                delay(50)
                active = currentNotification()
            }
            assertEquals(NOTIFICATION_CHANNEL_ID, active.channelId)
            assertEquals(context.packageName, active.contentIntent.creatorPackage)
            assertTrue(active.flags and Notification.FLAG_ONGOING_EVENT != 0)
            assertTrue(active.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking {
                try {
                    withTimeout(15_000) {
                        val storage = TempRunDataSourceImpl(context)
                        if (restore) {
                            storage.persistState(
                                RunCheckpoint(
                                    7_123L, listOf(emptyList()), "previous", 123L, RunStatus.RUNNING, 0f
                                )
                            )
                            TrackingCommand.START_OR_RESUME.send(context)
                            val restored = session.first { it.status == RunStatus.PAUSED }
                            assertEquals("previous", restored.sessionId)
                            assertEquals(7_123L, restored.durationInMillis)
                            assertNotification(restored.durationInMillis)
                            assertNull(withTimeoutOrNull(500) { session.first { it.isTracking } })
                            TrackingCommand.START_OR_RESUME.send(context)
                            val resumed = session.first { it.isTracking && it.durationInMillis > 7_123L }
                            assertEquals("previous", resumed.sessionId)
                            assertEquals(2, resumed.pathPoints.size)
                            return@withTimeout
                        }
                        TrackingCommand.START_OR_RESUME.send(context)
                        val running = session.first {
                            it.isTracking && (it.pathPoints.firstOrNull()?.size ?: 0) >= 2 &&
                                it.durationInMillis >= 1_000L
                        }

                        while (storage.restoreState() == null) delay(50)
                        assertEquals(running.sessionId, storage.restoreState()?.sessionId)
                        TrackingCommand.PAUSE.send(context)
                        val paused = session.first { it.status == RunStatus.PAUSED }
                        while (storage.restoreState()?.status != RunStatus.PAUSED) delay(50)
                        assertEquals(paused.durationInMillis, storage.restoreState()?.timeInMillis)
                        assertTrue(paused.durationInMillis >= running.durationInMillis)
                        assertNotification(paused.durationInMillis)
                        assertNull(withTimeoutOrNull(300) {
                            session.first { it.durationInMillis != paused.durationInMillis }
                        })

                        TrackingCommand.START_OR_RESUME.send(context)
                        val resumed = session.first {
                            it.isTracking && it.pathPoints.size == 2 && it.pathPoints.last().isNotEmpty()
                        }
                        assertEquals(running.sessionId, resumed.sessionId)
                        assertEquals(paused.pathPoints.single(), resumed.pathPoints.first())
                        assertTrue(resumed.durationInMillis >= paused.durationInMillis)
                        session.first { it.durationInMillis > paused.durationInMillis }
                        // 재개한 타이머도 누적 운동 시간 기준으로 체크포인트를 기록해야 한다.
                        session.first { it.durationInMillis >= 5_000L }
                        var checkpoint = storage.restoreState()
                        while (checkpoint == null || checkpoint.timeInMillis < 5_000L) {
                            delay(50)
                            checkpoint = storage.restoreState()
                        }
                        assertTrue(checkpoint.timeInMillis >= 5_000L)
                        assertEquals(2, checkpoint.pathPoints.size)
                        assertEquals(paused.pathPoints.single().size, checkpoint.pathPoints.first().size)

                        TrackingCommand.PAUSE.send(context)
                        val finalPause = session.first { it.status == RunStatus.PAUSED }
                        TrackingCommand.FINISH.send(context)
                        val finished = session.first { it.status == RunStatus.FINISHED }
                        assertEquals(finalPause.copy(status = RunStatus.FINISHED), finished)
                        assertNotification(finished.durationInMillis)
                        while (storage.restoreState()?.status != RunStatus.FINISHED) delay(50)
                        assertEquals(finished.sessionId, storage.restoreState()?.sessionId)
                        val outcome = dependencies.discardRun()(checkNotNull(finished.sessionId))
                        assertEquals(RunResultOutcome.COMPLETED, outcome)
                        assertNull(storage.restoreState())
                        while (currentNotification() != null) delay(50)
                    }
                } finally {
                    if (session.value.status != RunStatus.IDLE) TrackingCommand.STOP.send(context)
                    withTimeout(5_000) {
                        val stopped = session.first { it.status == RunStatus.IDLE }
                        assertTrue(stopped.pathPoints.isEmpty())
                        assertEquals(0L, stopped.durationInMillis)
                        assertNull(stopped.sessionId)
                        while (context.getFileStreamPath("temp_run_state.json").exists()) delay(50)
                        while (currentNotification() != null) delay(50)
                    }
                }
            }
        }
    }
}
