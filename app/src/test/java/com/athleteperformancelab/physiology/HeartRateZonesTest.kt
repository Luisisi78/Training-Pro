package com.athleteperformancelab.physiology

import org.junit.Assert.*
import org.junit.Test

class HeartRateZonesTest {
    @Test fun countsTimeInZonesWithoutFillingLargeGaps() {
        val zones = HeartRateZones.timeInZones(
            listOf(TimedHeartRate(0.0, 110.0), TimedHeartRate(1.0, 115.0),
                TimedHeartRate(100.0, 170.0), TimedHeartRate(101.0, 175.0)),
            listOf(120.0, 140.0, 160.0)
        )
        assertEquals(1.0, zones[0].seconds, 0.001)
        assertEquals(1.0, zones[3].seconds, 0.001)
    }
}
