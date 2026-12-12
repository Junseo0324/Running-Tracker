package com.devhjs.runningtracker.tracking

import android.Manifest
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.devhjs.runningtracker.core.Constants.ACTION_PAUSE_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_START_OR_RESUME_SERVICE
import com.devhjs.runningtracker.core.Constants.ACTION_STOP_SERVICE
import com.devhjs.runningtracker.debug.DemoDataReceiver
import com.devhjs.runningtracker.presentation.MainActivity
import com.devhjs.runningtracker.service.TrackingService
import dagger.hilt.android.EntryPointAccessors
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
    fun pauseAndResume_keepElapsedTimeAndStartANewSegment() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val manager = EntryPointAccessors.fromApplication(
            context, DemoDataReceiver.DemoEntryPoint::class.java
        ).runningManager()
        assumeTrue("기존 세션 보호", !manager.isTracking.value && manager.pathPoints.value.isEmpty())
        assumeTrue("기존 임시 파일 보호", !context.getFileStreamPath("temp_run_state.json").exists())
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION
        )

        fun send(action: String) {
            context.startService(Intent(context, TrackingService::class.java).setAction(action))
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking {
                try {
                    withTimeout(15_000) {
                        send(ACTION_START_OR_RESUME_SERVICE)
                        manager.isTracking.first { it }
                        manager.pathPoints.first { (it.firstOrNull()?.size ?: 0) >= 2 }
                        manager.durationInMillis.first { it >= 1_000L }

                        send(ACTION_PAUSE_SERVICE)
                        manager.isTracking.first { !it }
                        val pausedAt = manager.durationInMillis.value
                        val firstSegment = manager.pathPoints.value.single().toList()
                        assertTrue(pausedAt >= 1_000L)
                        assertNull(withTimeoutOrNull(300) {
                            manager.durationInMillis.first { it != pausedAt }
                        })

                        send(ACTION_START_OR_RESUME_SERVICE)
                        manager.isTracking.first { it }
                        val resumed = manager.pathPoints.first { it.size == 2 && it.last().isNotEmpty() }
                        assertEquals(firstSegment, resumed.first())
                        assertTrue(manager.durationInMillis.value >= pausedAt)
                        manager.durationInMillis.first { it > pausedAt }
                    }
                } finally {
                    send(ACTION_STOP_SERVICE)
                    withTimeout(5_000) {
                        manager.isTracking.first { !it }
                        manager.pathPoints.first { it.isEmpty() }
                        manager.durationInMillis.first { it == 0L }
                    }
                }
            }
        }
    }
}
