package com.athleteperformancelab.recovery

/**
 * Índice de recuperación 0-100 (exploratorio, NO diagnóstico).
 * Combina desviaciones respecto a línea base personal:
 *  - HRV (LnRMSSD alto = buena recuperación)
 *  - RHR (bajo = buena)
 *  - Sueño (alto = buena)
 *  - Fatiga subjetiva (baja = buena)
 *
 * Cada componente se normaliza a [-1, +1] respecto a su línea base.
 * El índice final = 50 + 50 * mean(components).
 */
object RecoveryIndex {
    data class Inputs(
        val lnRmssdToday: Double?,
        val lnRmssdBaseline: Double?,
        val rhrToday: Double?,
        val rhrBaseline: Double?,
        val sleepQualityToday: Double?,
        val fatigueToday: Double?
    )

    data class Result(val index: Double?, val componentsUsed: List<String>)

    fun compute(i: Inputs): Result {
        val comps = mutableListOf<Double>()
        val used = mutableListOf<String>()

        if (i.lnRmssdToday != null && i.lnRmssdBaseline != null && i.lnRmssdBaseline > 0) {
            val dev = (i.lnRmssdToday - i.lnRmssdBaseline) / i.lnRmssdBaseline
            comps.add(dev.coerceIn(-1.0, 1.0))
            used.add("lnRmssd")
        }
        if (i.rhrToday != null && i.rhrBaseline != null && i.rhrBaseline > 0) {
            val dev = -(i.rhrToday - i.rhrBaseline) / i.rhrBaseline
            comps.add(dev.coerceIn(-1.0, 1.0))
            used.add("rhr")
        }
        if (i.sleepQualityToday != null) {
            // 1..10  -1..+1
            comps.add(((i.sleepQualityToday - 5.5) / 4.5).coerceIn(-1.0, 1.0))
            used.add("sleep")
        }
        if (i.fatigueToday != null) {
            comps.add((-(i.fatigueToday - 5.5) / 4.5).coerceIn(-1.0, 1.0))
            used.add("fatigue")
        }

        if (comps.isEmpty()) return Result(null, used)
        val mean = comps.average()
        val index = 50.0 + 50.0 * mean
        return Result(index, used)
    }
}
