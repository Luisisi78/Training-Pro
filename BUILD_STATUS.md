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


## Versión 1.2.0 — gráficas táctiles
- Selección de muestras mediante toque y arrastre en las gráficas de FC, altitud, ritmo, velocidad y cadencia.
- Cursor vertical y marcador del punto seleccionado; lectura numérica contextual sobre la gráfica.
- La gráfica de FC muestra el valor de cada fuente sincronizada en el instante seleccionado.
- La sección Ritmo / velocidad incorpora velocidad derivada en km/h además de min/km.
- No se pudo ejecutar compilación Android en este entorno: no hay Gradle ni Android SDK instalados. La validación del ZIP no equivale a una compilación.
