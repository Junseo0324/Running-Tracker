package com.devhjs.runningtracker.presentation.util

import com.devhjs.runningtracker.domain.model.RunPoint
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class MapPointMapperTest {
    @Test
    fun `지도 변환 시 빈 구간과 좌표 순서를 유지한다`() {
        val path = listOf(
            listOf(RunPoint(37.5, 127.0), RunPoint(37.501, 127.001)),
            emptyList(),
            listOf(RunPoint(-33.9, 151.2))
        )

        assertEquals(
            listOf(
                listOf(LatLng(37.5, 127.0), LatLng(37.501, 127.001)),
                emptyList(),
                listOf(LatLng(-33.9, 151.2))
            ),
            path.toMapSegments()
        )
    }
}
