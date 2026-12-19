package com.athleteperformancelab.physiology

import org.junit.Assert.*
import org.junit.Test

class TrainingLoadCalculatorTest {
    @Test fun srpeLoadIsDurationTimesRpe() {
        assertEquals(600.0, TrainingLoadCalculator.srpeLoad(60.0, 10.0), 0.001)
    }

    @Test fun returnsLoadTrend() {
        val data = (1L..28L).map { DailyLoad(it, 50.0) }
        val result = TrainingLoadCalculator.calculate(data)
        assertTrue(result.acuteEwma > 0)
        assertTrue(result.chronicEwma > 0)
    }
}
