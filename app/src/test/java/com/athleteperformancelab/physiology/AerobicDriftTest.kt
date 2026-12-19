package com.athleteperformancelab.physiology

import org.junit.Assert.*
import org.junit.Test

class AerobicDriftTest {
    @Test fun computesZeroDriftForStableEffort() {
        val points = (0..20).map { AerobicPoint(it * 1.0, 150.0, 3.0) }
        val result = AerobicDrift.calculate(points)
        assertNotNull(result)
        assertEquals(0.0, result!!.decouplingPercent, 0.0001)
    }
}
