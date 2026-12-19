package com.athleteperformancelab.physiology

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Análisis post-sesión XOSS: HRV desde RR (CSV por muestra), tiempo en zonas
 * y TRIMP de Edwards. Sin perfil del atleta se usan límites fijos
 * provisionales 120/140/160/180 ppm, declarados en el resumen; no se inventa
 * edad ni FC máxima.
 */
object SessionHrAnalysis {
    val PROVISIONAL_ZONE_BOUNDS_BPM = listOf(120.0, 140.0, 160.0, 180.0)
    const val MAX_GAP_MS = 5_000L

    /**
     * [timestampsMs], [heartRateBpm] y [rrCsv] alineados por muestra, en
     * cualquier orden (se ordenan por timestamp). Los RR se segmentan cuando
     * hay un hueco >5 s entre muestras consecutivas: nunca se unen intervalos
     * a través de un hueco.
     */
    fun summarize(
        sessionId: Long,
        timestampsMs: List<Long>,
        heartRateBpm: List<Int>,
        rrCsv: List<String?>
    ): String {
        val order = timestampsMs.indices.sortedBy { timestampsMs[it] }
        val ts = order.map { timestampsMs[it] }
        val bpm = order.map { heartRateBpm.getOrNull(it) ?: 0 }
        val rr = order.map { rrCsv.getOrNull(it) }
        val lines = mutableListOf<String>()
        lines += "Análisis sesión #$sessionId (XOSS)"

        if (ts.isEmpty()) {
            lines += "Sin muestras guardadas: nada que analizar."
            return lines.joinToString("\n")
        }
        val durationSec = ((ts.last() - ts.first()) / 1000.0).roundToInt()
        val validBpm = bpm.filter { it in 30..240 }
        lines += "Muestras: ${ts.size} · duración ${durationSec / 60} min ${durationSec % 60} s" +
            if (validBpm.isNotEmpty()) {
                " · FC media ${validBpm.average().roundToInt()} ppm (mín ${validBpm.min()}, máx ${validBpm.max()})"
            } else " · sin FC válida"

        // Segmentos RR separados por huecos >5 s entre muestras.
        val segments = mutableListOf<List<Double>>()
        var current = mutableListOf<Double>()
        for (i in ts.indices) {
            if (i > 0 && ts[i] - ts[i - 1] > MAX_GAP_MS && current.isNotEmpty()) {
                segments += current
                current = mutableListOf()
            }
            rr[i]?.split(",")?.forEach { part ->
                part.trim().toDoubleOrNull()?.let { current += it }
            }
        }
        if (current.isNotEmpty()) segments += current
        val totalRr = segments.sumOf { it.size }
        val hrvResults = segments.map { HrvCalculator.calculate(it) }
        val best = hrvResults.maxByOrNull { it.acceptedCount }
        if (best != null && best.rmssdMs != null) {
            lines += "VFC (segmento RR más largo de ${segments.size}, $totalRr RR en total): " +
                "RMSSD ${fmt(best.rmssdMs)} ms · SDNN ${fmt(best.sdnnMs)} ms · " +
                "pNN50 ${fmt(best.pnn50Percent)}% · RR medio ${fmt(best.meanRrMs)} ms · " +
                "artefactos ${fmt(best.artifactPercent)}% (${best.acceptedCount}/${best.inputCount} aceptados)"
            lines += best.status
        } else {
            lines += "VFC: RR insuficientes para RMSSD/SDNN fiables " +
                "($totalRr RR en ${segments.size} segmento(s); se piden >=60 aceptados en un segmento)."
        }

        // Zonas + TRIMP con límites provisionales fijos.
        val timed = ts.indices.map { TimedHeartRate((ts[it] - ts.first()) / 1000.0, bpm[it].toDouble()) }
        val zones = HeartRateZones.timeInZones(timed, PROVISIONAL_ZONE_BOUNDS_BPM, maxGapSeconds = 5.0)
        val trimp = EdwardsTrimp.calculate(zones)
        lines += "Zonas provisionales (límites fijos 120/140/160/180 ppm, sin perfil): " +
            zones.joinToString(" · ") { z ->
                val upper = z.upperInclusiveBpm?.toInt()
                val range = when {
                    upper == null -> ">${z.lowerExclusiveBpm.toInt()}"
                    z.lowerExclusiveBpm == 0.0 -> "≤$upper"
                    else -> "${z.lowerExclusiveBpm.toInt() + 1}-$upper"
                }
                "Z${z.zoneNumber} ($range) ${fmt(z.seconds / 60.0)} min"
            }
        lines += "TRIMP Edwards: ${fmt(trimp.score)} (con las zonas provisionales de arriba; " +
            "recalcular cuando haya límites personales)."
        return lines.joinToString("\n")
    }

    private fun fmt(value: Double?): String =
        value?.let { "%.1f".format(Locale.US, it) } ?: "—"
}
