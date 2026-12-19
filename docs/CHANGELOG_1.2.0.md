# StrataRun Lab 1.2.0

## Gráficas interactivas
- Toca un punto o desliza el dedo horizontalmente sobre una gráfica para seleccionar una muestra.
- El cursor vertical y el marcador muestran la posición seleccionada.
- FC: lectura de bpm para cada fuente sincronizada y tiempo transcurrido aproximado.
- Ritmo: lectura min/km.
- Velocidad: lectura km/h derivada de la serie de ritmo.
- Altitud: lectura en metros.
- Cadencia: lectura en pasos por minuto.
- La selección se actualiza mientras se arrastra el dedo.

## Nota técnica
La velocidad se calcula como 3600 / segundos por kilómetro. Los datos conservan la resolución y calidad del archivo original; la interfaz no interpola muestras ausentes.
