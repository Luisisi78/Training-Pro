# Huawei Watch Fit original: BLE local directo y Huawei Health Kit REST

Hay dos rutas: (1) cliente BLE local directo al reloj (FE86/FE01/FE02, ver
«Cliente BLE local» al final), que autentica contra el reloj y descarga
fitness/entrenamientos sin pasar por Huawei Health; y (2) el puente Huawei
Health Kit REST descrito a continuación, que sincroniza datos que el Watch
Fit haya sincronizado previamente con Huawei Health.

## Arquitectura
1. Watch Fit original sincroniza con Huawei Health.
2. El usuario autoriza la aplicación de APL en Huawei Health/Health Kit.
3. Un puente privado Node.js ejecuta OAuth 2.0 como server app y guarda tokens cifrados.
4. Android se conecta al puente HTTPS usando una API key guardada con Android Keystore.
5. El puente consulta Health Kit REST `GET /healthkit/v2/activityRecords`.
6. APL guarda la respuesta JSON y metadatos localmente.

Huawei documenta REST para aplicaciones móviles y servidor. La restricción de teléfonos no Huawei aplica al Health SDK cliente; por eso se eligió REST mediante servidor para el Realme.

## Alcance implementado
- OAuth authorization-code en el backend.
- Refresh token.
- Cifrado AES-256-GCM de tokens en reposo.
- Consulta de actividad de hasta 31 días por llamada.
- Detalles solicitados por defecto: frecuencia cardíaca durante ejercicio, velocidad y cadencia de pasos cuando Huawei los tenga y el scope los permita.
- Propagación del estado `x-health-app-privacy`.
- Configuración Android de URL y API key.
- Sincronización de últimos 30 días y persistencia local de respuesta JSON.

## Pendiente para que funcione con tu cuenta
- Crear Huawei Developer ID.
- Crear server app y registrar redirect URI exacto.
- Habilitar Health Kit.
- Solicitar y obtener aprobación de `https://www.huawei.com/healthkit/activity.read`.
- Solicitar `https://www.huawei.com/healthkit/location.read` si se requieren tracks GPS.
- Autorizar compartir datos desde Huawei Health cuando el flujo lo solicite.
- Desplegar el backend en un dominio HTTPS.
- Introducir URL y APP_API_KEY en la aplicación.

Las credenciales y aprobaciones no pueden fabricarse desde el código ni se incluyen en el ZIP.

## Limitaciones
La sincronización actual guarda el JSON de ActivityRecord y sus detalles; todavía no normaliza todas las muestras individuales en las tablas de sesiones/FC de APL. El sueño y las métricas diarias fuera del entrenamiento aún no se sincronizan. El resultado depende de los datos disponibles en Huawei Health, permisos, región y scopes aprobados.

## BLE directo (FE86/FE02): qué se escuchó y qué se puede interpretar

Sniffing 2026-12-18 del Huawei Watch Fit (6 servicios, 6 suscribibles, 19 legibles;
sin servicio estándar de FC 0x180D: el pulso no sale en claro por GATT estándar).
50 notificaciones FE02, todas tramas LPv2 válidas:

`5A | longitud u16 BE | slice | [flag] | serviceId | commandId | TLV | CRC16-XMODEM`

- Longitud = slice + flag (si hay slice) + payload; total = longitud + 5.
  CRC16-XMODEM correcto en las 50 tramas.
- slice 0 = completa; 1 = primera parte, 2 = intermedia, 3 = última (byte flag
  extra; solo la primera lleva service/cmd). La app reensambla 1→2→3.
- TLV: tag 1 byte + longitud varint (grupos de 7 bits BE) + valor; hay
  contenedores anidados (tags >= 0x80).
- Cifrado: `7C 01 01` marca payload cifrado, `7D` = IV de 16 bytes,
  `7E` = texto cifrado (16/32/48/144/176 bytes, múltiplos de 16). Sin la clave
  de sesión negociada en la autenticación, ese contenido NO es interpretable.

Servicios observados: `0x25` MusicControl en claro (p. ej. `25/03` TLV `01=100`,
`25/02` estado `7F 00 01 86 A0`), `0x0A` descarga de archivos en claro
(`0A/01`: `66_gps.bin;66_pdr.bin`, efemérides GPS/PDR; `0A/02`: versión 1.0.0,
220, 2220, 10000; `0A/03`: ceros) y cifrados `0x17` Workout (`17/07`, `17/08`,
`17/0A`, `17/15`), `0x07` FitnessData (`07/03` en slices, 176 B cifrados;
`07/0F`, `07/17`, `07/1D`, `07/22`), `0x01` DeviceConfig (`01/38`), `0x0F`,
`0x16` y `0x18`. Es decir: justo pulso/GPS/zancada/ritmo viajan dentro de los
bloques 7E cifrados de Workout/FitnessData.

