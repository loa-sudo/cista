package com.cista.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.ui.theme.WcagContrast
import com.cista.app.ui.theme.colorSchemeForPreset
import com.cista.app.ui.theme.extendedColorsForPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WcagContrastTest {

    private fun Color.argb(): Long = toArgb().toLong() and 0xFFFFFFFFL

    @Test
    fun allSevenPresetsPassWcagAaAndOledContracts() {
        for (preset in CistaThemePreset.entries) {
            for (dark in listOf(false, true)) {
                val label = "${preset.name}/${if (dark) "dark" else "light"}"
                val s = colorSchemeForPreset(preset, dark)
                assertTrue("$label onPrimary/primary", WcagContrast.contrastRatio(s.onPrimary.argb(), s.primary.argb()) >= 4.5)
                assertTrue("$label onBackground/background", WcagContrast.contrastRatio(s.onBackground.argb(), s.background.argb()) >= 4.5)
                assertTrue("$label onSurface/surface", WcagContrast.contrastRatio(s.onSurface.argb(), s.surface.argb()) >= 4.5)
                assertTrue("$label onSurfaceVariant/surfaceVariant", WcagContrast.contrastRatio(s.onSurfaceVariant.argb(), s.surfaceVariant.argb()) >= 4.5)
                assertTrue("$label onSurfaceVariant/surfaceContainer", WcagContrast.contrastRatio(s.onSurfaceVariant.argb(), s.surfaceContainer.argb()) >= 4.5)
                assertTrue("$label onPrimaryContainer/primaryContainer", WcagContrast.contrastRatio(s.onPrimaryContainer.argb(), s.primaryContainer.argb()) >= 4.5)
                assertTrue("$label onError/error", WcagContrast.contrastRatio(s.onError.argb(), s.error.argb()) >= 4.5)
                assertTrue("$label outline/surface", WcagContrast.contrastRatio(s.outline.argb(), s.surface.argb()) >= 3.0)

                val ext = extendedColorsForPreset(preset, dark)
                assertTrue("$label dateMilestone AAA", WcagContrast.contrastRatio(ext.dateMilestoneFg.argb(), ext.dateMilestoneBg.argb()) >= 7.0)
                assertTrue("$label timestampRibbon AA", WcagContrast.contrastRatio(ext.timestampRibbonFg.argb(), ext.timestampRibbonBg.argb()) >= 4.5)
            }
        }

        val oled = colorSchemeForPreset(CistaThemePreset.OLED_NIGHT, true)
        assertEquals(0xFF000000L, oled.background.argb())
        assertTrue(WcagContrast.contrastRatio(oled.onBackground.argb(), oled.background.argb()) >= 7.0)
        assertTrue(WcagContrast.contrastRatio(oled.outline.argb(), oled.background.argb()) >= 3.0)
        assertEquals(0f, extendedColorsForPreset(CistaThemePreset.OLED_NIGHT, true).backdropGrainAlpha, 0f)
    }
}
