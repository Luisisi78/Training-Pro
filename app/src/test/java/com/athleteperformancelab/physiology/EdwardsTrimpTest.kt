package com.athleteperformancelab.physiology

import org.junit.Assert.*
import org.junit.Test

class EdwardsTrimpTest {
    @Test fun weightsMinutesByZone() {
        // 60 s = 1 min por zona; Edwards TRIMP = 1*(1+2+3+4+5) = 15.
        val zones = (1..5).map { ZoneTime(it, (it - 1) * 10.0, it * 10.0, seconds = 60.0) }
        val result = EdwardsTrimp.calculate(zones)
        assertEquals(15.0, result.score, 0.001)
    }
}
