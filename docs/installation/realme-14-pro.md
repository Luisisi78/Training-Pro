# Instalación en Realme 14 Pro (Android 16)

## Requisitos
- APK debug (o release firmado)
- Permisos BLE
- Configuración de batería

## Pasos

1. Copia `app-debug.apk` al teléfono.
2. Instala (permitir orígenes desconocidos).
3. Abre la app. Acepta permisos Bluetooth y notificaciones.
4. Configura el comportamiento en segundo plano:
   - Configuración  Batería  Ahorro de energía  Gestión de consumo de
apps
   - Buscar "Athlete Performance Lab"
   - Permitir comportamiento en segundo plano
5. Opcional: Configuración  Notificaciones  Athlete Performance Lab  P
ermitir todo.
6. En la app: dispositivos → escanear → emparejar XOSS X2 Pro U.
7. Si `RR soportado` es `false`, la banda no transmite intervalos RR; VFC no está disponible desde esa fuente.

## Verificación
- La notificación persistente debe permanecer durante la monitorización.
- Los registros HR deben aparecer en la base de datos (`hr_sample`).
- Si la captura se interrumpe, la UI debe mostrar estado `Disconnected`.
