package com.cista.app.data.media

import com.cista.app.core.Formatters
import com.cista.app.data.local.MediaType
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@Serializable
data class RichMediaMetadata(
    val fileName: String,
    val mimeType: String,
    val mediaType: String, // "PHOTO" or "VIDEO"
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val dateTaken: Long = 0L,
    val dateAdded: Long = 0L,
    // Photo EXIF
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val lensModel: String? = null,
    val apertureRaw: String? = null,
    val shutterRaw: String? = null,
    val iso: String? = null,
    val focalLengthRaw: String? = null,
    val flashRaw: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    // Video
    val durationMs: Long = 0L,
    val frameRate: Double? = null,
    val bitrateBps: Long? = null,
    val videoCodec: String? = null
)

object TelegramCaptionFormatter {
    const val MAX_CAPTION_LENGTH = 1024

    fun formatPrimaryCaption(
        meta: RichMediaMetadata,
        includeGps: Boolean = false,
        chunkInfo: Pair<Int, Int>? = null, // e.g. 1 to 8
        extraUserTags: List<String> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val isVideo = meta.mediaType == MediaType.VIDEO.name
        val sb = StringBuilder()

        if (chunkInfo != null && chunkInfo.second > 1) {
            sb.appendLine("📦 <b>Parte ${chunkInfo.first}/${chunkInfo.second} · Reensamblado automático en Cista.</b>")
            sb.appendLine()
        }

        if (isVideo) {
            sb.appendLine("🎬 <b>Metadatos del video</b>")
        } else {
            sb.appendLine("📷 <b>Metadatos de la foto</b>")
        }
        sb.appendLine("📁 Archivo: <code>${escapeHtml(meta.fileName)}</code>")
        sb.appendLine("📏 Tamaño: ${escapeHtml(Formatters.formatBytes(meta.sizeBytes))}")
        if (meta.width > 0 && meta.height > 0) {
            sb.appendLine("📐 Dimensiones: ${meta.width} × ${meta.height} px")
        }
        if (isVideo && meta.durationMs > 0L) {
            sb.appendLine("⏱️ Duración: ${Formatters.formatDuration(meta.durationMs)}")
        }
        if (meta.dateTaken > 0L) {
            sb.appendLine("📅 Capturada: ${Formatters.formatTimestamp(meta.dateTaken, zoneId)}")
        }
        if (meta.dateAdded > 0L) {
            sb.appendLine("☁️ Respaldada: ${Formatters.formatTimestamp(meta.dateAdded, zoneId)}")
        }

        if (isVideo) {
            val videoTechLines = buildList {
                meta.frameRate?.takeIf { it > 0.0 }?.let { fps ->
                    add("🎞️ Cuadros: ${String.format(Locale.US, "%.1f fps", fps)}")
                }
                meta.bitrateBps?.takeIf { it > 0L }?.let { bps ->
                    val mbps = bps / 1_000_000.0
                    add("⚡ Tasa: ${String.format(Locale.US, "%.1f Mbps", mbps)}")
                }
                meta.videoCodec?.takeIf { it.isNotBlank() }?.let { codec ->
                    add("🧩 Códec: ${escapeHtml(codec)}")
                }
            }
            if (videoTechLines.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("⚙️ <b>Detalles técnicos</b>")
                videoTechLines.forEach { sb.appendLine(it) }
            }
        } else {
            val cameraLines = buildList {
                meta.cameraMake?.takeIf { it.isNotBlank() }?.let { add("🏷️ Marca: ${escapeHtml(it)}") }
                meta.cameraModel?.takeIf { it.isNotBlank() }?.let { add("📱 Modelo: ${escapeHtml(it)}") }
                meta.lensModel?.takeIf { it.isNotBlank() }?.let { add("🔍 Lente: ${escapeHtml(it)}") }
            }
            if (cameraLines.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("📸 <b>Cámara</b>")
                cameraLines.forEach { sb.appendLine(it) }
            }

            val flashInfo = Formatters.formatFlash(meta.flashRaw)
            val techLines = buildList {
                Formatters.formatAperture(meta.apertureRaw)?.let { add("🔘 Apertura: $it") }
                Formatters.formatShutterSpeed(meta.shutterRaw)?.let { add("⚡ Obturación: $it") }
                meta.iso?.takeIf { it.isNotBlank() }?.let { add("🎞️ ISO: ${escapeHtml(it)}") }
                Formatters.formatFocalLength(meta.focalLengthRaw)?.let { add("🔭 Distancia focal: $it") }
                flashInfo?.let { add("💡 Flash: ${it.first}") }
            }
            if (techLines.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("⚙️ <b>Datos técnicos</b>")
                techLines.forEach { sb.appendLine(it) }
            }
        }

        if (includeGps && meta.latitude != null && meta.longitude != null) {
            sb.appendLine()
            sb.appendLine(
                "📍 <b>Ubicación</b>\n" +
                    String.format(Locale.US, "%.5f, %.5f", meta.latitude, meta.longitude)
            )
        }

        val hashtags = buildHashtags(meta, extraUserTags, zoneId)
        if (hashtags.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("🏷️ <b>Etiquetas</b>")
            sb.append(hashtags.joinToString(" "))
        }

        val result = sb.toString().trim()
        return if (result.length <= MAX_CAPTION_LENGTH) {
            result
        } else {
            result.take(MAX_CAPTION_LENGTH - 1) + "…"
        }
    }

    fun formatContinuationPartCaption(
        originalFileName: String,
        partIndex: Int,
        totalParts: Int
    ): String {
        return "📦 <b>Parte $partIndex/$totalParts</b> · <code>${escapeHtml(originalFileName)}</code>\nReensamblado automático en Cista."
    }

    fun buildHashtags(
        meta: RichMediaMetadata,
        extraUserTags: List<String> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<String> {
        val tags = linkedSetOf<String>()
        meta.cameraMake?.let { Formatters.sanitizeHashtag(it) }?.let { tags.add(it) }
        meta.cameraModel?.let { Formatters.sanitizeHashtag(it) }?.let { tags.add(it) }

        val ext = meta.fileName.substringAfterLast('.', "")
            .lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() }
            ?: meta.mimeType.substringAfter('/', "")
        Formatters.sanitizeHashtag(ext)?.let { tags.add(it) }

        if (meta.mediaType == MediaType.VIDEO.name) {
            tags.add("#video")
        }

        if (meta.dateTaken > 0L) {
            val zdt = Instant.ofEpochMilli(meta.dateTaken).atZone(zoneId)
            tags.add("#${zdt.year}")
            tags.add(String.format(Locale.US, "#%d_%02d", zdt.year, zdt.monthValue))
        }

        val flashInfo = Formatters.formatFlash(meta.flashRaw)
        if (flashInfo?.second == true) {
            tags.add("#con_flash")
        }

        for (raw in extraUserTags) {
            Formatters.sanitizeHashtag(raw)?.let { tags.add(it) }
        }
        return tags.toList()
    }

    fun escapeHtml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }
}
