package com.devhjs.runningtracker.data.manager

import android.content.Context
import com.devhjs.runningtracker.data.datasource.TempRunDataSourceImpl
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import com.google.android.gms.maps.model.LatLng
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyRunCheckpointTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `1_6_0 임시 파일에서 시간과 구간 순서를 복구하고 자동으로 재개하지 않는다`() = runTest {
        // 현재 직렬화 코드로 생성하지 않아야 이후 포맷 변경 시 하위 호환성도 검증할 수 있다.
        val sample = checkNotNull(javaClass.getResource("/fixtures/temp_run_state_1_6_0.json"))
        val file = folder.newFile("temp_run_state.json").apply { writeText(sample.readText()) }
        val context = mockk<Context> {
            every { filesDir } returns folder.root
            every { openFileInput(file.name) } answers { file.inputStream() }
        }
        val manager = RunningManagerImpl(
            FakeGpsStatusClient(), TempRunDataSourceImpl(context), backgroundScope
        )

        manager.restoreState()

        assertFalse(manager.isTracking.value)
        assertEquals(90_500L, manager.durationInMillis.value)
        assertEquals(
            listOf(
                listOf(LatLng(37.5665, 126.978), LatLng(37.5675, 126.978)),
                listOf(LatLng(37.58, 127.01), LatLng(37.581, 127.01)),
                emptyList()
            ),
            manager.pathPoints.value
        )
    }
}
