package com.cista.app.domain.search

import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class SizeFilterPreset(val label: String) {
    ANY("Cualquier tamaño"),
    SMALL("< 2 MB"),
    MEDIUM("2 – 20 MB"),
    LARGE("> 20 MB"),
    HUGE("> 100 MB")
}

enum class DateFilterPreset(val label: String) {
    ANY("Cualquier fecha"),
    TODAY("Hoy"),
    LAST_7_DAYS("Últimos 7 días"),
    LAST_30_DAYS("Últimos 30 días"),
    THIS_YEAR("Este año"),
    CUSTOM("Rango manual")
}

data class AdvancedSearchFilters(
    val query: String = "",
    val mediaType: MediaType? = null,
    val onlyLocal: Boolean = false,
    val onlyInCloud: Boolean = false,
    val onlyCloudOnly: Boolean = false,
    val dsiMark: DsiMark? = null,
    val datePreset: DateFilterPreset = DateFilterPreset.ANY,
    val customFromMillis: Long? = null,
    val customToMillis: Long? = null,
    val sizePreset: SizeFilterPreset = SizeFilterPreset.ANY,
    val formats: Set<String> = emptySet(), // e.g. "JPG", "PNG", "HEIC", "MP4"
    val colorBucket: DominantColorBucket? = null,
    val bucketName: String? = null,
    val cameraQuery: String = ""
) {
    val activeFilterCount: Int
        get() = listOf(
            mediaType != null,
            onlyLocal || onlyInCloud || onlyCloudOnly,
            dsiMark != null,
            datePreset != DateFilterPreset.ANY,
            sizePreset != SizeFilterPreset.ANY,
            formats.isNotEmpty(),
            colorBucket != null,
            bucketName != null,
            cameraQuery.isNotBlank()
        ).count { it }
}

object ColorClassifier {
    /**
     * Pure JVM RGB -> HSV dominant color bucket classifier (no Android Color dependency).
     */
    fun classifyRgb(rgb: Int): DominantColorBucket {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val value = maxC
        val saturation = if (maxC == 0f) 0f else delta / maxC

        if (value <= 0.17f) return DominantColorBucket.BLACK
        if (saturation <= 0.14f) {
            return when {
                value >= 0.80f -> DominantColorBucket.WHITE
                value <= 0.25f -> DominantColorBucket.BLACK
                else -> DominantColorBucket.GRAY
            }
        }

        val hue = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        return when {
            hue < 16f || hue >= 342f -> DominantColorBucket.RED
            hue < 42f -> DominantColorBucket.ORANGE
            hue < 70f -> DominantColorBucket.YELLOW
            hue < 168f -> DominantColorBucket.GREEN
            hue < 252f -> DominantColorBucket.BLUE
            hue < 300f -> DominantColorBucket.PURPLE
            else -> DominantColorBucket.PINK
        }
    }
}

object SpanishLabelTranslator {
    private val map = mapOf(
        "dog" to listOf("perro", "mascota"),
        "cat" to listOf("gato", "mascota"),
        "pet" to listOf("mascota", "animal"),
        "animal" to listOf("animal"),
        "bird" to listOf("pájaro", "ave"),
        "insect" to listOf("insecto"),
        "food" to listOf("comida"),
        "meal" to listOf("comida", "plato"),
        "drink" to listOf("bebida"),
        "coffee" to listOf("café", "bebida"),
        "cake" to listOf("pastel", "torta", "postre"),
        "fruit" to listOf("fruta", "comida"),
        "beach" to listOf("playa", "mar"),
        "ocean" to listOf("mar", "océano"),
        "sea" to listOf("mar"),
        "water" to listOf("agua"),
        "sky" to listOf("cielo"),
        "cloud" to listOf("nube", "cielo"),
        "sunset" to listOf("atardecer"),
        "sunrise" to listOf("amanecer"),
        "night" to listOf("noche"),
        "mountain" to listOf("montaña", "paisaje"),
        "nature" to listOf("naturaleza", "paisaje"),
        "forest" to listOf("bosque", "árboles"),
        "tree" to listOf("árbol", "naturaleza"),
        "plant" to listOf("planta"),
        "flower" to listOf("flor", "flores"),
        "garden" to listOf("jardín"),
        "car" to listOf("coche", "auto", "carro"),
        "vehicle" to listOf("vehículo", "auto"),
        "bicycle" to listOf("bicicleta"),
        "motorcycle" to listOf("moto"),
        "airplane" to listOf("avión", "viaje"),
        "boat" to listOf("barco", "bote"),
        "building" to listOf("edificio", "ciudad"),
        "architecture" to listOf("arquitectura", "edificio"),
        "house" to listOf("casa", "hogar"),
        "room" to listOf("habitación", "interior"),
        "city" to listOf("ciudad"),
        "street" to listOf("calle"),
        "person" to listOf("persona", "gente"),
        "people" to listOf("personas", "gente"),
        "smile" to listOf("sonrisa", "retrato"),
        "selfie" to listOf("selfie", "retrato"),
        "face" to listOf("rostro", "retrato"),
        "hand" to listOf("mano"),
        "child" to listOf("niño", "familia"),
        "baby" to listOf("bebé", "familia"),
        "family" to listOf("familia"),
        "text" to listOf("texto", "documento"),
        "paper" to listOf("papel", "documento"),
        "document" to listOf("documento"),
        "book" to listOf("libro"),
        "screenshot" to listOf("captura"),
        "computer" to listOf("computadora", "pc"),
        "laptop" to listOf("portátil", "computadora"),
        "phone" to listOf("teléfono", "celular"),
        "screen" to listOf("pantalla"),
        "sport" to listOf("deporte"),
        "soccer" to listOf("fútbol", "deporte"),
        "music" to listOf("música"),
        "concert" to listOf("concierto", "música"),
        "party" to listOf("fiesta"),
        "art" to listOf("arte"),
        "drawing" to listOf("dibujo", "arte"),
        "toy" to listOf("juguete"),
        "glasses" to listOf("lentes", "gafas"),
        "clothing" to listOf("ropa"),
        "shoe" to listOf("zapato", "calzado"),
        "furniture" to listOf("mueble"),
        "chair" to listOf("silla"),
        "table" to listOf("mesa"),
        "light" to listOf("luz"),
        "fire" to listOf("fuego"),
        "snow" to listOf("nieve"),
        "rain" to listOf("lluvia")
    )

