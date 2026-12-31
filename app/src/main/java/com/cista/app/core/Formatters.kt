package com.cista.app.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Formatters {
    private val spanishLocale = Locale("es", "ES")
    private val decimalSymbols = DecimalFormatSymbols(spanishLocale)

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val cameraTimestampFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
    private val sectionMonthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", spanishLocale)
    private val sectionDayFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM", spanishLocale)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", spanishLocale)

    private val df1Local = ThreadLocal.withInitial { DecimalFormat("#,##0.0", decimalSymbols) }
    private val df2Local = ThreadLocal.withInitial { DecimalFormat("#,##0.00", decimalSymbols) }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${df1Local.get()!!.format(bytes / kb)} KB"
            bytes < 1024L * 1024L * 1024L -> "${df1Local.get()!!.format(bytes / mb)} MB"
            else -> "${df2Local.get()!!.format(bytes / gb)} GB"
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatTimestamp(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMillis <= 0L) return "Desconocida"
        return Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(dateTimeFormatter)
    }

    fun formatCameraTimestamp(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMillis <= 0L) return "--/--/---- --:--:--"
        return Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(cameraTimestampFormatter)
    }

    fun formatShortDate(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMillis <= 0L) return "Sin fecha"
        return Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(shortDateFormatter)
    }

    fun formatDateSectionHeader(
        epochMillis: Long,
        now: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        if (epochMillis <= 0L) return "Sin fecha"
        val date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        return when {
            date == now -> "Hoy"
            date == now.minusDays(1) -> "Ayer"
            date.year == now.year -> date.format(sectionDayFormatter)
                .replaceFirstChar { it.titlecase(spanishLocale) }
            else -> date.format(sectionMonthYearFormatter)
                .replaceFirstChar { it.titlecase(spanishLocale) }
        }
    }

    /**
     * Parses EXIF rational strings like "54823/32325" or decimal "1.8" into clean aperture like "f/1.7".
     */
    fun formatAperture(rawAperture: String?): String? {
        val value = parseRationalOrDouble(rawAperture) ?: return null
        if (value <= 0.0 || value > 128.0) return null
        val rounded = (value * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) {
            "f/${rounded.toInt()}"
        } else {
            String.format(Locale.US, "f/%.1f", rounded)
        }
    }

    /**
     * Parses EXIF exposure time like "0.0001740038" or "1/125" or "2.5" into "1/5747 s" or "2.5 s".
     */
    fun formatShutterSpeed(rawExposure: String?): String? {
        val seconds = parseRationalOrDouble(rawExposure) ?: return null
        if (seconds <= 0.0) return null
        return if (seconds < 0.5) {
            val reciprocal = (1.0 / seconds).roundToInt().coerceAtLeast(1)
            "1/$reciprocal s"
        } else if (abs(seconds - seconds.roundToInt()) < 0.05) {
            "${seconds.roundToInt()} s"
        } else {
            String.format(Locale.US, "%.1f s", seconds)
        }
    }

    /**
     * Parses EXIF focal length like "17/4" or "4.25" into "4.25 mm" or "26 mm".
     */
    fun formatFocalLength(rawFocal: String?): String? {
        val cleaned = rawFocal?.trim()?.removeSuffix("mm")?.trim()
        val value = parseRationalOrDouble(cleaned) ?: return null
        if (value <= 0.0) return null
        return when {
            abs(value - value.roundToInt()) < 0.01 -> "${value.roundToInt()} mm"
            abs(value * 10 - (value * 10).roundToInt()) < 0.05 -> String.format(Locale.US, "%.1f mm", value)
            else -> String.format(Locale.US, "%.2f mm", value)
        }
    }

    /**
     * EXIF Flash bitmask bit 0 indicates whether flash fired (e.g., 16 = off, 1/9/25/31 = fired).
     */
    fun formatFlash(rawFlash: Int?): Pair<String, Boolean>? {
        if (rawFlash == null || rawFlash < 0) return null
        val fired = (rawFlash and 0x1) == 1
        return if (fired) "Activado" to true else "Desactivado" to false
    }

    fun parseRationalOrDouble(raw: String?): Double? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val slash = text.indexOf('/')
        if (slash > 0 && slash < text.lastIndex) {
            val num = text.substring(0, slash).trim().toDoubleOrNull() ?: return null
            val den = text.substring(slash + 1).trim().toDoubleOrNull() ?: return null
            if (den == 0.0) return null
            return num / den
        }
        return text.toDoubleOrNull()
    }

    fun sanitizeHashtag(raw: String): String? {
        val normalized = raw
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9áéíóúñ]+"), "_")
            .trim('_')
        if (normalized.isEmpty()) return null
        return "#$normalized"
    }
}
