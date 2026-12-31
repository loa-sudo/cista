package com.cista.app.e2e.tier1

import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.e2e.support.ThemeReflector
import com.cista.app.e2e.support.ThemeReflector.argbLong
import com.cista.app.ui.theme.LocalCistaExtendedColors
import com.cista.app.ui.theme.LocalReducedMotion
import com.cista.app.ui.theme.WcagContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 1 — F-E2E-1: Theme Presets & WCAG 2.1 AA Contrast Feature Coverage.
 */
class T1_01_ThemePresetsAndWcagTest {

    @Test
    fun allSevenThemePresetsMatchNamesAndAccentHexContract() {
        val entries = CistaThemePreset.entries
        assertEquals("Cista v1.2.0 must expose exactly 7 theme presets", 7, entries.size)

        val expected = mapOf(
            CistaThemePreset.STUDIO_NEUTRAL to ("Estudio Neutro" to 0xFFB84F10L),
            CistaThemePreset.NOSTALGIA_DSI to ("Nostalgia DSi" to 0xFFB84F10L),
            CistaThemePreset.EDITORIAL_CLAY to ("Arcilla Editorial" to 0xFFA84326L),
            CistaThemePreset.DRAGONFLY_FOREST to ("Bosque Libélula" to 0xFF1E6B4BL),
            CistaThemePreset.OLED_NIGHT to ("Noche OLED" to 0xFF000000L),
            CistaThemePreset.OCEAN_SLATE to ("Océano Pizarra" to 0xFF1E5A8AL),
            CistaThemePreset.MATERIAL_YOU to ("Material You" to 0xFF5A6578L)
        )
        for ((preset, pair) in expected) {
            assertEquals("Display name mismatch for $preset", pair.first, preset.displayName)
            assertEquals("Accent hex mismatch for $preset", pair.second, preset.accentHex)
        }
    }

