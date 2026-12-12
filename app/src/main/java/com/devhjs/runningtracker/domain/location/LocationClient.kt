package com.devhjs.runningtracker.domain.location

import com.devhjs.runningtracker.domain.model.RunPoint
import kotlinx.coroutines.flow.Flow

/**
 * 위치 제공자의 측정값을 러닝 좌표로 전달한다.
 */
interface LocationClient {

    /**
     * 현재 위치 정보를 실시간 데이터 스트림(Flow) 형태로 제공합니다.
     * 사용자의 이동에 따라 지속적으로 업데이트되는 위치 데이터를 방출합니다.
     */
    fun getLocationFlow(): Flow<RunPoint>
}
