package com.athleteperformancelab.physiology

/**
 * Métricas de correr derivadas de datos que la app sí puede obtener sin el
 * protocolo cifrado de Huawei: distancia (GPS del teléfono o Health Connect),
 * tiempo y pasos (cadencia/pasos). Nada se inventa: sin pasos no hay zancada.
 */
data class RunningMetrics(
    val paceSecondsPerKm: Double,
    val speedKmh: Double,
    /** Distancia media por paso, solo si se conocen los pasos. */
    val strideLengthMeters: Double?,
    val cadenceStepsPerMinute: Double?
) {
    fun paceText(): String {
        val total = paceSecondsPerKm.toInt()
        return "%d:%02d min/km".format(total / 60, total % 60)
    }
}

object RunningMetricsCalculator {
    fun calculate(distanceMeters: Double, durationSeconds: Double, steps: Long? = null): RunningMetrics? {
        if (distanceMeters <= 0 || durationSeconds <= 0) return null
        val pace = durationSeconds / (distanceMeters / 1000.0)
        val speed = (distanceMeters / durationSeconds) * 3.6
        val stride = steps?.takeIf { it > 0 }?.let { distanceMeters / it }
        val cadence = steps?.takeIf { it > 0 }?.let { it / (durationSeconds / 60.0) }
        return RunningMetrics(pace, speed, stride, cadence)
    }
}
