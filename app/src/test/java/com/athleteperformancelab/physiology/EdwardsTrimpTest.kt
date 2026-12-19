package com.athleteperformancelab.physiology

import org.junit.Assert.*
import org.junit.Test

class EdwardsTrimpTest {
    @Test fun weightsMinutesByZone() {
        val zones = (1..5).map { ZoneTime(it, (it - 1) * 10.0, it * 10.0, 1.0) }
        val result = EdwardsTrimp.calculate(zones)
        assertEquals(15.0, result.score, 0.001)
    }
}
