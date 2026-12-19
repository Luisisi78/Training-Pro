# Validación inicial de archivos aportados

Análisis de los tres archivos recibidos. Se conservaron las diferencias entre muestras nativas y trackpoints GPX; no se asumió que una muestra repetida fuera una medición nueva.

## 20260312154311.fit

- Cabecera FIT válida.
- File ID contiene el nombre de producto `XOSS_X2P_X2PRO`.
- 1,080 mensajes `record`.
- Timestamps desde 2026-03-12 21:43:12 UTC hasta 22:01:11 UTC; 17:59 entre primera y última muestra. El mensaje FIT de sesión reporta 18:00 de duración total, que se utiliza como duración de actividad.
- 1,080 muestras de FC: mínimo 109, máximo 202, media aritmética 155.29 bpm.
- Campo cadence presente, pero todas las muestras son 0: no es cadencia utilizable.
- No se encontraron coordenadas GPS en los mensajes record.
- Mensajes session/activity describen aproximadamente 1,080 segundos.

## Course_en_extérieur.fit

- Cabecera FIT válida, 256 mensajes `record`.
- 201 registros con coordenadas GPS.
- 40 registros con FC: mínimo 135, máximo 191, media aritmética 177.125 bpm.
- 40 registros con cadencia; un cero no se considera cadencia válida.
- Marcas temporales de GPS desde 2026-12-17 14:50:22 UTC hasta 14:56:35 UTC.
- Distancia Haversine calculada desde GPS: aproximadamente 1,132.49 m.
- El campo de altitud se decodifica como valor constante cercano a -1 m y no representa la elevación real del recorrido; debe tratarse como no fiable.
- Hay mensajes record con timestamp repetido, por lo que el análisis temporal debe usar el tiempo y el canal de cada muestra, no asumir un registro uniforme por mensaje.

## Course_en_extérieur.gpx

- 217 trackpoints.
- Primer timestamp: 2026-12-17 14:50:21 UTC.
- Último timestamp: 2026-12-17 14:56:35 UTC.
- Duración representada: 374 segundos.
- Distancia geodésica aproximada: 1,132.47 m.
- Extensiones de FC/cadencia presentes en los 217 trackpoints.
- FC observada: 135–191 bpm; media aritmética de trackpoints 180.30 bpm.
- Cadencia reportada: 0–94; media excluyendo ceros aproximadamente 85.41.
- Elevación observada alrededor de 2,570.5–2,571.6 m.

## Asociación FIT + GPX

Estos dos archivos sí corresponden al mismo recorrido con evidencia muy fuerte:
- El primer punto GPS FIT queda a unos 5 cm del primer trackpoint GPX.
- Distancia calculada desde FIT GPS: 1,132.493 m.
- Distancia calculada desde GPX: 1,132.471 m.
- Diferencia: aproximadamente 2.3 cm en la distancia acumulada calculada por Haversine.
- Ambos terminan a las 14:56:35 UTC; GPX inicia a las 14:50:21 y el primer punto GPS FIT aparece un segundo después.

La diferencia entre FC media FIT (177.13) y GPX (180.30) no es un error que deba resolverse promediando ambas. FIT contiene 40 muestras nativas de FC; GPX contiene 217 trackpoints con extensiones repetidas/interpoladas. Deben conservarse ambas series con su resolución y procedencia.

## Recomendación para sincronización

Usar GPX como referencia de geometría/tiempo del recorrido y FIT como fuente de muestras nativas adicionales. La aplicación debe alinear señales por timestamp y conservar muestras originales, sin duplicar artificialmente las lecturas de FC/cadencia del GPX.
