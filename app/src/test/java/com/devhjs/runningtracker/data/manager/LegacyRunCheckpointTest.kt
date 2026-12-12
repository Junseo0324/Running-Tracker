package com.devhjs.runningtracker.data.manager

import android.content.Context
import com.devhjs.runningtracker.data.datasource.TempRunDataSourceImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.fake.FakeGpsStatusClient
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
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
            RunSessionRepositoryImpl(FakeGpsStatusClient(), backgroundScope),
            TempRunDataSourceImpl(context),
            calculator = RunCalculator { _, _ -> 10f }
        )

        manager.restoreState()

        assertFalse(manager.sessionState.value.isTracking)
        assertEquals(90_500L, manager.sessionState.value.durationInMillis)
        assertEquals(
            listOf(
                listOf(RunPoint(37.5665, 126.978), RunPoint(37.5675, 126.978)),
                listOf(RunPoint(37.58, 127.01), RunPoint(37.581, 127.01)),
                emptyList()
            ),
            manager.sessionState.value.pathPoints
        )
    }

    @Test
    fun `새 GPS 메타데이터가 있어도 1_6_0 JSON 구조로 저장한다`() = runTest {
        val file = folder.newFile("temp_run_state.json")
        val context = mockk<Context> {
            every { openFileOutput(file.name, Context.MODE_PRIVATE) } answers { file.outputStream() }
        }
        val checkpoint = RunCheckpoint(
            timeInMillis = 90_500L,
            pathPoints = listOf(
                listOf(RunPoint(37.5665, 126.978, 1_700_000_000_000L, 4.5f), RunPoint(37.5675, 126.978)),
                listOf(RunPoint(37.58, 127.01), RunPoint(37.581, 127.01)),
                emptyList()
            )
        )

        TempRunDataSourceImpl(context).persistState(checkpoint)

        val sample = checkNotNull(javaClass.getResource("/fixtures/temp_run_state_1_6_0.json"))
        assertEquals(Json.parseToJsonElement(sample.readText()), Json.parseToJsonElement(file.readText()))
    }
}