    @Test
    fun defaultConfigUsesStudioNeutralThemeAndMesaViewMode() {
        val defaults = CistaConfig()
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, defaults.themePreset)
        assertEquals(AlbumViewMode.MESA, defaults.albumDefaultViewMode)
        assertTrue(defaults.hdCloudPreviewsEnabled)
        assertEquals(300, defaults.hdPreviewBudgetMb)
        assertTrue(defaults.mesaBackdropTextureEnabled)
    }

    @Test
    fun legacyTerracottaPresetMigratesGracefullyToEditorialClay() {
        assertEquals(
            CistaThemePreset.EDITORIAL_CLAY,
            CistaThemePreset.fromStoredName("TERRACOTTA")
        )
        for (preset in CistaThemePreset.entries) {
            assertEquals(
                "Stored preset ${preset.name} must round-trip",
                preset,
                CistaThemePreset.fromStoredName(preset.name)
            )
        }
    }

    @Test
    fun wcagContrastRatioMatchesW3cReferenceVectors() {
        // Pure black on pure white == 21.0
        assertEquals(21.0, WcagContrast.contrastRatio(0xFF000000L, 0xFFFFFFFFL), 0.01)
        // Symmetry: white on black == 21.0
        assertEquals(21.0, WcagContrast.contrastRatio(0xFFFFFFFFL, 0xFF000000L), 0.01)
        // Identical color == 1.0
        assertEquals(1.0, WcagContrast.contrastRatio(0xFF808080L, 0xFF808080L), 0.001)
        // Pure red on white == ~3.998 (validates 0.2126 R luminance weight)
        assertEquals(3.998, WcagContrast.contrastRatio(0xFFFF0000L, 0xFFFFFFFFL), 0.03)
        // Relative luminance ordering: green > red > blue on pure black
        val greenRatio = WcagContrast.contrastRatio(0xFF00FF00L, 0xFF000000L)
        val redRatio = WcagContrast.contrastRatio(0xFFFF0000L, 0xFF000000L)
        val blueRatio = WcagContrast.contrastRatio(0xFF0000FFL, 0xFF000000L)
        assertTrue("Green ($greenRatio) must exceed red ($redRatio)", greenRatio > redRatio)
        assertTrue("Red ($redRatio) must exceed blue ($blueRatio)", redRatio > blueRatio)
    }

    @Test
    fun allStaticAndResolvedThemeColorSchemesPassWcagAaRequirements() {
        val staticSchemes = ThemeReflector.discoverStaticColorSchemes()
        val resolvedSchemes = ThemeReflector.discoverResolvedPresetSchemes()
        val allSchemes = ThemeReflector.discoverAllColorSchemes()

        assertTrue(
            "Anti-vacuous guard: expected >= 11 static ColorSchemes or 14 resolved schemes " +
                "(found static=${staticSchemes.size}, resolved=${resolvedSchemes.size})",
            staticSchemes.size >= 11 || resolvedSchemes.size >= 14
        )

        val failures = mutableListOf<String>()
        for (named in allSchemes) {
            val s = named.scheme
            checkRatio(failures, named.name, "onPrimary/primary", s.onPrimary.argbLong(), s.primary.argbLong(), 4.5)
            checkRatio(failures, named.name, "onBackground/background", s.onBackground.argbLong(), s.background.argbLong(), 4.5)
            checkRatio(failures, named.name, "onSurface/surface", s.onSurface.argbLong(), s.surface.argbLong(), 4.5)
            checkRatio(failures, named.name, "onSurfaceVariant/surfaceVariant", s.onSurfaceVariant.argbLong(), s.surfaceVariant.argbLong(), 4.5)
            checkRatio(failures, named.name, "onSurfaceVariant/surfaceContainer", s.onSurfaceVariant.argbLong(), s.surfaceContainer.argbLong(), 4.5)
            checkRatio(failures, named.name, "outline/surface", s.outline.argbLong(), s.surface.argbLong(), 3.0)
            checkRatio(failures, named.name, "onPrimaryContainer/primaryContainer", s.onPrimaryContainer.argbLong(), s.primaryContainer.argbLong(), 4.5)
            checkRatio(failures, named.name, "onError/error", s.onError.argbLong(), s.error.argbLong(), 4.5)
        }

        assertTrue(
            "WCAG 2.1 AA violations across compiled Cista themes:\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    @Test
    fun extendedColorsPassDateMilestoneAaaAndStickerAndSyncBadgeAa() {
        assertNotNull("LocalCistaExtendedColors must be exposed", LocalCistaExtendedColors)
        assertNotNull("LocalReducedMotion must be exposed", LocalReducedMotion)

        val snapshots = ThemeReflector.discoverExtendedColors()
        assertTrue(
            "Must discover at least 1 LocalCistaExtendedColors instance (found ${snapshots.size})",
            snapshots.isNotEmpty()
        )

        val failures = mutableListOf<String>()
        var verifiedMilestoneCount = 0
        var verifiedSemanticPairs = 0

        for (snap in snapshots) {
            val tokens = snap.colorTokens
            val milestoneFg = tokens.entries.firstOrNull { it.key.equals("dateMilestoneFg", ignoreCase = true) }?.value
            val milestoneBg = tokens.entries.firstOrNull { it.key.equals("dateMilestoneBg", ignoreCase = true) }?.value
            assertNotNull("${snap.sourceName} missing dateMilestoneFg token (keys=${tokens.keys})", milestoneFg)
            assertNotNull("${snap.sourceName} missing dateMilestoneBg token (keys=${tokens.keys})", milestoneBg)

            val milestoneRatio = WcagContrast.contrastRatio(milestoneFg!!, milestoneBg!!)
            if (milestoneRatio < 7.0) {
                failures.add("${snap.sourceName} dateMilestoneFg/dateMilestoneBg = %.2f (< 7.0 AAA)".format(milestoneRatio))
            }
            verifiedMilestoneCount++

            val pairs = discoverForegroundBackgroundPairs(tokens)
            for ((label, fgBg) in pairs) {
                if (label.equals("dateMilestone", ignoreCase = true)) continue
                val ratio = WcagContrast.contrastRatio(fgBg.first, fgBg.second)
                if (ratio < 4.5) {
                    failures.add("${snap.sourceName} $label = %.2f (< 4.5 AA)".format(ratio))
                }
                verifiedSemanticPairs++
            }
        }

        assertTrue("Expected at least 1 verified dateMilestone AAA pair", verifiedMilestoneCount >= 1)
        assertTrue(
            "Anti-vacuous guard: expected >= 3 DSi sticker/sync badge fg/bg pairs in LocalCistaExtendedColors " +
                "(verified $verifiedSemanticPairs across ${snapshots.map { it.sourceName }})",
            verifiedSemanticPairs >= 3
        )
        assertTrue(
            "LocalCistaExtendedColors WCAG failures:\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    @Test
    fun oledNightDarkPaletteUsesPureBlackBackgroundWithVisibleBorders() {
        val oled = ThemeReflector.findOledDarkScheme()
        assertNotNull("Must discover OLED_NIGHT dark ColorScheme", oled)
        val s = oled!!.scheme

        assertEquals(
            "OLED_NIGHT background must be pure AMOLED black #000000",
            0xFF000000L,
            s.background.argbLong()
        )
        val outlineOnSurface = WcagContrast.contrastRatio(s.outline.argbLong(), s.surface.argbLong())
        val outlineOnBg = WcagContrast.contrastRatio(s.outline.argbLong(), s.background.argbLong())
        assertTrue("OLED outline/surface ($outlineOnSurface) must be >= 3.0", outlineOnSurface >= 3.0)
        assertTrue("OLED outline/background ($outlineOnBg) must be >= 3.0", outlineOnBg >= 3.0)
    }

    private fun checkRatio(
        failures: MutableList<String>,
        schemeName: String,
        pairName: String,
        fg: Long,
        bg: Long,
        minRatio: Double
    ) {
        val ratio = WcagContrast.contrastRatio(fg, bg)
        if (ratio < minRatio) {
            failures.add(
                "$schemeName $pairName: ratio=%.2f < %.1f (fg=#%08X, bg=#%08X)".format(
                    ratio, minRatio, fg, bg
                )
            )
        }
    }

    private fun discoverForegroundBackgroundPairs(tokens: Map<String, Long>): Map<String, Pair<Long, Long>> {
        val found = linkedMapOf<String, Pair<Long, Long>>()
        val fgSuffixes = listOf("Fg", "Foreground", "Icon", "Content", "Text")
        val bgSuffixes = listOf("Bg", "Background", "Container")

        for ((key, fgVal) in tokens) {
            for (fgSuf in fgSuffixes) {
                if (key.endsWith(fgSuf) && key.length > fgSuf.length) {
                    val stem = key.removeSuffix(fgSuf)
                    for (bgSuf in bgSuffixes) {
                        val bgKey = stem + bgSuf
                        val bgVal = tokens[bgKey]
                        if (bgVal != null && stem !in found) {
                            found[stem] = fgVal to bgVal
                        }
                    }
                }
            }
            if (key.startsWith("on") && key.length > 2 && key[2].isUpperCase()) {
                val base = key.substring(2).replaceFirstChar { it.lowercaseChar() }
                val bgVal = tokens[base]
                if (bgVal != null && base !in found) {
                    found[base] = fgVal to bgVal
                }
            }
        }
        return found
    }
}
