package com.cista.app.e2e.tier2

import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.e2e.support.ThemeReflector
import com.cista.app.e2e.support.ThemeReflector.argbLong
import com.cista.app.ui.theme.WcagContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 2 — F-E2E-1: Theme Presets & WCAG Contrast Boundary, Corner Cases & Negative Inputs.
 */
class T2_01_ThemeAndWcagBoundaryTest {

    @Test
    fun wcagContrastDistinguishesExactAaPassAndFailThresholds() {
        // W3C AA normal text (4.5:1) boundary on white: #767676 passes (~4.54), #777777 fails (~4.48)
        val aaPass = WcagContrast.contrastRatio(0xFF767676L, 0xFFFFFFFFL)
        val aaFail = WcagContrast.contrastRatio(0xFF777777L, 0xFFFFFFFFL)
        assertTrue("#767676 on #FFFFFF ($aaPass) must pass >= 4.5", aaPass >= 4.5)
        assertTrue("#777777 on #FFFFFF ($aaFail) must fail < 4.5", aaFail < 4.5)

        // W3C AA non-text UI (3.0:1) boundary on white: #949494 passes (~3.03), #959595 fails (~2.99)
        val uiPass = WcagContrast.contrastRatio(0xFF949494L, 0xFFFFFFFFL)
        val uiFail = WcagContrast.contrastRatio(0xFF959595L, 0xFFFFFFFFL)
        assertTrue("#949494 on #FFFFFF ($uiPass) must pass >= 3.0", uiPass >= 3.0)
        assertTrue("#959595 on #FFFFFF ($uiFail) must fail < 3.0", uiFail < 3.0)

        // W3C AAA (7.0:1) boundary on white: #595959 passes (~7.00), #5A5A5A fails (~6.91)
        val aaaPass = WcagContrast.contrastRatio(0xFF595959L, 0xFFFFFFFFL)
        val aaaFail = WcagContrast.contrastRatio(0xFF5A5A5AL, 0xFFFFFFFFL)
        assertTrue("#595959 on #FFFFFF ($aaaPass) must pass >= 7.0", aaaPass >= 7.0)
        assertTrue("#5A5A5A on #FFFFFF ($aaaFail) must fail < 7.0", aaaFail < 7.0)
    }

    @Test
    fun wcagContrastIsSymmetricBoundedInOneToTwentyOneAndFiniteAcrossExtremeColors() {
        val samples = listOf(
            0xFF000000L, 0xFFFFFFFFL, 0xFF010101L, 0xFFFEFEFEL,
            0xFFB84F10L, 0xFFA84326L, 0xFF1E6B4BL, 0xFF1E5A8AL,
            0xFF5A6578L, 0xFF7F7F7FL
        )
        for (a in samples) {
            for (b in samples) {
                val ab = WcagContrast.contrastRatio(a, b)
                val ba = WcagContrast.contrastRatio(b, a)
                assertFalse("Contrast ratio must not be NaN", ab.isNaN())
                assertTrue("Ratio must be >= 1.0 (got $ab)", ab >= 1.0 - 1e-6)
                assertTrue("Ratio must be <= 21.0 (got $ab)", ab <= 21.0 + 1e-6)
                assertEquals("Contrast ratio must be commutative", ab, ba, 1e-6)
            }
        }
    }

    @Test
    fun fromStoredNameHandlesNullEmptyLowercaseWhitespaceAndUnknownGracefully() {
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName(null))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName(""))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName("   "))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName("terracotta"))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName("UNKNOWN_V99"))
        assertEquals(CistaThemePreset.EDITORIAL_CLAY, CistaThemePreset.fromStoredName("TERRACOTTA"))
    }

    @Test
    fun oledNightSchemeHasDistinctSurfaceContainerLadderAndHighTextContrast() {
        val oled = ThemeReflector.findOledDarkScheme()
        assertNotNull("Expected compiled OLED_NIGHT dark ColorScheme", oled)
        val s = oled!!.scheme

        assertEquals(0xFF000000L, s.background.argbLong())
        assertTrue(
            "OLED onBackground/background must be >= 7.0 for comfortable dark reading",
            WcagContrast.contrastRatio(s.onBackground.argbLong(), s.background.argbLong()) >= 7.0
        )
        assertTrue(
            "OLED onSurface/surface must pass AA >= 4.5",
            WcagContrast.contrastRatio(s.onSurface.argbLong(), s.surface.argbLong()) >= 4.5
        )
        assertTrue(
            "OLED surfaceContainerHigh must not equal outline color",
            s.surfaceContainerHigh.argbLong() != s.outline.argbLong()
        )
    }

    @Test
    fun configBudgetAndAppearanceModesStayWithinContractBounds() {
        val defaults = CistaConfig()
        assertTrue(
            "Default hdPreviewBudgetMb (${defaults.hdPreviewBudgetMb}) must be in 100..500",
            defaults.hdPreviewBudgetMb in 100..500
        )
        assertTrue(
            "Default gridColumns (${defaults.gridColumns}) must be in 2..5",
            defaults.gridColumns in 2..5
        )
        assertEquals(
            listOf(AppearanceMode.SYSTEM, AppearanceMode.LIGHT, AppearanceMode.DARK),
            AppearanceMode.entries
        )

        val minBudget = defaults.copy(hdPreviewBudgetMb = 100)
        val maxBudget = defaults.copy(hdPreviewBudgetMb = 500)
        assertEquals(100, minBudget.hdPreviewBudgetMb)
        assertEquals(500, maxBudget.hdPreviewBudgetMb)
    }

    @Test
    fun localReducedMotionExposesSafeDefaultBooleanOnJvm() {
        val defaultReducedMotion = ThemeReflector.readReducedMotionDefault()
        assertNotNull("LocalReducedMotion must resolve a default Boolean value", defaultReducedMotion)
        assertFalse("LocalReducedMotion default must be false unless OS disables animations", defaultReducedMotion!!)
    }
}
