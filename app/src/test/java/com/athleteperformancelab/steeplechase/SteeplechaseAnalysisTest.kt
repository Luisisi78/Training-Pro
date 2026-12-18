package com.athleteperformancelab.steeplechase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SteeplechaseAnalysisTest {
    @Test fun `constant paces have zero std and zero loss`() {
        val reps = List(5) { RepPace(it, 210.0, 175, 185) }
        val res = SteeplechaseAnalysis.compute(reps)
        assertEquals(0.0, res.stdPaceSecPerKm, 1e-6)
        assertEquals(0.0, res.paceLossPercent, 1e-6)
        assertEquals(0.0, res.hrDriftPercent!!, 1e-6)
        assertTrue(res.hasEnoughReps)
    }

    @Test fun `pace loss of 5 percent`() {
        val reps = listOf(
            RepPace(0, 200.0, 170, 180),
            RepPace(1, 210.0, 172, 182)
        )
        val res = SteeplechaseAnalysis.compute(reps)
        assertEquals(5.0, res.paceLossPercent, 1e-6)
        assertFalse(res.hasEnoughReps)
    }

    @Test fun `single rep has no consistency`() {
        val res = SteeplechaseAnalysis.compute(listOf(RepPace(0, 210.0, null, null)))
        assertFalse(res.hasEnoughReps)
        assertNull(res.hrDriftPercent)
    }
}
