# Estado de esta entrega

Versión: 1.1.0 — UI StrataRun Lab ampliada

Cambios:
- UI Android rediseñada con la paleta y jerarquía visual del HTML de referencia.
- Dashboard con KPIs, PMC estimado y tendencia de distancia.
- Gestión del historial con búsqueda y eliminación.
- Eliminación individual o de toda una sesión multifuente vinculada.
- Análisis de sesión con mapa GPS, gráficas de FC, altitud, ritmo y cadencia.
- Zonas de FC y reconstrucción de parciales por kilómetro.
- Configuración local de FC máxima y FC de reposo.
- Exportación CSV/PDF conservada.
- Mapa basado en osmdroid/OpenStreetMap; teselas requieren internet.
- Room mantiene la versión de esquema 1; no se agregaron columnas ni se requiere migración.

Validación:
- Se revisaron estáticamente las modificaciones de Kotlin, Room, Gradle y Manifest.
- No se pudo ejecutar una compilación Android en el entorno de generación por ausencia de Android SDK/Gradle.
- GitHub Actions compila el proyecto y publica el APK debug.
