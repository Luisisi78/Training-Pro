# Realme 14 Pro / Android 16

Permisos previstos:
- BLUETOOTH_SCAN
- BLUETOOTH_CONNECT
- FOREGROUND_SERVICE
- FOREGROUND_SERVICE_CONNECTED_DEVICE
- POST_NOTIFICATIONS

El escaneo y la conexión se inician desde la interfaz visible. La sesión utiliza un servicio en primer plano `connectedDevice` con notificación persistente. Para el uso prolongado, el usuario debe permitir la actividad en segundo plano y excluir la app de restricciones agresivas de batería si realme UI ofrece esa opción.

Los nombres y rutas de ajustes varían por versión de realme UI. No se fuerza ni modifica configuración privada del fabricante.

WorkManager se reserva para trabajos diferidos; no mantiene el flujo BLE segundo a segundo.
