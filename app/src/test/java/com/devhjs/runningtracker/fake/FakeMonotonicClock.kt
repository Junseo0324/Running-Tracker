package com.devhjs.runningtracker.fake

import com.devhjs.runningtracker.domain.tracking.MonotonicClock

class FakeMonotonicClock : MonotonicClock {
    private var now = 0L

    override fun nowMillis(): Long = now

    fun advanceBy(millis: Long) {
        require(millis >= 0)
        now += millis
    }
}
