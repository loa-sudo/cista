# Cista.

**Cista.** es una aplicación móvil Android nativa (Kotlin + Jetpack Compose + Material 3) de galería unificada y respaldo en la nube apoyada en un bot personal de Telegram, diseñada para usuarios cotidianos sin conocimientos técnicos.

## Características principales

- **Galería unificada de fotos y videos (sin compresión):** combina los medios del teléfono con los elementos respaldados en Telegram, diferenciando con insignias claras su estado (*solo teléfono*, *en cola*, *subiendo*, *respaldado*, *solo nube*).
- **Originales íntegros + metadatos completos en español:** sube cada foto y video como documento sin compresión (`sendDocument`) respetando formato y tamaño originales, con ficha HTML limpia en el pie de foto (archivo, dimensiones, cámara, lente, apertura, obturación, ISO, focal, flash, duración/FPS/códec y hashtags). Las coordenadas GPS se omiten por defecto por privacidad.
- **Fragmentación transparente >20 MB:** los archivos ≤ 20 MB se suben íntegros en un solo mensaje (visibles directamente en Telegram); los archivos mayores (hasta 2 GB) se dividen automáticamente en bloques de 19 MB con verificación SHA-256 y se reensamblan sin intervención al descargarlos.
- **Motor de lotes a medida (WorkManager):** permite subir y descargar poco a poco eligiendo carpetas, tipo (fotos/videos), rango de fechas, cantidad máxima, peso aproximado en MB, orden (más recientes o más antiguos), ejecución **Solo Wi-Fi** y pausa/reanudación en cualquier momento. Incluye interruptor opcional de respaldo automático en segundo plano solo por Wi-Fi.
- **100% sin servidor y recuperable en cualquier teléfono:** la base de datos local (Room/SQLite) respalda automáticamente el catálogo comprimido (`cista-index.json.gz`) en un mensaje fijado del propio canal o grupo privado. Al instalar Cista. en un dispositivo nuevo, `getChat` detecta el índice fijado y restaura toda la galería y colecciones virtuales.
- **Asistente inicial cero fricción:** 3 pasos visuales en español (abrir `@BotFather`, detección automática del canal/grupo privado y Temas/Topics, y botón "Probar conexión").
- **Seguridad y espacio:** deduplicación exacta por SHA-256, liberación segura de copias locales verificadas mediante el diálogo nativo de Android (`MediaStore.createDeleteRequest`), Papelera de 30 días con borrado en dos capas (teléfono / Telegram / ambos) y bloqueo opcional con huella o PIN.

## Requisitos y compilación

- **Android:** `minSdk 26` (Android 8.0+), `compileSdk 35`, `targetSdk 35`
- **JDK:** 17 o 21

```bash
# Ejecutar pruebas unitarias
./gradlew testDebugUnitTest

# Compilar APK de depuración
./gradlew assembleDebug
```

La APK generada se encuentra en `app/build/outputs/apk/debug/app-debug.apk`.
