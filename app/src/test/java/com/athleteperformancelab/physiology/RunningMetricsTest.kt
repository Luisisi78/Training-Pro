package com.athleteperformancelab.physiology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningMetricsTest {
    @Test fun paceSpeedStrideCadence() {
        // 5 km en 25 min con 6500 pasos: 5:00 min/km, 12 km/h, zancada 0.769 m, 260 ppm.
        val m = RunningMetricsCalculator.calculate(5000.0, 1500.0, 6500)!!
        assertEquals("5:00 min/km", m.paceText())
        assertEquals(12.0, m.speedKmh, 0.001)
        assertEquals(0.769, m.strideLengthMeters!!, 0.001)
        assertEquals(260.0, m.cadenceStepsPerMinute!!, 0.001)
    }

    @Test fun noStepsNoStrideInvented() {
        val m = RunningMetricsCalculator.calculate(3000.0, 720.0)!!
        assertNull(m.strideLengthMeters)
        assertNull(m.cadenceStepsPerMinute)
        assertTrue(m.paceText() == "4:00 min/km")
    }

    @Test fun invalidInput() {
        assertNull(RunningMetricsCalculator.calculate(0.0, 600.0, 1000))
        assertNull(RunningMetricsCalculator.calculate(1000.0, 0.0, 1000))
    }
}
