package com.cista.app.ui.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure-JVM WCAG 2.1 relative luminance and contrast-ratio calculator.
 */
object WcagContrast {

    fun relativeLuminance(argb: Long): Double {
        val r = ((argb ushr 16) and 0xFFL) / 255.0
        val g = ((argb ushr 8) and 0xFFL) / 255.0
        val b = (argb and 0xFFL) / 255.0
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun meetsAaText(fgArgb: Long, bgArgb: Long): Boolean = contrastRatio(fgArgb, bgArgb) >= 4.5

    fun meetsAaUi(fgArgb: Long, bgArgb: Long): Boolean = contrastRatio(fgArgb, bgArgb) >= 3.0

    fun meetsAaaText(fgArgb: Long, bgArgb: Long): Boolean = contrastRatio(fgArgb, bgArgb) >= 7.0

    private fun linearize(channel: Double): Double {
        return if (channel <= 0.03928) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }
    }
}
