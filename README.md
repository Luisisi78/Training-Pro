# StrataRun Lab — Android

Aplicación Android local para análisis de entrenamiento de carrera. La interfaz toma como referencia visual el HTML proporcionado por el usuario: fondo `#0b0f17`, paneles `#131926`, acento cian `#06b6d4`, verde `#10b981`, ámbar `#f59e0b` y tarjetas con bordes discretos.

## Funciones de esta versión

- Importación local de archivos FIT y GPX mediante Android Storage Access Framework.
- Persistencia en SQLite con Room: actividades y puntos de telemetría.
- Detección heurística de posibles fuentes de una misma sesión.
- Conservación de los registros de cada fuente por separado.
- Dashboard con volumen semanal, elevación, eficiencia y carga estimada.
- Historial con búsqueda.
- Eliminación de actividad, incluyendo elección entre eliminar una fuente o toda una sesión vinculada.
- Vista de sesión con mapa GPS, marcadores de inicio/fin, frecuencia cardíaca, altitud, ritmo, cadencia, zonas y parciales.
- Superposición de frecuencia cardíaca de fuentes vinculadas usando timestamps originales.
- Perfil de FC máxima y FC de reposo configurable.
- Registro manual de entrenamiento.
- Exportación de resumen CSV y reporte PDF.
- Compilación automatizada mediante GitHub Actions.

## Abrir y compilar

1. Descomprime el ZIP.
2. Abre la carpeta `StrataRunLab` en Android Studio.
3. Usa JDK 17.
4. Deja que Android Studio sincronice Gradle y descargue dependencias.
5. Ejecuta `app` en un dispositivo Android o emulador.

También puedes subir la carpeta completa a GitHub. El workflow `.github/workflows/android-build.yml` compila pruebas y APK debug, y publica `StrataRunLab-debug-apk` como artefacto.

## Mapas

Los puntos GPS y las actividades se guardan localmente. El mapa base utiliza teselas de OpenStreetMap a través de osmdroid y requiere conexión a internet para descargar teselas que aún no estén en caché. La ruta GPS se muestra con marcadores de inicio y fin.

Respeta la política de uso del proveedor de teselas. No se incluye un paquete cartográfico offline.

## Calidad de datos y límites científicos

- Los campos que no existan en el archivo permanecen como no disponibles.
- Los sensores vinculados no se promedian automáticamente.
- La gráfica multifuente de FC usa timestamps originales.
- La elevación positiva se toma del resumen importado; la gráfica muestra las muestras de altitud disponibles.
- El ritmo se deriva de velocidad o de distancia/tiempo cuando las muestras permiten calcularlo.
- Los parciales se reconstruyen con distancia acumulada o GPS; se omiten si la información no es suficiente.
- CTL/ATL/TSB usan TRIMP aproximado a partir de FC media, duración y parámetros configurados. Son estimaciones y no una medición de fatiga.
- HRV requiere intervalos RR/IBI válidos. No se infiere de la FC.
- VDOT es un índice de rendimiento; no equivale a VO₂max de laboratorio.
- El ACWR no se usa como predictor individual de lesiones.

## Importación y borrado

Cada archivo importado se guarda como una fuente. Cuando dos archivos parecen representar la misma sesión, pueden quedar vinculados. En ese caso, al eliminar se puede escoger:
- eliminar solo el archivo/fuente seleccionada; o
- eliminar toda la sesión vinculada.

La eliminación borra la actividad y sus puntos asociados de la base local. No existe papelera ni recuperación automática.

## Estructura

- `app/src/main/java/com/athletelab/data`: importación y persistencia.
- `app/src/main/java/com/athletelab/analytics`: modelos analíticos.
- `app/src/main/java/com/athletelab`: UI, pantallas, gráficos y mapa.
- `docs`: notas de arquitectura y metodología.

## Estado de validación

El código y la configuración de compilación se prepararon para Android Studio/GitHub Actions. En el entorno de generación no está instalado Android SDK ni Gradle, por lo que no se afirma que el APK haya sido compilado aquí. La compilación verificable se ejecuta en Android Studio o GitHub Actions.
