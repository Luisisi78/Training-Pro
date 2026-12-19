# Entrega 1.1.0 — resumen de cambios

| Área | Función |
|---|---|
| UI | Rediseño StrataRun Lab basado en el HTML de referencia |
| Dashboard | Volumen semanal, CTL/ATL/TSB estimados, ACWR descriptivo, desnivel, EF |
| Tendencias | PMC y distancia por sesión |
| Historial | Búsqueda, detalle y eliminación |
| Borrado | Eliminar solo una fuente o toda la sesión vinculada |
| Mapa | Ruta GPS con teselas OpenStreetMap y marcadores de inicio/fin |
| Telemetría | Gráficas de FC superpuesta, ritmo, altitud y cadencia |
| Fisiología | Zonas cardíacas configurables y evolución de FC |
| Parciales | Reconstrucción de splits por km cuando hay distancia/tiempo válidos |
| Exportación | CSV y PDF |
| Persistencia | Room/SQLite local |

El diseño no rellena huecos de datos ni genera muestras sintéticas. El mapa base necesita conexión a internet; los puntos GPS y el resto de la actividad permanecen en el almacenamiento local.
