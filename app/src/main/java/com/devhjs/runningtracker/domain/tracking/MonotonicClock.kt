package com.devhjs.runningtracker.domain.tracking

/** 달력 시각 변경과 무관하게 흐르는 시간. 반환값은 같은 부팅 내의 차이만 사용한다. */
fun interface MonotonicClock {
    fun nowMillis(): Long
}
