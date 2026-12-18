package com.athleteperformancelab.reports

import com.athleteperformancelab.data.local.entity.TrainingSession
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyReportGeneratorTest {
    @Test fun `report includes medido and calc labels`() {
        val now = System.currentTimeMillis()
        val s = TrainingSession(
            startUtcMs = now - 3600_000,
            endUtcMs = now,
            type = "AEROBIC",
            rpe = 6,
            source = "manual"
        )
        val report = WeeklyReportGenerator.generate(
            listOf(s), emptyList(),
            listOf(10.0, 20.0), listOf(15.0)
        )
        assertTrue(report.contains("[MEDIDO]"))
        assertTrue(report.contains("[CALC]"))
        assertTrue(report.contains("INFORME SEMANAL"))
    }
}