La app decodifica cabecera, longitud, slice, CRC, servicio/comando y TLVs en
claro (enteros BE, strings, anidados) y marca 7D/7E como no interpretables sin
clave. No se inventa ningún dato de salud.

### Rutas reales para datos de correr

A) **Protocolo Huawei completo tipo Gadgetbridge**: implementar autenticación
(HiChain/bonding), negociar clave de sesión, pedir Workout/FitnessData y
descifrar 7E con el IV 7D. Gadgetbridge soporta el Watch Fit y sincroniza FC
de workout, velocidad, cadencia, longitud de zancada, tiempo de contacto y
track GPS. Riesgos: emparejar con otra app puede romper la conexión con Huawei
Health; para convivir sin reinicio hace falta el ID de cuenta Huawei (17
dígitos) según la guía de Gadgetbridge, y si no, reinicio de fábrica del reloj.
Es un proyecto grande (autenticación + parsers de workout), no un parche.

B) **Importar lo ya sincronizado**: Huawei Health → Health Connect/exportación,
o el puente Health Kit REST descrito arriba. Health Connect (Android 14+
integrado, antes app) guarda ExerciseSessionRecord + ruta GPS, HeartRateRecord,
DistanceRecord, SpeedRecord y StepsCadenceRecord; no hay registro propio de
longitud de zancada: se deriva distancia/pasos. Preparado en la app: botón de
comprobación de disponibilidad sin dependencia y calculadora ritmo/zancada.
Pendiente para leer: dependencia `androidx.health.connect:connect-client`,
permisos `android.permission.health.READ_EXERCISE`, `READ_EXERCISE_ROUTE`,
`READ_HEART_RATE`, `READ_DISTANCE`, `READ_SPEED`, `READ_STEPS_CADENCE` en el
manifiesto, flujo de permisos Health Connect y lectura correlacionada por
ventana de tiempo de la sesión. Depende de que Huawei Health escriba en Health
Connect en este teléfono; verificarlo antes de invertir en la lectura.

C) **Sin el reloj**: banda XOSS X2 Pro U (FC/RR estándar 0x2A37, ya funciona)
+ GPS del teléfono para distancia/ritmo; zancada = distancia/pasos si se
cuentan pasos (sensor de pasos del teléfono o cadencia). La calculadora de la
sección "Datos de correr del Huawei Watch Fit" hace ritmo, velocidad, zancada
y cadencia desde distancia/tiempo/pasos, sin inventar pasos si faltan.

## Captura profunda byte por byte (sniffing)

Autorizado por Lis el 2026-12-18 para mejorar el sistema con más datos del
Watch Fit. El sniffing del Centro de dispositivos ahora registra:

- **Inventario GATT completo** al descubrir servicios: servicios (primario/
  secundario, incluidos), características con propiedades y permisos,
  descriptores con permisos; después lee valores iniciales de características
  legibles y de descriptores (incluido CCCD tras suscribir).
- **Cada paquete** (notificación, lectura, escritura TX de esta app, lectura
  de descriptor, anuncio): timestamp epoch ms, dirección RX/TX, UUID de
  servicio/característica, longitud, hex byte por byte con offsets
  (`00:5A 01:00 ...`), volcado 16 B/línea con columna ASCII, **diff contra el
  paquete anterior del mismo comando** (bytes que cambian, p. ej. `[8] 64->01`)
  y decodificación Huawei LPv2/TLV/CRC con reensamblado de slices (el paquete
  reensamblado también se vuelca byte por byte).
- **Anuncios BLE** del dispositivo durante la sesión: RSSI, TX power, PHY,
  conectable, nombre y estructuras AD parseadas (manufacturer data con
  companyId, service data, UUIDs) con el registro crudo completo. Anuncios
  idénticos se registran 1 cada 2 s y los omitidos se cuentan en el resumen.
- **Sesión larga en archivo**: `files/sniffing/sniff-<fecha>-<MAC>.txt`
  (profundo) y `.jsonl` (un JSON por evento), append con flush por evento, sin
  el límite de 1000 eventos de la vista. Exportables desde la UI en ambos
  formatos. Contadores paquetes/bytes por comando visibles en pantalla y en
  el evento `resumen` al detener. MTU 517 solicitado, RSSI de conexión cada
  5 s y parámetros de conexión registrados.
- Mantén la app abierta: no hay servicio en primer plano para el sniffing, si
  Android mata el proceso la sesión se corta (lo ya escrito en archivo queda).

### Límite (no negociable por código)

Esto captura mejor lo que la conexión GATT de esta app y su escáner ya
reciben. **No** intercepta el tráfico de Huawei Health ni de otras apps
(Android las aísla; cada app tiene su conexión) y **no** rompe cifrado: los
bloques `7E` (Workout `0x17`, FitnessData `0x07`, etc.) sin la clave de sesión
de una autenticación completa siguen no interpretables. El diff byte por byte
sí permite ver qué offsets cambian entre paquetes del mismo comando en claro
y confirmar que los cifrados cambian por completo (IV distinto cada vez).

