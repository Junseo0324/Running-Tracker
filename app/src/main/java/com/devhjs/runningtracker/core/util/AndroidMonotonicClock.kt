package com.devhjs.runningtracker.core.util

import android.os.SystemClock
import com.devhjs.runningtracker.domain.tracking.MonotonicClock
import javax.inject.Inject

class AndroidMonotonicClock @Inject constructor() : MonotonicClock {
    override fun nowMillis(): Long = SystemClock.elapsedRealtime()
}
