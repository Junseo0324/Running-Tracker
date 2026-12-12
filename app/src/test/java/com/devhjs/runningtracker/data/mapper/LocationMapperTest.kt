package com.devhjs.runningtracker.data.mapper

import android.location.Location
import com.devhjs.runningtracker.domain.model.RunPoint
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationMapperTest {
    private val fix = mockk<Location> {
        every { latitude } returns 37.5665
        every { longitude } returns 126.978
        every { time } returns 1_700_000_000_000L
    }

    @Test
    fun `측정 시각과 수평 정확도를 좌표와 함께 전달한다`() {
        every { fix.hasAccuracy() } returns true
        every { fix.accuracy } returns 4.5f

        assertEquals(RunPoint(37.5665, 126.978, 1_700_000_000_000L, 4.5f), fix.toRunPoint())
    }

    @Test
    fun `정확도가 없는 위치는 오차 0미터와 구분한다`() {
        every { fix.hasAccuracy() } returns false

        assertNull(fix.toRunPoint().accuracyMeters)
    }
}