## Cliente BLE local (clean-room, implementado)

Implementación propia en Kotlin a partir de hechos de protocolo; no contiene
código de Gadgetbridge (AGPL) porque este repo es MIT. Archivos:
`ble/HuaweiProtocol.kt` (TLV/trama con troceo, cripto, parsers
Fitness/Workout/GPS, puro JVM testeado), `ble/HuaweiClient.kt` (conexión GATT
propia, suscripción FE02 antes de escribir FE01, una operación cada vez,
request/response por svc/cmd con timeout) y `ui/HuaweiClientSection.kt`
(sección en el Centro de dispositivos, junto al sniffer).

Flujo: LinkParams 01/01 → SecurityNegotiation 01/33 si deviceSupportType es
1..4 → según authType: HiChain completo 01/28 (op1 auth solo en primera
conexión con PinCode 01/2C y confirmación en el reloj, timeout 30 s; op2 bind
siempre), HiChainLite o ruta normal (Auth 01/13 + BondParams 01/0F + Bond
01/0E). Tras autenticar, los paquetes van cifrados (7C/7D/7E, AES-GCM o
AES-CBC según encryptMethod/tipo) y se descarga: Fitness totales 07/03,
muestras fitness de 7 días (07/0A + 07/0B) y entrenamientos de 30 días
(17/15 capacidad, 17/07 lista, 17/08 totales, 17/0A muestras con
FC/velocidad/cadencia/zancada/contacto/SpO2, 17/0C ritmo), con tope de 20
entrenamientos. El resumen se muestra en pantalla y se guarda en
SharedPreferences y en `files/huawei/last-summary.txt`. Las identidades
(authkey, fakeAndroidId, fakeMac, primera conexión) se persisten por MAC en
SharedPreferences; la clave de sesión solo vive en memoria. Sin bonding BLE.

### Pasos exactos para Lis

1. Primero sincroniza el reloj con Huawei Health y comprueba que tus
   entrenamientos están en Health. No desvincules el reloj de Health sin
   sincronizar antes: perderías lo que aún no haya subido.
2. En APL, Centro de dispositivos: detén el sniffing si está activo (una sola
   conexión GATT por dispositivo) y cierra Huawei Health si retiene la
   conexión con el reloj.
3. En «Huawei Watch Fit por BLE local» pulsa Actualizar (concede permisos
   Bluetooth si los pide) y localiza el reloj en la lista de
   conectados/emparejados.
4. Opcional: introduce tu ID de cuenta Huawei si lo conoces; puede ayudar a
   que esta app conviva con Huawei Health. Se envía solo tras autenticar
   (1A/01 y 1A/05) y no bloquea la sincronización si falla.
5. Primera vez: no marques «Primera conexión / re-emparejar» (la primera
   conexión ya se detecta sola). Pulsa «Conectar y sincronizar», mantén el
   reloj cerca con la pantalla despierta y, si el reloj pide confirmar el
   emparejamiento, acepta en su pantalla (hay 30 s).
6. Revisa el log en vivo y el resumen: totales fitness, FC de muestras de
   7 días y entrenamientos de 30 días con FC/cadencia/zancada/contacto/ritmo.
7. Sincronizaciones siguientes: mismo botón, sin marcar re-emparejar.
8. Si la autenticación es rechazada: no desvincules sin sincronizar Health;
   prueba con el ID de cuenta Huawei; como último recurso marca
   re-emparejar sabiendo que puede romper el vínculo con Health y que quizá
   haya que volver a vincular el reloj en Health después.

### Riesgos y límites honestos

- Emparejar el reloj con otra app puede romper la conexión con Huawei
  Health; por eso el paso 1. El ID de cuenta puede mitigarlo, no garantiza.
- El cliente está implementado desde la spec de protocolo y tests con datos
  sintéticos; aún no está verificado contra el reloj real. Si una respuesta
  no parsea o el auth rechaza, el log muestra svc/cmd y tags para diagnosticar
  sin inventar datos.
- GPS: el parser del .bin de workout ya está implementado y testeado, pero la
  descarga del archivo desde el reloj es fase siguiente; esta sincronización
  no trae track GPS.
- FC en vivo por BLE no garantizada: no hay servicio estándar 0x180D; los
  datos son las muestras guardadas en el reloj (fitness por minuto y muestras
  de workout).
- La FC en vivo y los RR siguen viniendo de la banda XOSS; al finalizar una
  sesión XOSS la app ahora calcula VFC (segmentando huecos >5 s), tiempo en
  zonas y TRIMP de Edwards con límites provisionales fijos 120/140/160/180 ppm
  declarados en pantalla (sin inventar edad ni FC máxima), y guarda el resumen.
