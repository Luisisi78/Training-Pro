package com.athleteperformancelab.physiology

data class HrPoint(val elapsedSeconds: Double, val bpm: Double)
data class RecoveryResult(val peakBpm: Double, val bpmAt60s: Double?, val hrr60Bpm: Double?, val status: String)

object CardiacRecovery {
    /** HRR60 = peak HR minus HR measured 60 seconds after the recorded peak. */
    fun calculate(points: List<HrPoint>): RecoveryResult? {
        val valid = points.filter { it.elapsedSeconds >= 0 && it.bpm in 30.0..240.0 }.sortedBy { it.elapsedSeconds }
        if (valid.size < 2) return null
        val peak = valid.maxBy { it.bpm }
        val target = peak.elapsedSeconds + 60.0
        val nearest = valid.minByOrNull { kotlin.math.abs(it.elapsedSeconds - target) }
        val at60 = nearest?.takeIf { kotlin.math.abs(it.elapsedSeconds - target) <= 5.0 }?.bpm
        val hrr = at60?.let { peak.bpm - it }
        return RecoveryResult(
            peak.bpm, at60, hrr,
            if (hrr == null) "No existe una muestra suficientemente cercana a los 60 segundos." else
                "Resultado descriptivo; interpretar según postura, protocolo, temperatura y contexto."
        )
    }
}
