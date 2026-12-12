package com.devhjs.runningtracker.presentation.util

import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.model.RunPoint
import com.google.android.gms.maps.model.LatLng

internal fun RunPoint.toLatLng() = LatLng(latitude, longitude)

internal fun RunPath.toMapSegments() = map { segment -> segment.map { it.toLatLng() } }
