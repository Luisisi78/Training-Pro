##  Archivo 19: `docs/architecture/decisions.md`

**Responsabilidad**: Registro de decisiones arquitectónicas (ADR).

```markdown
# Decisiones arquitectónicas

## ADR-001: Clean Architecture con MVVM en presentation

- **Decisión**: Separar en capas `data`, `domain`, `ui`, `devices`, `core`.
- **Razón**: Los algoritmos fisiológicos (VFC, carga, etc.) deben poder testearse sin Android. La lógica de dispositivos BLE/Huawei cambia con frecuencia y debe estar aislada.
- **Consecuencia**: Módulos ligeramente más verbosos, pero cada capa es testable de forma independiente.

## ADR-002: Sin inteligencia artificial

- **Decisión**: Prohibido integrar LLMs, servicios externos de IA o modelos generativos.
- **Razón**: Requisito del proyecto. Los informes se generan con plantillas y estadística determinista.
- **Consecuencia**: Los informes tienen formato fijo y trazabilidad completa; no hay texto libre generado.

## ADR-003: Room como única fuente de verdad local

- **Decisión**: Todo dato (medido o calculado) vive en Room. No hay estado en memoria que sobreviva a la app.
- **Razón**: Integridad de datos. El usuario debe poder exportar/reprocesar desde la base de datos.
- **Consecuencia**: Las pantallas observan `Flow<...>` desde Room, no desde ViewModels con estado propio.

## ADR-004: Datos originales inmutables

- **Decisión**: `hr_sample` y `rr_interval` son append-only. Los recálculos escriben en tablas derivadas.
- **Razón**: Un algoritmo mejorado no debe destruir datos previos; debe poder reprocesarse.

## ADR-005: FIT SDK oficial de Garmin

- **Decisión**: Usar el JAR oficial (developer.garmin.com) en `app/libs/`.
- **Razón**: Es la única librería oficial; otras alternativas no están validadas por Garmin.
