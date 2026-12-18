package com.athleteperformancelab.training

enum class SessionType(val code: String, val label: String) {
    RECOVERY("RECOVERY", "Rodaje regenerativo"),
    AEROBIC("AEROBIC", "Rodaje aeróbico"),
    EXTENSIVE("EXTENSIVE", "Rodaje extensivo"),
    PROGRESSIVE("PROGRESSIVE", "Rodaje progresivo"),
    THRESHOLD("THRESHOLD", "Umbral"),
    INTERVALS("INTERVALS", "Intervalos"),
    SHORT_REPS("SHORT_REPS", "Series cortas"),
    LONG_REPS("LONG_REPS", "Series largas"),
    HILLS("HILLS", "Cuestas"),
    TECHNIQUE("TECHNIQUE", "Técnica"),
    OBSTACLES("OBSTACLES", "Obstáculos"),
    WATER_JUMP("WATER_JUMP", "Pasos de ría"),
    STRENGTH("STRENGTH", "Fuerza"),
    GYM("GYM", "Gimnasio"),
    PLYOMETRICS("PLYOMETRICS", "Pliometría"),
    MOBILITY("MOBILITY", "Movilidad"),
    RACE("RACE", "Competición"),
    REST("REST", "Descanso")
}
