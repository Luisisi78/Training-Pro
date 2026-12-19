# Huawei Health Kit REST bridge (personal deployment)

Este backend es una base de integración OAuth; no es una integración Huawei ya aprobada ni una garantía de que el reloj exponga todos los tipos de datos.

Huawei documenta Health Kit REST para aplicaciones móviles/servidor y requiere registro de desarrollador, habilitar Health Kit, solicitar scopes y aprobación. Para teléfonos no Huawei, la modalidad SDK cliente no es compatible según la documentación general; REST/cloud es la vía a evaluar.

## Requisitos antes de conectar
1. Crear/verificar cuenta Huawei Developer.
2. Crear un server app en Huawei ID Service.
3. Habilitar Huawei Health Kit.
4. Solicitar scopes de lectura necesarios (actividad, frecuencia cardíaca, sueño, etc., según disponibilidad y aprobación).
5. Configurar el redirect URI exacto en la consola.
6. Publicar este backend detrás de HTTPS.
7. Configurar variables de `.env.example` como secretos del servidor, nunca dentro del APK.
8. Autorizar también que Huawei Health comparta los datos con Health Kit, si el flujo lo solicita.

## Ejecutar
Node.js 20+:
```bash
cp .env.example .env
# completar secretos y scopes autorizados
node --env-file=.env server.js
```

`GET /oauth/start` inicia OAuth. `GET /oauth/callback` intercambia el authorization code. Los tokens se cifran con AES-256-GCM en disco. `APP_API_KEY` protege endpoints privados. En producción, poner detrás de un proxy HTTPS, firewall, rate limit y autenticación de usuario; no exponer directamente en Internet.

## Endpoints
- `GET /healthz`
- `GET /oauth/start`
- `GET /api/huawei/status` (requiere `X-APL-API-Key`)
- `GET /api/huawei/activities?startTime=...&endTime=...` (requiere API key; máximo 31 días; incluye detalles HR/velocidad/cadencia cuando estén disponibles y autorizados)\n- `GET /api/huawei/resources?resourcePath=dataCollectors` (requiere API key)
- `POST /api/huawei/disconnect` (requiere API key)

El endpoint `resources` es un proxy REST de bajo nivel. La consulta de entrenamientos utiliza `GET /healthkit/v2/activityRecords` con `startTime` y `endTime` en milisegundos y un máximo de 31 días por consulta. Las series de muestras se consultan mediante los recursos `dataCollectors`/`sampleSets` con los identificadores de colector y dataset que Huawei entregue. El scope de lectura de actividad es `https://www.huawei.com/healthkit/activity.read`; los scopes aprobados determinan los tipos de datos visibles. La respuesta incluye el encabezado `x-health-app-privacy` como `huaweiHealthAppPrivacy` para detectar si Huawei Health ha autorizado compartir los datos.

No guardar tokens en el cliente Android. No versionar `.env`, tokens ni claves.
