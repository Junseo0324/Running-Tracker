package com.devhjs.runningtracker.data.repository

import app.cash.turbine.test
import com.devhjs.runningtracker.core.util.PolylineEncoder
import com.devhjs.runningtracker.data.local.RunDAO
import com.devhjs.runningtracker.data.local.RunEntity
import com.devhjs.runningtracker.domain.model.Run
import com.devhjs.runningtracker.domain.model.RunPoint
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [MainRepositoryImpl]은 DAO 위임 + Entity/Domain 매핑만 담당하므로
 * DAO를 mock 으로 두고 "올바르게 위임했는가 / 올바르게 매핑했는가"를 검증한다.
 */
class MainRepositoryImplTest {

    private val runDao: RunDAO = mockk()
    private lateinit var repository: MainRepositoryImpl

    private val entity = RunEntity(
        sessionId = "session-1",
        timestamp = 1_700_000_000_000L,
        avgSpeedInKMH = 9.5f,
        distanceInMeters = 5_000,
        timeInMillis = 1_800_000L,
        caloriesBurned = 300
    ).also { it.id = 1 }

    private val run = Run(
        id = 1,
        sessionId = "session-1",
        timestamp = 1_700_000_000_000L,
        avgSpeedInKMH = 9.5f,
        distanceInMeters = 5_000,
        timeInMillis = 1_800_000L,
        caloriesBurned = 300
    )

    @Before
    fun setUp() {
        repository = MainRepositoryImpl(runDao)
    }

    @Test
    fun `insertRun은 Run을 Entity로 변환해 DAO에 위임한다`() = runTest {
        val captured = slot<RunEntity>()
        coEvery { runDao.insertRunWithPath(capture(captured), any()) } just Runs

        repository.insertRun(run)

        coVerify(exactly = 1) { runDao.insertRunWithPath(any(), "") }
        assertEquals("session-1", captured.captured.sessionId)
        assertEquals(1, captured.captured.id)
        assertEquals(run.timestamp, captured.captured.timestamp)
        assertEquals(run.distanceInMeters, captured.captured.distanceInMeters)
    }

    @Test
    fun `insertRun은 경로를 인코딩해 기록과 함께 저장한다`() = runTest {
        val path = listOf(listOf(RunPoint(37.5, 127.0), RunPoint(37.501, 127.001)))
        val encoded = slot<String>()
        coEvery { runDao.insertRunWithPath(any(), capture(encoded)) } just Runs

        repository.insertRun(run, path)

        assertEquals(PolylineEncoder.encodePath(path), encoded.captured)
    }

    @Test
    fun `deleteRun은 기록과 경로를 함께 지우도록 DAO에 위임한다`() = runTest {
        val captured = slot<RunEntity>()
        coEvery { runDao.deleteRunWithPath(capture(captured)) } just Runs

        repository.deleteRun(run)

        coVerify(exactly = 1) { runDao.deleteRunWithPath(any()) }
        assertEquals("session-1", captured.captured.sessionId)
        assertEquals(1, captured.captured.id)
    }

    @Test
    fun `getRunById는 Entity를 Domain으로 매핑하고 없으면 null을 돌려준다`() = runTest {
        coEvery { runDao.getRunById(1) } returns entity
        coEvery { runDao.getRunById(2) } returns null

        assertEquals(run, repository.getRunById(1))
        assertNull(repository.getRunById(2))
    }

    @Test
    fun `getRunPath는 저장된 경로를 복원하고 경로가 없으면 빈 리스트를 돌려준다`() = runTest {
        val path = listOf(listOf(RunPoint(37.5, 127.0)), listOf(RunPoint(37.502, 127.002)))
        coEvery { runDao.getEncodedPath(1) } returns PolylineEncoder.encodePath(path)
        coEvery { runDao.getEncodedPath(2) } returns null

        assertEquals(2, repository.getRunPath(1).size)
        assertTrue(repository.getRunPath(2).isEmpty())
    }

    @Test
    fun `getAllRunsSortedByDate는 Entity Flow를 Domain Flow로 매핑한다`() = runTest {
        every { runDao.getAllRunsSortedByDate() } returns flowOf(listOf(entity))

        repository.getAllRunsSortedByDate().test {
            assertEquals(listOf(run), awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `getAllRunsSortedByDistance는 Entity Flow를 Domain Flow로 매핑한다`() = runTest {
        every { runDao.getAllRunsSortedByDistance() } returns flowOf(listOf(entity))

        repository.getAllRunsSortedByDistance().test {
            assertEquals(listOf(run), awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `getAllRunsSortedByTimeInMillis는 Entity Flow를 Domain Flow로 매핑한다`() = runTest {
        every { runDao.getAllRunsSortedByTimeInMillis() } returns flowOf(listOf(entity))

        repository.getAllRunsSortedByTimeInMillis().test {
            assertEquals(listOf(run), awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `getAllRunsSortedByAvgSpeed는 Entity Flow를 Domain Flow로 매핑한다`() = runTest {
        every { runDao.getAllRunsSortedByAvgSpeed() } returns flowOf(listOf(entity))

        repository.getAllRunsSortedByAvgSpeed().test {
            assertEquals(listOf(run), awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `getAllRunsSortedByCaloriesBurned는 Entity Flow를 Domain Flow로 매핑한다`() = runTest {
        every { runDao.getAllRunsSortedByCaloriesBurned() } returns flowOf(listOf(entity))

        repository.getAllRunsSortedByCaloriesBurned().test {
            assertEquals(listOf(run), awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `기록이 없으면 빈 리스트를 그대로 방출한다`() = runTest {
        every { runDao.getAllRunsSortedByDate() } returns flowOf(emptyList())

        repository.getAllRunsSortedByDate().test {
            assertEquals(emptyList<Run>(), awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `DAO Flow가 여러 번 방출하면 그때마다 매핑되어 전달된다`() = runTest {
        val second = RunEntity(timestamp = 2L).also { it.id = 2 }
        every { runDao.getAllRunsSortedByDate() } returns flowOf(
            listOf(entity),
            listOf(entity, second)
        )

        repository.getAllRunsSortedByDate().test {
            assertEquals(1, awaitItem().size)
            assertEquals(2, awaitItem().size)
            awaitComplete()
        }
    }

    @Test
    fun `합계 조회는 매핑 없이 DAO Flow를 그대로 전달한다`() = runTest {
        every { runDao.getTotalAvgSpeed() } returns flowOf(10.5f)
        every { runDao.getTotalDistance() } returns flowOf(12_345)
        every { runDao.getTotalCaloriesBurned() } returns flowOf(700)
        every { runDao.getTotalTimeInMillis() } returns flowOf(3_600_000L)

        repository.getTotalAvgSpeed().test {
            assertEquals(10.5f, awaitItem(), 0f)
            awaitComplete()
        }
        repository.getTotalDistance().test {
            assertEquals(12_345, awaitItem())
            awaitComplete()
        }
        repository.getTotalCaloriesBurned().test {
            assertEquals(700, awaitItem())
            awaitComplete()
        }
        repository.getTotalTimeInMillis().test {
            assertEquals(3_600_000L, awaitItem())
            awaitComplete()
        }
    }
}
