package com.athleteperformancelab.physiology

import com.athleteperformancelab.data.local.entity.HeartRateSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HeartRateAnalyzerTest {
    private fun samples(bpms: List<Int>): List<HeartRateSample> =
        bpms.mapIndexed { i, bpm ->
            HeartRateSample(timestampUtcMs = i * 1000L, bpm = bpm, sourceDeviceId = "test")
        }

    @Test fun `summarize returns null for empty`() {
        assertNull(HeartRateAnalyzer.summarize(emptyList()))
    }

    @Test fun `summarize of 150 160 170`() {
        val s = samples(listOf(150, 160, 170))
        val sum = HeartRateAnalyzer.summarize(s)!!
        assertEquals(160.0, sum.meanBpm, 1e-6)
        assertEquals(170, sum.maxBpm)
        assertEquals(150, sum.minBpm)
        assertEquals(3, sum.sampleCount)
    }
    @Test fun `drift of first 140 second 154 is 10 percent`() {
        val s = samples(List(20) { 140 } + List(20) { 154 })
        val drift = HeartRateAnalyzer.cardiacDriftPercent(s)
        assertNotNull(drift)
        assertEquals(10.0, drift!!, 1e-6)
    }

    @Test fun `drift needs at least 20 samples`() {
        val s = samples(List(19) { 140 })
        assertNull(HeartRateAnalyzer.cardiacDriftPercent(s))
    }

    @Test fun `zone distribution for max hr 200`() {
        // 100 bpm→Z1 (50%), 130→Z2 (65%), 150→Z3 (75%), 170→Z4 (85%), 190→Z5 (95%)
        val s = samples(listOf(100, 130, 150, 170, 190))
        val dist = HeartRateAnalyzer.zoneDistribution(s, 200)
        assertEquals(1, dist.secondsPerZone[HeartRateZone.Z1])
        assertEquals(1, dist.secondsPerZone[HeartRateZone.Z5])
    }

    @Test fun `cardiac recovery 60s`() {
        val s = samples(listOf(140, 170, 160, 150, 140))
        // peak at idx 1 (170), sample at +60s = idx 1+60 but only 5 samples
        // Ajustamos a timestamps de 30s
        val sp = listOf(
            HeartRateSample(timestampUtcMs = 0L, bpm = 140, sourceDeviceId = "t"),
            HeartRateSample(timestampUtcMs = 30_000L, bpm = 170, sourceDeviceId = "t"),
            HeartRateSample(timestampUtcMs = 60_000L, bpm = 160, sourceDeviceId = "t"),
            HeartRateSample(timestampUtcMs = 90_000L, bpm = 150, sourceDeviceId = "t")
        )
        // target >= peak+60s = 90_000  150
        val rec = HeartRateAnalyzer.cardiacRecovery60s(sp)
        assertEquals(20, rec) // 170 - 150
    }
}
