package com.athleteperformancelab.physiology

import org.junit.Assert.*
import org.junit.Test

class HrvCalculatorTest {
    @Test fun calculatesStableRrMetrics() {
        val rr = List(300) { 1000.0 + if (it % 2 == 0) 5.0 else -5.0 }
        val result = HrvCalculator.calculate(rr)
        assertNotNull(result.rmssdMs)
        assertNotNull(result.sdnnMs)
        assertTrue(result.acceptedCount >= 290)
        assertNotNull(result.pnn50Percent)
        assertNotNull(result.sd1Ms)
        assertNotNull(result.sd2Ms)
    }

    @Test fun rejectsInsufficientData() {
        val result = HrvCalculator.calculate(List(20) { 1000.0 })
        assertNull(result.rmssdMs)
        assertTrue(result.status.contains("insuficientes"))
    }
}
