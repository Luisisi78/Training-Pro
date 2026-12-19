# Decodificación FIT

Se utiliza el SDK oficial Garmin FIT Java `com.garmin:fit:21.218.0`, publicado en Maven Central.

El importador:
- Decodifica mensajes FIT con `Decode` y `MesgListener`.
- Conserva todos los mensajes estándar que el SDK expone.
- Conserva campos estándar y campos de desarrollador expuestos por el SDK.
- Guarda nombre, número de mensaje, nombre de campo, unidades, valores escalados por el perfil y máscara de validez.
- Convierte timestamp de Record a ISO-8601 cuando el campo puede interpretarse como timestamp FIT.
- Conserva el archivo original en almacenamiento privado.
- Guarda el contenido decodificado como JSON en Room.
- Resume cantidad de records/laps/sessions, FC, distancia, velocidad, cadencia y RR disponibles.
- Lee intervalos del mensaje FIT `hrv.time` cuando están presentes y los pasa al motor HRV.

El SDK aplica escala/offset a través de `Field.getValue()`. La unidad se conserva mediante `Field.getUnits()`. La interpretación de cada campo, los campos de desarrollador y los mensajes poco comunes debe seguir el FIT Profile. No se deben asumir unidades SI solo por el nombre.

El archivo de prueba personal no se incluye en el repositorio para no publicar datos biométricos.
