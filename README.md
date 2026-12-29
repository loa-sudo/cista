<p align="center">
  <img src="docs/cista-logo.svg" alt="Logo libélula de Cista." width="112" height="112" />
</p>

<h1 align="center">Cista.</h1>

<p align="center">
  <strong>Tu galería personal en Android con respaldo original en Telegram mediante tu propio bot.</strong><br/>
  Sin compresión · Sin servidores intermedios · Lotes a tu medida · Android 8.0+
</p>

---

## 📲 Cómo descargar e instalar Cista. en tu teléfono Android

> **Requisito:** Teléfono Android 8.0 o superior y una cuenta de Telegram.  
> Como este repositorio es privado, asegúrate de tener sesión iniciada en GitHub (`loa-sudo`) en el navegador de tu teléfono.  
> **¿Ya tenías la v1.0.0 instalada?** Solo descarga e instala `cista-v1.1.0.apk` encima: tus datos, bot, canal y respaldos se conservan automáticamente.

1. Toca el enlace directo de descarga desde tu teléfono:
   - 👉 **[Descargar `cista-v1.1.0.apk` (última versión)](https://github.com/loa-sudo/cista/raw/apk-downloads/cista-v1.1.0.apk)**
   - *(Alternativa si tu navegador abre vista previa: abre [`cista-v1.1.0.apk` en GitHub](https://github.com/loa-sudo/cista/blob/apk-downloads/cista-v1.1.0.apk) y pulsa **Download raw file** / ícono de descarga).*
2. Cuando termine la descarga, toca la notificación o abre el archivo desde tu app de **Descargas / Archivos**.
3. Si Android muestra un aviso de seguridad (*"Por tu seguridad, tu teléfono no puede instalar apps desconocidas de esta fuente"*):
   - Toca **Configuración / Ajustes**.
   - Activa **Permitir desde esta fuente** para tu navegador o gestor de archivos.
   - Vuelve atrás y toca **Instalar**.
4. Abre **Cista.** (ícono de la libélula) y concede el permiso de acceso a **Fotos y videos** cuando lo solicite.

---

## ✨ Novedades de la versión v1.1.0
- **Búsqueda y filtros avanzados:** filtra por fecha, tamaño, formato (`JPG`, `PNG`, `HEIC`, `MP4`...), cámara, carpeta, marcadores Nintendo DSi, **color dominante** y **reconocimiento visual 100% offline** (ML Kit bajo demanda: busca *"playa"*, *"perro"*, *"comida"*, *"documento"*, etc. sin gastar batería hasta que tú pulses *Analizar galería*).
- **Navegación fluida sin cierres:** el gesto atrás y el visor conservan tu posición exacta en la galería (también al minimizar y volver), con **zoom por pellizco** en la cuadrícula (2 a 5 columnas), **barra de desplazamiento rápido (fast-scroll)** con burbuja de fecha, **deslizar izquierda/derecha** en el visor, **deslizar abajo para cerrar**, selección por bloque de fecha y botón nativo **Compartir**.
- **Marcadores estilo Nintendo DSi:** marca cada foto o video con **❤️ Corazón**, **🍀 Trébol** o **⭐ Estrella** (excluyentes, sincronizados con Telegram).
- **5 Temas predeterminados + Claro / Oscuro / Automático:** **Terracota**, **Bosque Libélula**, **Noche OLED** (negro puro `#000000`), **Océano Pizarra** y **Material You**.
- **Respaldo por carpetas, horario y reanudación exacta:** respalda cualquier carpeta (ej. solo *WhatsApp Images*) con 1 toque desde **Álbumes**; programa respaldos automáticos por **carpetas exactas y franja horaria** (ej. `23:00–06:00`, terminando el archivo actual antes de pausar) con reanudación exacta archivo por archivo y **parte por parte** en videos >20 MB, más **resumen visual de almacenamiento** en Ajustes.

---

## ⚡ Configuración inicial en 3 minutos (sin conocimientos técnicos)

Al abrir Cista. por primera vez, el asistente en pantalla te guiará paso a paso:

### Paso 1 — Crea tu bot personal en `@BotFather`
1. Toca el botón **Abrir @BotFather en Telegram** dentro de Cista.
2. Envía el comando `/newbot`.
3. Elige un nombre (por ejemplo: `Mi Galería Cista`) y un usuario terminado en `bot` (por ejemplo: `mi_cista_backup_bot`).
4. `@BotFather` te enviará un código largo llamado **token** (parecido a `123456789:AAH...`).
5. Cópialo, pégalo en Cista. y toca **Validar bot y continuar**.

### Paso 2 — Vincula tu canal o grupo privado
1. En Telegram, crea un **Canal privado** o un **Grupo privado** (también funciona con grupos que usen **Temas / Topics**).
2. Entra a los ajustes de ese canal/grupo → **Administradores** → **Añadir administrador** y busca tu bot (`@tu_bot`).
3. Activa estos permisos para el bot:
   - **Publicar mensajes** (obligatorio para subir fotos y videos).
   - **Fijar mensajes** (recomendado para guardar el índice automático de recuperación).
   - **Eliminar mensajes** (opcional, para vaciar respaldos desde la Papelera si algún día lo eliges).
4. Escribe cualquier palabra (por ejemplo `hola`) dentro de ese canal o grupo.
5. Vuelve a Cista. y toca **Detectar automáticamente**. Selecciona tu canal o grupo (y el Tema si usas foro).
   *(Si prefieres, también hay una opción desplegable para pegar el Chat ID manualmente).*

### Paso 3 — Probar conexión
1. Toca **Probar conexión y finalizar**.
2. Cista. enviará un mensaje silencioso de verificación y lo borrará enseguida para confirmar que todo funciona.
3. **¿Ya tenías respaldos anteriores?** Si el canal contiene un índice fijado de Cista., la app te ofrecerá **Restaurar respaldo existente** automáticamente.

---

## 🧭 Guía rápida de uso diario

### 1. Galería unificada e insignias de estado
En la pestaña **Galería** verás juntas las fotos y videos del teléfono y los que están en Telegram, identificados por un pequeño ícono en la esquina inferior derecha de cada miniatura:
- 📱 **Gris (Solo teléfono):** aún no se ha respaldado en Telegram.
- ⏱️ / ☁️ **Ámbar (En cola / Subiendo):** forma parte de un lote en curso.
- ✅ **Verde (Respaldado):** existe en tu teléfono y ya fue verificado en Telegram.
- ☁️ **Azul (Solo nube):** está seguro en Telegram y no ocupa espacio en tu teléfono; al abrirlo se descarga bajo demanda.

Puedes filtrar rápidamente por **Fotos**, **Videos**, **Solo teléfono**, **Respaldados**, **Solo nube** o **Favoritos**, buscar por nombre/cámara/carpeta/etiqueta y mantener presionada cualquier foto para selección múltiple.

### 2. Exportación y descarga por lotes a medida (pestaña **Lotes**)
Diseñada para respaldar poco a poco respetando los límites de Telegram:
- Elige **Subir a Telegram** o **Descargar al teléfono**.
- Filtra por tipo (**Fotos** / **Videos**), **Rango de fechas** y **Carpetas** del teléfono.
- Define el **máximo de archivos** (5 a 150) y el **tamaño aproximado del lote** (50 MB a 2 GB).
- Elige el orden (**Más recientes primero** o **Más antiguos primero**) y activa **Ejecutar solo con Wi-Fi** si no quieres usar datos móviles.
- Puedes **Pausar**, **Reanudar** o **Cancelar** en cualquier momento; lo ya subido queda a salvo y nunca se duplica (deduplicación exacta por huella **SHA-256**).

### 3. Calidad original, metadatos y videos mayores a 20 MB
- **Sin compresión:** cada foto y video se sube como documento original (`sendDocument`) respetando resolución, formato y tamaño exactos, acompañado de una ficha legible en español con cámara, lente, apertura (`f/1.8`), obturación (`1/5747 s`), ISO, distancia focal, flash, duración/FPS/códec y hashtags.
- **Privacidad GPS:** las coordenadas de ubicación se omiten por defecto en Telegram (puedes activarlas en **Ajustes** si lo deseas).
- **Archivos > 20 MB:** como la Bot API estándar limita las descargas directas a 20 MB, Cista. sube íntegros los archivos ≤ 20 MB y divide automáticamente los mayores (hasta 2 GB) en partes de 19 MB con verificación SHA-256. Al abrirlos o descargarlos en Cista., se reensamblan solos sin que tengas que hacer nada.

### 4. Liberar espacio con seguridad (pestaña **Ajustes**)
- La tarjeta **Liberar espacio del teléfono** calcula únicamente las copias locales que ya están **verificadas en Telegram**.
- Al confirmar, Android muestra su diálogo nativo de seguridad antes de eliminar las copias locales; tus fotos seguirán apareciendo en Cista. como **Solo nube**.

### 5. Papelera segura en dos capas (pestaña **Álbumes → Papelera**)
- Al mover fotos a la Papelera de Cista., quedan ocultas 30 días sin borrar nada de Telegram.
- Al pulsar **Vaciar**, eliges explícitamente si eliminar **Solo del teléfono**, **Solo de Telegram** o **De ambos lugares**.

### 6. Cambiar de teléfono sin perder tu galería
- Cada vez que termina un lote de subida (o cuando tocas **Fijar índice** en Ajustes), Cista. guarda un archivo ligero `cista-index.json.gz` fijado en tu canal/grupo privado.
- Al instalar Cista. en un teléfono nuevo y conectar el mismo bot y canal, la app detecta el mensaje fijado y recupera todo tu catálogo, colecciones virtuales, etiquetas y favoritos en segundos.

---

## 🛠️ Compilación desde código fuente (para desarrolladores)

- **Stack:** Kotlin 2.0.21 · Jetpack Compose · Material 3 · Room · WorkManager · OkHttp · Coil · Media3/ExoPlayer · ExifInterface · Security Crypto · Biometric
- **SDK:** `minSdk 26` (Android 8.0) · `compileSdk 35` · `targetSdk 35` · JDK 17/21

```bash
# Ejecutar pruebas unitarias
./gradlew testDebugUnitTest

# Compilar APK de depuración
./gradlew assembleDebug
```

La APK generada queda en `app/build/outputs/apk/debug/app-debug.apk`.
