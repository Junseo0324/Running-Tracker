package com.devhjs.runningtracker.domain.model

/** 기존 임시 파일과 저장된 경로에는 위치 측정 시각과 정확도가 없다. */
data class RunPoint(
    val latitude: Double,
    val longitude: Double,
    val timestampMillis: Long? = null,
    val accuracyMeters: Float? = null
)

/** 각 구간은 일시정지로 끊어진 경로다. 서로 다른 구간 사이의 이동은 거리에 포함하지 않는다. */
typealias RunPath = List<List<RunPoint>>
