package com.devhjs.runningtracker.data.location

import android.annotation.SuppressLint
import android.location.Location
import android.os.Looper
import com.devhjs.runningtracker.data.mapper.toLocationFix
import com.devhjs.runningtracker.data.mapper.toRunPoint
import com.devhjs.runningtracker.domain.location.LocationClient
import com.devhjs.runningtracker.domain.location.TrackingLocationClient
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * [LocationClient]의 기본 구현체입니다.
 * Google Play Services의 [FusedLocationProviderClient]를 사용하여 실제 위치 정보를 가져옵니다.
 */
class DefaultLocationClient @Inject constructor(
    private val client: FusedLocationProviderClient
) : LocationClient, TrackingLocationClient {
    override fun getLocationFlow() = updates(tracking = false).map { it.toRunPoint() }

    override fun trackingFixes() = updates(tracking = true).map { it.toLocationFix() }

    /**
     * FusedLocationProviderClient를 사용하여 주기적으로 위치 업데이트를 받습니다.
     *
     * - [callbackFlow]를 사용하여 콜백 기반의 위치 API를 코루틴 Flow로 변환합니다.
     * - [LocationRequest] 설정:
     *   - Priority.PRIORITY_HIGH_ACCURACY: 러닝 트래커이므로 가장 높은 정확도를 요청합니다.
     *   - Interval: 1초(1000ms)마다 위치 업데이트를 요청합니다.
     *
     * @suppress [SuppressLint("MissingPermission")] 이 함수를 호출하기 전에
     * 상위 레벨(UI 또는 ViewModel)에서 반드시 위치 권한(ACCESS_FINE_LOCATION 등)을 확인해야 합니다.
     */
    @SuppressLint("MissingPermission")
    private fun updates(tracking: Boolean): Flow<Location> = callbackFlow {
        // 위치 요청 설정: 높은 정확도, 1초 간격
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(1000L)
            .apply { if (tracking) setMaxUpdateAgeMillis(0L) }
            .build()

        // 위치 업데이트 콜백 정의
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                super.onLocationResult(result)
                if (tracking) result.locations.forEach { trySend(it) }
                else result.locations.lastOrNull()?.let { trySend(it) }
            }
        }

        // 홈 지도 표시용 캐시는 운동 경로에 넣지 않는다.
        if (!tracking) {
            client.lastLocation.addOnSuccessListener { location ->
                location?.let { trySend(it) }
            }
        }

        client.requestLocationUpdates(
            request,
            callback,
            Looper.getMainLooper()
        ).addOnFailureListener { error ->
            if (error is SecurityException) close(error) else close()
        }

        // Flow 수집이 종료(cancel)되면 위치 업데이트 요청을 중단하여 리소스 낭비 방지
        awaitClose {
            client.removeLocationUpdates(callback)
        }
    }
}
