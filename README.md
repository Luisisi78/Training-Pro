# Athlete Performance Lab

Plataforma Android nativa de análisis científico del rendimiento deportivo para atletas de 3000m con obstáculos.

**Política**: Sin inteligencia artificial. Todos los análisis son algoritmos deterministas ejecutados localmente.

## Estado actual

- [x] Fase 1: Esqueleto del proyecto compilable
- [ ] Fase 2: Base de datos Room
- [ ] Fase 3: BLE XOSS X2 Pro U
- [ ] Fase 4: Servicio en primer plano
- [ ] Fase 5: Detección RR y VFC
- [ ] Fase 6: Registro manual de entrenamientos
- [ ] Fase 7: Parser FIT
- [ ] Fase 8: Huawei Health Kit / importación FIT
- [ ] Fase 9: Algoritmos fisiológicos
- [ ] Fase 10: Análisis 3000m SC
- [ ] Fase 11: Dashboard
- [ ] Fase 12: Informes deterministas
- [ ] Fase 13: Pruebas
- [ ] Fase 14: GitHub Actions
- [ ] Fase 15: APK release

## Requisitos

- Android Studio Ladybug (2024.2) o superior
- JDK 17
- Android SDK 35
- Dispositivo de pruebas: Realme 14 Pro (Android 16)

## Compilación

```bash
./gradlew assembleDebug
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`.

## Documentación

Ver `docs/` para arquitectura, algoritmos, dispositivos y procedimientos.
