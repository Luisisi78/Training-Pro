# Borrado y sesiones multifuente

La tabla `activities` almacena cada archivo/fuente y `trackpoints` sus muestras. Las fuentes que se consideran parte de una misma sesión comparten `sessionGroupId`.

El borrado siempre elimina primero los puntos de telemetría y después la actividad para evitar registros huérfanos:
- `deleteActivity(id, false)`: elimina solo la fuente seleccionada.
- `deleteActivity(id, true)`: si pertenece a un grupo, elimina todas las fuentes del grupo; si no, elimina solo esa actividad.

La UI pide confirmación antes de ejecutar el borrado.
