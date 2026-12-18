package com.athleteperformancelab.hrv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class HrvMetricsTest {

    @Test
    fun `rmssd of constant rr is zero`() {
        val rr = List(60) { 800 }
        val flags = List(60) { 0 }
        val res = HrvMetrics.compute(rr, flags)!!
        assertEquals(0.0, res.rmssdMs, 1e-6)
        assertEquals(0.0, res.sdnnMs, 1e-6)
    }

    @Test
    fun `rmssd of alternating 800 900`() {
        val rr = List(60) { i -> if (i % 2 == 0) 800 else 900 }
        val flags = List(60) { 0 }
        val res = HrvMetrics.compute(rr, flags)!!
        // diffs siempre ±100  diffs^2 = 10000
        assertEquals(100.0, res.rmssdMs, 1e-6)
    }

    @Test
    fun `sdnn of two values`() {
        // 30 valores: 29 de 800 y 1 de 1000
        val rr = MutableList(30) { 800 }
        rr[29] = 1000
        val flags = List(30) { 0 }
        val res = HrvMetrics.compute(rr, flags)!!
        val mean = (29 * 800 + 1000) / 30.0
        val varExpected = ((29 * (800 - mean) * (800 - mean)) + ((1000 - mean) * (1000 - mean))) / 30.0
        assertEquals(sqrt(varExpected), res.sdnnMs, 1e-6)
    }

    @Test
    fun `not enough valid rr returns null`() {
        val rr = List(29) { 800 }
        val flags = List(29) { 0 }
        assertNull(HrvMetrics.compute(rr, flags))
    }

    @Test
    fun `too many artifacts returns null`() {
        val rr = List(100) { 800 }
        val flags = MutableList(100) { 0 }
        for (i in 0 until 10) flags[i] = 1 // 10% > 5%
        assertNull(HrvMetrics.compute(rr, flags))
    }

    @Test
    fun `artifact detector marks jumps`() {
        val rr = listOf(800, 810, 1500, 820)
        val flags = ArtifactDetector.flag(rr)
        assertEquals(0, flags[0])
        assertEquals(0, flags[1])
        assertEquals(1, flags[2]) // jump > 20%
        assertEquals(1, flags[3]) // 820 vs 1500  jump
    }

    @Test
    fun `lnrmssd is natural log of rmssd`() {
        val rr = List(60) { i -> if (i % 2 == 0) 800 else 900 }
        val flags = List(60) { 0 }
        val res = HrvMetrics.compute(rr, flags)!!
        assertNotNull(res)
        assertEquals(kotlin.math.ln(100.0), res.lnRmssd, 1e-6)
        assertTrue(res.validCount == 60)
    }
}
