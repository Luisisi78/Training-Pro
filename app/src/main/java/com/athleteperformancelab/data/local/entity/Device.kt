package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "device")
data class Device(
    @PrimaryKey val address: String,
    val name: String,
    val type: String, // "XOSS_X2_PRO" | "HUAWEI_WATCH_FIT" | "OTHER_BLE_HR"
    val lastSeenUtcMs: Long,
    val capabilitiesJson: String // {"hr":true,"rr":false,"battery":true}
)
