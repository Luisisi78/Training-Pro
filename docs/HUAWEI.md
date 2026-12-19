# Huawei Watch Fit original: sincronización por Huawei Health Kit REST

No se intenta una conexión BLE directa con el reloj. La aplicación sincroniza datos que el Watch Fit haya sincronizado previamente con Huawei Health.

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
