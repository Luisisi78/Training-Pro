# Modelos científicos y limitaciones

## Métricas directas

Distancia, duración, FC, cadencia, velocidad, altitud y potencia se conservan únicamente cuando están presentes y pasan controles básicos de rango.

## sRPE

`session_load = duration_minutes * session_RPE`.

RPE debe registrarse manualmente en escala 0–10. No se infiere a partir de la FC.

## TRIMP

Implementación inicial de aproximación basada en reserva cardíaca:

`TRIMP = duration_min * HRR * 0.64 * exp(1.92 * HRR)`

`HRR = (HRavg - HRrest) / (HRmax - HRrest)`

Esta variante no sustituye una calibración individual ni distingue perfiles fisiológicos. Requiere FC reposo y máxima válidas.

## CTL / ATL / TSB

Suavizados exponenciales con constantes de 42 y 7 días:

`CTL_t = CTL_(t-1) + (load_t - CTL_(t-1))/42`

`ATL_t = ATL_(t-1) + (load_t - ATL_(t-1))/7`

`TSB = CTL - ATL`

No son diagnósticos de fatiga ni predictores deterministas de lesión.

## VDOT y Riegel

VDOT se calcula como índice de rendimiento a partir de tiempo y distancia de una prueba. Riegel extrapola tiempo entre distancias usando un exponente configurable (1.06 por defecto). Ambos requieren una competición o prueba válida; no deben alimentarse con un entrenamiento irregular sin anotarlo.

## HRV

RMSSD/SDNN requieren intervalos RR/IBI (idealmente series de reposo con protocolo consistente). FC en bpm no permite reconstruir con rigor la HRV.

## VO2max y umbrales

La aplicación no presenta VO2max clínico, LT1 o LT2 como medidos. Una estimación de campo debe etiquetarse como estimación, mostrar método, fecha, contexto y rango de incertidumbre. La validación ideal requiere prueba de laboratorio o protocolo de campo bien controlado.
