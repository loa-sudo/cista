<p align="center">
  <img src="docs/cista-logo.svg" alt="Logo libélula de Cista." width="112" height="112" />
</p>

<h1 align="center">Cista.</h1>

<p align="center">
  <strong>Tu galería personal en Android con respaldo original en Telegram mediante tu propio bot.</strong><br/>
  Sin compresión · Sin servidores intermedios · Álbumes en Modo Mesa · Lotes automáticos · Android 8.0+
</p>

---

## Cómo descargar e instalar Cista. en tu teléfono Android

> **Requisito:** Teléfono Android 8.0 o superior y una cuenta de Telegram.  
> Como este repositorio es privado, asegúrate de tener sesión iniciada en GitHub (`loa-sudo`) en el navegador de tu teléfono.
>
> **¿Tenías instalada la v1.0.0 o v1.1.0?**  
> A partir de **v1.2.0**, Cista. pasa de una compilación de depuración (`com.cista.app.debug`) a una **APK `release` firmada y optimizada con R8** (`com.cista.app`). Por ello, realiza una **instalación limpia**: desinstala la versión anterior (o mantenla temporalmente en paralelo mientras pruebas), abre **Cista. v1.2.0**, vuelve a vincular tu bot y canal en el asistente y pulsa **Restaurar respaldo existente** para recuperar automáticamente todo tu catálogo, colecciones, etiquetas y marcas desde el índice fijado `cista-index.json.gz`.

