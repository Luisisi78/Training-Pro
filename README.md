# Athlete Performance Lab 0.3.0

Aplicación Android nativa sin IA para monitorización BLE de frecuencia cardíaca, importación FIT, registro local y sincronización de actividades Huawei Health Kit mediante un puente REST privado.

## Bluetooth Protocol Analyzer (0.3.0)

The app now includes a BLE diagnostic screen for nearby advertisements and GATT exploration performed by ATHLETE PERFORMANCE LAB itself. It can enumerate accessible services/characteristics, read characteristics marked READ, subscribe to permitted notifications/indications, log events and export CSV. It is not a system-wide Bluetooth interceptor and cannot inspect Huawei Health's private connection from an ordinary Android app. See [`docs/BLUETOOTH_ANALYZER.md`](docs/BLUETOOTH_ANALYZER.md) for the test procedure and HCI snoop limitations.

## Qué incluye esta entrega

### Android
- Kotlin + Jetpack Compose.
- Android 16 / API 36, minSdk 26.
- Bluetooth LE scan sin filtro de advertisement para no descartar sensores que no anuncien el UUID.
- Conexión GATT al servicio Heart Rate estándar (0x180D) y característica 0x2A37.
- Decodificación de BPM y RR incluidos en el paquete BLE.
- Foreground Service `connectedDevice` durante sesiones iniciadas desde la app.
- Reconexión con backoff mientras la sesión permanece activa.
- Persistencia Room de sesiones y muestras FC/RR.
- Visualización de última muestra recibida.
- Importación FIT con el SDK oficial Garmin FIT Java 21.218.0.
- Conservación del archivo original en almacenamiento privado y del mensaje/campo decodificado en Room como JSON, incluidos campos de desarrollador que el SDK expone.
- Resumen de records, laps, sesiones, FC, distancia, velocidad, cadencia y RR FIT cuando esos campos existan.
- Cálculos deterministas: RMSSD, LnRMSSD, SDNN, pNN50, SD1/SD2, Edwards TRIMP, sRPE, EWMA 7/28, monotonía, strain, HRR60, tiempo en zonas y desacoplamiento aeróbico.
- Configuración del puente Huawei cifrada con Android Keystore.
- Sin IA, LLM, chatbot ni envío a servicios generativos.

## Estado real / límites

**XOSS:** la implementación BLE utiliza el perfil estándar. No se ha probado físicamente en tu unidad XOSS X2 Pro U. RR solo se guarda si el sensor realmente lo transmite. La reconexión no puede impedir que Android/realme mate el proceso o que el sensor pierda señal.

**FIT:** se utiliza el SDK oficial Garmin y se decodifican los mensajes/campos estándar y de desarrollador que el SDK expone. Los campos conservan nombre, unidad, validez y valores según el perfil FIT. No todos los archivos contienen GPS, ritmo, RR, potencia, dinámica o VFC. Las métricas calculadas dependen de esos campos. No se ha ejecutado el decoder en este entorno contra el FIT personal del usuario ni se ha verificado el APK mediante Android SDK.

**Huawei:** la aplicación ahora tiene un cliente para el puente REST y una pantalla para configurar URL HTTPS y API key. El backend inicia OAuth, guarda tokens cifrados y consulta `activityRecords` de hasta 31 días. Esto requiere cuenta Huawei Developer, server app, Health Kit habilitado, scopes solicitados/aprobados, consentimiento de Huawei Health, HTTPS público y credenciales. No están incluidas. La sincronización de esta entrega importa respuestas de registros de actividad como JSON bruto; todavía no normaliza todas las muestras de FC/sueño/VFC a las tablas fisiológicas. Huawei Health Kit REST es la vía para evaluar en teléfono no Huawei; el SDK cliente de Health Kit no admite teléfonos no Huawei según la documentación general.

**Algoritmos:** se incluyen cálculos deterministas con requisitos y limitaciones documentados. El filtro RR implementado es una criba conservadora, no un detector médico de ectópicos. HRV durante ejercicio no se interpreta como recuperación. Deriva cardíaca exige HR y velocidad sincronizados y esfuerzo estable. Monotonía/strain/AC ratio son descriptivos, no predictores de lesión.

**Prueba física:** no se puede certificar desde este entorno el funcionamiento en el Realme 14 Pro. Debes instalar el APK generado por GitHub Actions y ejecutar `docs/REALME_VALIDATION.md`.

## Requisitos y compilación
- JDK 17.
- Android SDK Platform 36.
- Android Build Tools 36.0.0.
- Gradle 8.11.1.
- Android Gradle Plugin 8.10.1.
- Dependencia oficial `com.garmin:fit:21.218.0`.

El workflow instala Android SDK 36, ejecuta `testDebugUnitTest`, `assembleDebug` y publica el APK como artifact.

## Subir a GitHub
1. Descomprime el ZIP.
2. Crea un repositorio vacío.
3. Sube el contenido de `athlete-performance-lab/` a la raíz.
4. Abre **Actions** y ejecuta `Android CI`.
5. Descarga el artifact `athlete-performance-lab-debug`.

## Huawei bridge
Consulta `huawei-backend/README.md`. No pongas secretos en el repositorio. El archivo `.env` debe permanecer fuera de Git.

## Privacidad
Los registros FIT, mensajes decodificados y muestras BLE se guardan localmente. La sincronización Huawei solo ocurre al pulsar el botón y requiere tu backend configurado. No hay backend del desarrollador ni telemetría.

## Dependencias y licencias
El Garmin FIT SDK se obtiene desde Maven Central y está sujeto al FIT Protocol License Agreement de Garmin. Consulta `https://github.com/garmin/fit-java-sdk/blob/main/LICENSE.txt`.
