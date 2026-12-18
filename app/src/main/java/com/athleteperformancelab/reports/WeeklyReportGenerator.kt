package com.athleteperformancelab.reports

import com.athleteperformancelab.data.local.entity.TrainingSession

/**
 * Genera informe semanal determinista.
 * Etiquetas:
 *  - [MEDIDO]: valor directo de sensor/registro
 *  - [CALC]: valor derivado por fórmula
 *  - [NO DISPONIBLE]: métrica que no pudo calcularse
 */
object WeeklyReportGenerator {
    fun generate(
        sessionsThisWeek: List<TrainingSession>,
        sessionsPreviousWeek: List<TrainingSession>,
        dailyLoadsThisWeek: List<Double>,
        dailyLoadsPrevWeek: List<Double>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("== INFORME SEMANAL ==\n")

        sb.appendLine("[MEDIDO] Sesiones esta semana: ${sessionsThisWeek.size}")
        sb.appendLine("[MEDIDO] Sesiones semana anterior: ${sessionsPreviousWeek.size}")

        val totalDurMin = sessionsThisWeek.sumOf { ((it.endUtcMs - it.startUtcMs) / 60_000L).toInt() }
        sb.appendLine("[MEDIDO] Duración total: $totalDurMin min")

        val loadNow = dailyLoadsThisWeek.sum()
        val loadPrev = dailyLoadsPrevWeek.sum()
        sb.appendLine("[CALC] Carga sRPE semanal: ${"%.0f".format(loadNow)}")
        if (loadPrev > 0) {
            val change = (loadNow - loadPrev) / loadPrev * 100.0
            sb.appendLine("[CALC] Cambio vs semana anterior: ${"%+.1f".format(change)}%")
        } else {
            sb.appendLine("[NO DISPONIBLE] Cambio de carga: sin línea base")
        }

        val rpes = sessionsThisWeek.mapNotNull { it.rpe }
        if (rpes.isNotEmpty()) {
            sb.appendLine("[CALC] RPE medio: ${"%.1f".format(rpes.average())}")
        }

        sb.appendLine("\n[NOTA] Este informe usa algoritmos deterministas. No es diagnóstico médico.")
        return sb.toString()
    }
}
