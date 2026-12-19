# Prueba física en Realme 14 Pro / Android 16

No se puede realizar esta prueba desde un entorno de desarrollo remoto. Ejecutarla con el APK generado por GitHub Actions.

## Preparación
1. Instalar APK debug.
2. Permitir Bluetooth Scan, Bluetooth Connect y notificaciones.
3. Activar Bluetooth.
4. En realme UI, permitir actividad en segundo plano y autoarranque si esos controles existen.
5. Excluir APL de optimización agresiva de batería si la opción está disponible.
6. Activar y humedecer electrodos de la XOSS.

## Pruebas
- Escaneo encuentra el sensor (se escanea sin filtro de UUID).
- Conectar y comenzar una sesión.
- Comprobar que la tarjeta de sesión muestra FC en vivo.
- Confirmar en base de datos que crecen las muestras.
- Verificar si el paquete BLE contiene RR; si no, no mostrar VFC.
- Mantener pantalla apagada 60 minutos.
- Cambiar de aplicaciones.
- Simular pérdida de banda y reconexión.
- Activar ahorro de batería y repetir.
- Reiniciar el teléfono tras finalizar y comprobar persistencia.

## Evidencias a registrar
- Modelo y versión realme UI exacta.
- Android build number.
- Nombre BLE anunciado por la banda.
- Si se reciben RR.
- Número de muestras recibidas.
- Duración de huecos.
- Número de reconexiones.
- Consumo de batería.
- Logcat filtrado por `BluetoothGatt`, `HeartRateService` y `Apl`.

No declarar continuidad 100% si hay muestras perdidas o cierre del proceso.
