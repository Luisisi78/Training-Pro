# Arquitectura

- `ui`: interfaz Compose.
- `ble`: escaneo GATT, suscripción a Heart Rate Measurement y decodificación de paquetes.
- `service`: captura en primer plano durante una sesión iniciada explícitamente.
- `data`: Room para sesiones y muestras.
- `importer`: selección de archivos FIT/CSV y validación básica.
- `domain`: modelos y lógica sin dependencia de Android.

## Captura BLE
El servicio estándar 0x180D y la característica 0x2A37 se utilizan según Bluetooth GATT. El byte de flags determina si FC es UINT8 o UINT16 y si existen valores RR al final del paquete. Los RR se representan originalmente en unidades de 1/1024 segundo; se guardan en milisegundos con precisión decimal.

## Tiempo
Se guarda epoch UTC y elapsedRealtimeNanos para separar hora civil de tiempo monotónico del dispositivo.

## Límites
La aplicación guarda las muestras recibidas; no interpola paquetes perdidos. Android no garantiza ejecución ininterrumpida si el fabricante termina el proceso.
