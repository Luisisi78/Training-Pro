# Fórmulas de referencia

## VFC
- RMSSD = sqrt( mean( (RR_{i+1} - RR_i)^2 ) )
- SDNN = std(RR)
- LnRMSSD = ln(RMSSD)
- Artefacto: |RR_i - RR_{i-1}| / RR_{i-1} > 0.20
- Válido: ≥30 RR, artefactos ≤5%

## Carga
- sRPE = RPE × duración_min
- EWMA: λ = 2 / (N + 1); N=7 agudo, N=28 crónico
- Monotonía = mean(7d) / std(7d)
- Strain = suma_semanal × monotonía

## FC
- Zonas: %FCmax desde 50% (Z1) a ≥90% (Z5)
- Deriva cardíaca = (HR_seg2 - HR_seg1) / HR_seg1 × 100
- Recuperación 60s = HR_pico - HR_a_60s

## 3000m SC
- Consistencia = std(paces) / mean(paces) × 100
- Pérdida de ritmo = (pace_last - pace_first) / pace_first × 100
- Deriva HR en reps = (HR_last - HR_first) / HR_first × 100
