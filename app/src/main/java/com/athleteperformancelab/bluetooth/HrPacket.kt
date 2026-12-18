package com.athleteperformancelab.bluetooth

data class HrPacket(
    val bpm: Int,
    val rrIntervalsMs: List<Int>,
    val sensorContactSupported: Boolean,
    val sensorContactDetected: Boolean,
    val energyExpended: Int?
)