    fun expandToSpanishAndOriginal(englishLabel: String): List<String> {
        val key = englishLabel.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return emptyList()
        val translated = map[key].orEmpty()
        return (translated + key).distinct()
    }
}

object VisualSearchEngine {
    private const val TWO_MB = 2L * 1024L * 1024L
    private const val TWENTY_MB = 20L * 1024L * 1024L
    private const val HUNDRED_MB = 100L * 1024L * 1024L

    fun filter(
        items: List<MediaItemEntity>,
        filters: AdvancedSearchFilters,
        allowedVirtualAlbumMediaIds: Set<String>? = null,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<MediaItemEntity> {
        val queryTokens = filters.query.trim().lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        val camTokens = filters.cameraQuery.trim().lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        val normalizedFormats = filters.formats.map { normalizeFormat(it) }.toSet()

        val (fromDate, toDate) = resolveDateRange(filters, nowMillis, zoneId)

        return items.filter { item ->
            if (allowedVirtualAlbumMediaIds != null && item.id !in allowedVirtualAlbumMediaIds) return@filter false
            if (filters.bucketName != null && item.bucketName != filters.bucketName) return@filter false
            if (filters.mediaType != null && item.mediaType != filters.mediaType) return@filter false

            if (filters.onlyLocal && item.syncState != SyncState.LOCAL_ONLY && item.syncState != SyncState.FAILED) {
                return@filter false
            }
            if (filters.onlyInCloud && !item.isInCloud) return@filter false
            if (filters.onlyCloudOnly && item.syncState != SyncState.CLOUD_ONLY) return@filter false

            if (filters.dsiMark != null && item.effectiveMark != filters.dsiMark) return@filter false

            if (fromDate != null && item.dateTaken < fromDate) return@filter false
            if (toDate != null && item.dateTaken > toDate) return@filter false

            val matchesSize = when (filters.sizePreset) {
                SizeFilterPreset.ANY -> true
                SizeFilterPreset.SMALL -> item.sizeBytes < TWO_MB
                SizeFilterPreset.MEDIUM -> item.sizeBytes in TWO_MB..TWENTY_MB
                SizeFilterPreset.LARGE -> item.sizeBytes > TWENTY_MB
                SizeFilterPreset.HUGE -> item.sizeBytes > HUNDRED_MB
            }
            if (!matchesSize) return@filter false

            if (normalizedFormats.isNotEmpty()) {
                if (normalizeFormat(item.formatExtension) !in normalizedFormats) return@filter false
            }

            if (filters.colorBucket != null) {
                if (item.dominantColor != filters.colorBucket.name) return@filter false
            }

            if (camTokens.isNotEmpty()) {
                val metaText = item.metadataJson?.lowercase(Locale.ROOT).orEmpty()
                if (!camTokens.all { token -> metaText.contains(token) }) return@filter false
            }

            if (queryTokens.isNotEmpty()) {
                val colorSpanish = item.dominantColor?.let { name ->
                    runCatching { DominantColorBucket.valueOf(name).label.lowercase(Locale.ROOT) }.getOrNull()
                }.orEmpty()
                val markSpanish = item.effectiveMark.label.lowercase(Locale.ROOT)
                val haystack = buildString {
                    append(item.fileName.lowercase(Locale.ROOT)).append(' ')
                    append(item.bucketName.lowercase(Locale.ROOT)).append(' ')
                    append(item.formatExtension.lowercase(Locale.ROOT)).append(' ')
                    append(item.tagsCsv.lowercase(Locale.ROOT)).append(' ')
                    append(item.aiLabelsCsv.lowercase(Locale.ROOT)).append(' ')
                    append(colorSpanish).append(' ')
                    append(markSpanish).append(' ')
                    append(item.metadataJson?.lowercase(Locale.ROOT).orEmpty())
                }
                if (!queryTokens.all { token -> haystack.contains(token) }) {
                    return@filter false
                }
            }

            true
        }
    }

    fun normalizeFormat(raw: String): String {
        val upper = raw.trim().uppercase(Locale.ROOT)
        return if (upper == "JPEG") "JPG" else upper
    }

    private fun resolveDateRange(
        filters: AdvancedSearchFilters,
        nowMillis: Long,
        zoneId: ZoneId
    ): Pair<Long?, Long?> {
        val todayStart = Instant.ofEpochMilli(nowMillis)
            .atZone(zoneId)
            .toLocalDate()
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()

        return when (filters.datePreset) {
            DateFilterPreset.ANY -> null to null
            DateFilterPreset.TODAY -> todayStart to null
            DateFilterPreset.LAST_7_DAYS -> (nowMillis - 7L * 24L * 60L * 60L * 1000L) to null
            DateFilterPreset.LAST_30_DAYS -> (nowMillis - 30L * 24L * 60L * 60L * 1000L) to null
            DateFilterPreset.THIS_YEAR -> {
                val year = Instant.ofEpochMilli(nowMillis).atZone(zoneId).year
                val jan1 = LocalDate.of(year, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                jan1 to null
            }
            DateFilterPreset.CUSTOM -> filters.customFromMillis to filters.customToMillis
        }
    }
}
