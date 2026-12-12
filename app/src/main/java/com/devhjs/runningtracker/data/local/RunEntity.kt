package com.devhjs.runningtracker.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "running_table",
    indices = [Index(value = ["sessionId"], unique = true)]
)
data class RunEntity(
    var timestamp: Long = 0L,
    var avgSpeedInKMH: Float = 0f,
    var distanceInMeters: Int = 0,
    var timeInMillis: Long = 0L,
    var caloriesBurned: Int = 0,
    var img: ByteArray? = null,
    val sessionId: String? = null
) {
    @PrimaryKey(autoGenerate = true)
    var id: Int? = null
}


