package com.athleteperformancelab.physiology

import org.junit.Assert.assertTrue
import org.junit.Test

class SessionHrAnalysisTest {

    @Test fun summaryWithRrZonesAndTrimp() {
        val n = 120
        val summary = SessionHrAnalysis.summarize(
            sessionId = 9,
            timestampsMs = (0 until n).map { it * 1000L },
            heartRateBpm = List(n) { 150 },
            rrCsv = List(n) { "400" }
        )
        assertTrue(summary.contains("sesión #9"))
        assertTrue(summary.contains("RMSSD 0.0 ms"))
        assertTrue(summary.contains("120/140/160/180"))
        assertTrue(summary.contains("Z3"))
        assertTrue(summary.contains("TRIMP Edwards"))
    }

    @Test fun gapSegmentsRrAndReportsInsufficient() {
        // Dos bloques de 30 RR separados por 60 s: ningún segmento llega a 60.
        val ts = (0 until 30).map { it * 1000L } + (0 until 30).map { 90_000L + it * 1000L }
        val summary = SessionHrAnalysis.summarize(
            sessionId = 10,
            timestampsMs = ts,
            heartRateBpm = List(60) { 140 },
            rrCsv = List(60) { "430" }
        )
        assertTrue(summary.contains("insuficientes"))
        assertTrue(summary.contains("2 segmento"))
    }

    @Test fun emptySession() {
        val summary = SessionHrAnalysis.summarize(11, emptyList(), emptyList(), emptyList())
        assertTrue(summary.contains("Sin muestras"))
    }
}
