# Motor fisiológico determinista

## VFC
- RR en ms conservados como señal de origen.
- Filtro implementado: descarta RR fuera de 300–2000 ms y RR con desviación superior al 20% de la mediana local en ventana de hasta 5 latidos.
- RMSSD = raíz de la media de las diferencias sucesivas al cuadrado.
- LnRMSSD = ln(RMSSD).
- SDNN = desviación estándar muestral de RR.
- pNN50 = porcentaje de diferencias RR sucesivas absolutas mayores a 50 ms.
- SD1 = RMSSD / √2; SD2 = √(2·SDNN² − 0.5·RMSSD²), como descriptores Poincaré.
- HR media derivada = 60000 / RR medio.
- El resultado informa muestras aceptadas/rechazadas y porcentaje descartado.

Limitaciones: este filtro es una criba conservadora, no un detector médico validado de ectópicos. La VFC debe calcularse preferentemente en protocolo de reposo estandarizado, con segmentos adecuados (habitualmente 5 min para análisis comparable). RR durante ejercicio no se interpreta como estado de recuperación.

## Carga
- sRPE = duración en minutos × RPE (0–10).
- Edwards TRIMP = suma de minutos en cada una de cinco zonas × peso de zona (1–5).
- EWMA: alpha = 2/(N+1); se implementan ventanas 7 y 28 días.
- Monotonía semanal = media de cargas diarias / desviación estándar de cargas diarias.
- Strain = carga total semanal × monotonía.
- AC ratio = EWMA aguda / EWMA crónica.

Son indicadores descriptivos de carga, no predictores individuales deterministas de lesión ni prescripciones.

## Recuperación cardíaca
HRR60 = FC pico - FC medida a los 60 s posteriores al pico, aceptando muestra dentro de ±5 s. El resultado depende del protocolo, postura y condiciones.

## Pendiente de validación
- Deriva cardíaca requiere HR y velocidad/ritmo sincronizados durante un esfuerzo estable.
- Zonas requieren umbrales personales medidos.
- No se extrapola VFC desde BPM.
- No se rellenan huecos de señal.
