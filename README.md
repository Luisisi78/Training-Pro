# AthleteLab

Aplicación Android offline-first para importar, conservar y analizar entrenamientos de carrera. Proyecto Kotlin + Jetpack Compose + Room. No requiere cuenta, backend ni conexión para consultar el historial.

## Estado de esta entrega

Incluye:
- Importador local FIT y GPX mediante Android Storage Access Framework.
- Decodificador FIT basado en definiciones de mensajes y tipos base del protocolo.
- Lector GPX con extensiones de FC/cadencia cuando están presentes.
- Persistencia Room de resumen y puntos de track.
- Detección básica de duplicados y advertencias de calidad.
- Dashboard, historial y pantalla de indicadores.
- Exportación de resúmenes a CSV.
- Funciones analíticas iniciales y pruebas unitarias.
- GitHub Actions para pruebas y APK debug.

No incluye todavía sincronización Bluetooth directa con Huawei, Gadgetbridge ni API de Strava; tampoco HRV real sin RR/IBI, ni predicción individual calibrada. Esas funciones requieren datos y validación específicos.

## Requisitos

- Android Studio compatible con Android Gradle Plugin 8.13.2.
- JDK 17.
- Android SDK 36.
- Gradle Wrapper incluido.

## Compilar

En Android Studio: abrir la carpeta raíz, esperar la sincronización de Gradle y ejecutar `app`.

En Linux/macOS:

```bash
chmod +x gradlew
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

## Importar entrenamientos

En Inicio → Importar FIT / GPX. Selecciona archivos exportados desde XOSS, Huawei Health, Strava u otra fuente. La app copia los datos decodificados a su base SQLite privada. Los archivos originales no se modifican.

## Notas de integridad científica

- La ausencia de un campo se almacena como `null`, nunca como cero sintético.
- La FC media se calcula únicamente con muestras válidas de 30–240 bpm.
- La cadencia cero se excluye de promedios.
- Los timestamps con huecos o duplicados generan avisos.
- La distancia GPX se calcula por Haversine entre puntos GPS.
- La altitud GPX es la elevación reportada por el archivo; no se corrige automáticamente.
- HRV requiere intervalos RR/IBI. Una serie de FC en bpm no es HRV.
- VDOT es un índice de rendimiento, no una medición clínica de VO2max.
- TRIMP requiere FC media, reposo y máxima configuradas; la interfaz todavía no incluye el formulario de perfil para introducirlas.
- CTL/ATL/TSB son funciones del motor, pero la acumulación longitudinal por calendario se implementará en una siguiente iteración.

## Formatos

### FIT

Lee mensajes de actividad y campos estándar de record: timestamp, lat/lon, altitude, heart rate, cadence, distance, speed, power y temperature. Los mensajes developer fields se saltan de forma segura; aún no se decodifican sus definiciones semánticas.

### GPX

Lee trackpoints, elevación, tiempo y extensiones comunes `hr` y `cad`. El parser está preparado para GPX con namespace.

## Arquitectura

- `data/ActivityImporter.kt`: importación FIT/GPX.
- `data/Database.kt`: entidades Room, DAO y repositorio.
- `domain/Models.kt`: modelos normalizados.
- `analytics/TrainingAnalytics.kt`: fórmulas y validaciones.
- `MainActivity.kt`: UI Compose, selección de archivos y exportación CSV.

## Próximas fases

1. Pruebas de conformidad FIT con Garmin FIT SDK y fixtures públicos.
2. Decodificación de developer fields y HRV/RR cuando exista.
3. Editor de perfil: FC reposo/máxima, zonas, masa corporal y pruebas.
4. Sincronización multi-dispositivo por offset y correlación de señales.
5. Carga longitudinal, distribución de intensidad y reportes PDF.
6. Comparación de entrenamientos equivalentes y modelos de rendimiento calibrados.
7. Integraciones autorizadas con Gadgetbridge/Strava.

## Privacidad

No se envían datos a servidores. Room guarda los datos en el almacenamiento privado de la aplicación. Desinstalar la app puede eliminar la base local; exporta CSV y conserva los archivos originales como respaldo.

### Sincronización de fuentes

La primera versión agrupa importaciones que coinciden en una ventana temporal de ±120 s, distancia dentro de 3% y punto GPS inicial a menos de 150 m. En el detalle de sesión muestra una superposición de series de FC conservando cada fuente y sus timestamps. Es un emparejamiento heurístico inicial: el usuario debe revisar las fuentes sincronizadas antes de usar sus datos para conclusiones fisiológicas.

### Reportes y registro manual

Se pueden crear registros manuales con distancia, duración, FC media y RPE; exportar el historial resumido a CSV y generar un PDF local con las sesiones. El PDF actual es un resumen tabular, no el informe científico longitudinal completo descrito en el roadmap.
