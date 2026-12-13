package com.devhjs.runningtracker.data.location

import android.os.SystemClock
import com.devhjs.runningtracker.domain.location.LocationClient
import com.devhjs.runningtracker.domain.location.LocationFix
import com.devhjs.runningtracker.domain.location.TrackingLocationClient
import com.devhjs.runningtracker.domain.model.RunPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * 테스트 및 개발을 위한 [LocationClient]의 Mock 구현체입니다.
 * 실제 GPS 신호 없이 시뮬레이션된 위치 데이터를 제공합니다.
 */
class MockLocationClient @Inject constructor() : LocationClient, TrackingLocationClient {
    override fun trackingFixes() = getLocationFlow().map {
        LocationFix(it, SystemClock.elapsedRealtime(), 3f, 0.2f)
    }

    override fun getLocationFlow(): Flow<RunPoint> = flow {
        var lat = 37.5665
        val lng = 126.9780

        while (true) {
            emit(RunPoint(lat, lng, timestampMillis = System.currentTimeMillis(), accuracyMeters = 5f))
            delay(1000L) // 1초 간격

            // 1초에 약 3m 이동하는 일정한 러닝 경로
            lat += 0.000027
        }
    }
}
