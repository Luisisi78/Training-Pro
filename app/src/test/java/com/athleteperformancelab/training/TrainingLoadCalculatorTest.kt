package com.athleteperformancelab.training

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingLoadCalculatorTest {
    @Test fun `srpe of rpe 7 duration 60 is 420`() {
        assertEquals(420.0, TrainingLoadCalculator.srpe(7, 60), 1e-6)
    }

    @Test fun `ewma first step for 7 days`() {
        val lambda = 2.0 / 8.0
        val result = TrainingLoadCalculator.ewma(previous = 0.0, current = 100.0, days = 7)
        assertEquals(lambda * 100.0, result, 1e-6)
    }

    @Test fun `ewma steady state equals current`() {
        var v = 100.0
        repeat(50) { v = TrainingLoadCalculator.ewma(v, 100.0, 7) }
        assertEquals(100.0, v, 1e-6)
    }
}