1. Toca el enlace directo de descarga desde tu teléfono:
   - **[Descargar `cista-v1.2.0.apk` (última versión, release firmada)](https://github.com/loa-sudo/cista/raw/apk-downloads/cista-v1.2.0.apk)**
   - *(Alternativa si tu navegador abre vista previa: abre [`cista-v1.2.0.apk` en GitHub](https://github.com/loa-sudo/cista/blob/apk-downloads/cista-v1.2.0.apk) y pulsa **Download raw file** / ícono de descarga).*
2. Cuando termine la descarga, toca la notificación o abre el archivo desde tu app de **Descargas / Archivos**.
3. Si Android muestra un aviso de seguridad (*"Por tu seguridad, tu teléfono no puede instalar apps desconocidas de esta fuente"*):
   - Toca **Configuración / Ajustes**.
   - Activa **Permitir desde esta fuente** para tu navegador o gestor de archivos.
   - Vuelve atrás y toca **Instalar**.
4. Abre **Cista.** (ícono de la libélula) y concede el permiso de acceso a **Fotos y videos** cuando lo solicite.

---

## Novedades de la versión v1.2.0

- **Rediseño editorial con tipografía offline propia:** interfaz renovada sin apariencia de plantilla genérica, con **Plus Jakarta Sans** + **JetBrains Mono** (`tnum` tabular) integradas en la APK, iconografía unificada `Icons.Rounded.*`, ícono vectorial de trébol de 4 hojas, libélula tintable según el tema y tarjetas de galería despejadas (`>= 12sp`).
- **7 temas verificados WCAG 2.1 AA:** **Estudio Neutro** (predeterminado), **Nostalgia DSi**, **Arcilla Editorial**, **Bosque Libélula**, **Noche OLED** (negro puro `#000000`), **Océano Pizarra** y **Material You**, con vistas previas visuales en Ajustes y modos Automático / Claro / Oscuro.
- **Galería de álbumes inspirada en Nintendo DSi:** portadas impresas de 2 columnas en **Álbumes** y nueva vista de detalle (`AlbumDetailScreen`) en **Modo Mesa** por defecto (alternable a **Cuadrícula** con pellizco). Incluye escenario de impresión con textura micro-sutil opcional, sello de fecha y hora tabular, cápsula flotante con puntero (**Estrella**, **Trébol**, **Corazón** y botón inteligente de **Telegram**), tira horizontal con ajuste automático y tarjetas oscuras de **hitos de fecha**, deslizador con flechas de 48 dp, **Presentación** (3 s), **Compartir**, **Eliminar** y diseño adaptable de 2 paneles en horizontal.
- **Respaldo de álbumes completos en lotes automáticos:** al pulsar *Respaldar* sobre una carpeta o colección virtual se abre una confirmación preconfigurada en **"Álbum completo en lotes automáticos"**, que divide el contenido en sub-lotes secuenciales y retomables (hasta 100 archivos o 1 GB cada uno) sobre una cola única de WorkManager, con controles de *Pausar*, *Reanudar*, *Cancelar* y *Reintentar fallidos*.
- **Vistas previas persistentes para archivos Solo Nube:** doble nivel almacenado en `noBackupFilesDir` (miniatura JPEG de 320 px + vista previa nítida WebP de ~900 px con límite LRU configurable entre 100 y 500 MB en Ajustes) y descarga automática de respaldo si una miniatura desaparece del disco, para seguir viendo tus recuerdos con claridad incluso después de liberar espacio local.
- **Fluidez y optimización de nivel release:** compilación `release` firmada con **R8 + shrinkResources**, inicialización diferida de ML Kit y WorkManager, preferencias divididas (UI instantánea vs. `EncryptedSharedPreferences` fuera del hilo principal), Room v3 con índices compuestos y escritura en bloques, Coil ajustado (`RGB_565` + `LoadThumbnail`), barra de desplazamiento rápido con indicador móvil y `collectAsStateWithLifecycle()` en el 100% de las pantallas.
- **Papelera segura en 2 capas restaurada en Álbumes:** cápsula **Papelera** en la franja superior con restauración individual/total y vaciado con confirmación explícita (**Solo del teléfono**, **Solo de Telegram** o **De ambos lugares**), además de liberación de espacio compatible con Android 8.0–15 (API 26–35).

---

## Configuración inicial en 3 minutos (sin conocimientos técnicos)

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

## Guía rápida de uso diario

### 1. Galería unificada e insignias de estado
En la pestaña **Galería** verás juntas las fotos y videos del teléfono y los respaldados en Telegram. Las fotos que solo están en el teléfono se muestran limpias sin insignias innecesarias; las demás muestran un discreto indicador en la esquina inferior derecha:
- **Ámbar (En cola / Subiendo):** forma parte de un lote en curso.
- **Verde (Respaldado):** existe en tu teléfono y ya fue verificado en Telegram.
- **Azul (Solo nube):** está seguro en Telegram y no ocupa espacio en tu teléfono; sigues viendo su vista previa persistente y puedes descargarlo en calidad original bajo demanda.

Puedes filtrar rápidamente por **Fotos**, **Videos**, **Teléfono**, **Respaldados**, **Solo nube**, **Corazón**, **Trébol** o **Estrella**, buscar por nombre/cámara/color/escena/etiqueta, hacer pellizco para cambiar entre 2 y 5 columnas y mantener presionada cualquier foto para selección múltiple.

### 2. Álbumes en Modo Mesa y exportación completa
En **Álbumes**, toca cualquier carpeta o colección virtual para abrirla en **Modo Mesa** (o cambia a **Cuadrícula** con el botón superior derecho). Desde la portada de cada álbum puedes respaldar el álbum entero en lotes secuenciales automáticos o liberar espacio únicamente de las copias verificadas de ese álbum.

### 3. Lotes a medida y respaldo automático (pestaña **Lotes** y **Ajustes**)
- Elige **Subir** o **Descargar**, filtra por tipo (**Fotos** / **Videos**), rango de fechas y carpetas.
- Activa **Todo en lotes** para subir una carpeta completa en sub-lotes automáticos, o ajusta manualmente el máximo de archivos (5 a 150) y tamaño (50 MB a 2 GB).
- Configura el respaldo automático programado por **carpetas exactas**, **franja horaria** (selector Material 3), **Solo Wi-Fi** y **Solo cargando**.

### 4. Calidad original, metadatos y videos mayores a 20 MB
- **Sin compresión:** cada foto y video se sube como documento original (`sendDocument`) respetando resolución, formato y tamaño exactos, con ficha legible en español de cámara, lente, apertura, obturación, ISO, distancia focal, flash y metadatos de video.
- **Privacidad GPS:** las coordenadas se omiten por defecto en Telegram (configurable en **Ajustes**).
- **Archivos > 20 MB:** como la Bot API estándar limita las descargas directas a 20 MB, Cista. sube íntegros los archivos <= 20 MB y divide en streaming los mayores en partes de 19 MB con verificación SHA-256 y reensamblado automático.

### 5. Liberar espacio y Papelera en 2 capas
- Desde **Ajustes**, el menú de cada **Álbum**, la selección múltiple o el visor individual puedes liberar copias locales ya verificadas en Telegram. Seguirás viendo su vista previa persistente en Cista.
- Desde **Álbumes → Papelera**, puedes restaurar archivos ocultos o vaciarlos eligiendo explícitamente **Solo del teléfono**, **Solo de Telegram** o **De ambos lugares**.

### 6. Cambiar de teléfono sin perder tu galería
- Al terminar cada sub-lote (o al pulsar **Fijar índice** en Ajustes), Cista. guarda y fija `cista-index.json.gz` en tu canal/grupo privado.
- Al instalar Cista. en un teléfono nuevo (o al pasar de `debug` a `release` v1.2.0) y vincular el mismo bot y canal, el asistente restaura todo tu catálogo, colecciones, etiquetas y marcas automáticamente.

---

## Compilación y verificación (para desarrolladores)

- **Stack:** Kotlin 2.0.21 · Jetpack Compose · Material 3 · Room v3 · WorkManager · OkHttp · Coil · Media3/ExoPlayer · ExifInterface · Palette · ML Kit Image Labeling (bajo demanda) · Security Crypto · Biometric
- **SDK:** `minSdk 26` (Android 8.0) · `compileSdk 35` · `targetSdk 35` · JDK 21

```bash
# Ejecutar pruebas unitarias
./gradlew testDebugUnitTest

# Compilar APK release firmada y optimizada con R8
./gradlew assembleRelease

# Ejecutar suite E2E completa (4 niveles + 6 verificaciones binarias de la APK)
bash scripts/run_e2e_suite.sh --tier all
```
