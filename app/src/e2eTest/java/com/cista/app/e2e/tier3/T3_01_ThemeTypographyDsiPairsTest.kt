package com.cista.app.e2e.tier3

import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.SyncState
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.RepoPaths
import com.cista.app.e2e.support.ThemeReflector
import com.cista.app.e2e.support.ThemeReflector.argbLong
import com.cista.app.ui.theme.WcagContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Tier 3 — Pairwise Cross-Feature Combinations: Themes × Typography × DSi Strip × Search × Index × Release.
 */
class T3_01_ThemeTypographyDsiPairsTest {

    @Test
    fun themeContrastAndDsiAlbumStripDateMilestonesPair() {
        // F-E2E-1 x F-E2E-3: Verify OLED & extended dateMilestone AAA contrast alongside Modo Mesa strip
        val config = CistaConfig(
            themePreset = CistaThemePreset.NOSTALGIA_DSI,
            albumDefaultViewMode = AlbumViewMode.MESA
        )
        assertEquals(AlbumViewMode.MESA, config.albumDefaultViewMode)

        val oled = ThemeReflector.findOledDarkScheme()
        assertNotNull(oled)
        assertTrue(WcagContrast.contrastRatio(oled!!.scheme.outline.argbLong(), oled.scheme.surface.argbLong()) >= 3.0)

        val extended = ThemeReflector.discoverExtendedColors()
        assertTrue(extended.isNotEmpty())
        for (snap in extended) {
            val fg = snap.colorTokens.entries.first { it.key.equals("dateMilestoneFg", ignoreCase = true) }.value
            val bg = snap.colorTokens.entries.first { it.key.equals("dateMilestoneBg", ignoreCase = true) }.value
            assertTrue("DateMilestone tile must satisfy >= 7.0 AAA contrast", WcagContrast.contrastRatio(fg, bg) >= 7.0)
        }

        val album = (0 until 12).map { i ->
            E2eFixtures.mediaItem(
                id = "dsi-$i",
                dateTaken = E2eFixtures.epochMillis(2025, 8, 24 + (i / 4), hour = 10 + (i % 4))
            )
        }
        val slots = AlbumStripBuilder.build(album, ZoneOffset.UTC)
        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals(3, milestones.size)
        assertEquals(listOf(4, 4, 4), milestones.map { it.itemCountOnDay })
        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
    }

    @Test
    fun legacyThemeMigrationAndBundledTabularTypographyPair() {
        // F-E2E-1 x F-E2E-2: Upgrading from v1.1.0 TERRACOTTA lands cleanly on EDITORIAL_CLAY with offline tnum fonts
        val migratedPreset = CistaThemePreset.fromStoredName("TERRACOTTA")
        assertEquals(CistaThemePreset.EDITORIAL_CLAY, migratedPreset)
        assertEquals("Arcilla Editorial", migratedPreset.displayName)

        val fontFiles = RepoPaths.mainFontDir.listFiles { f ->
            f.isFile && (f.extension == "ttf" || f.extension == "otf")
        }.orEmpty()
        assertTrue("Offline bundled fonts required after upgrade", fontFiles.size >= 4)

        val typeKt = File(RepoPaths.mainUiDir, "theme/Type.kt").readText(Charsets.UTF_8)
        assertTrue(typeKt.contains("R.font."))
        assertTrue(typeKt.contains("\"tnum\""))
    }

    @Test
    fun visualSearchCloudOnlyCloverFilterIntoDsiAlbumStripPair() {
        // F-E2E-8 x F-E2E-3: Search cloud-only CLOVER items and browse filtered album in Modo Mesa
        val now = E2eFixtures.epochMillis(2025, 8, 30, 12, 0)
        val library = listOf(
            E2eFixtures.mediaItem(
                "c1", localUri = null, syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = 1L, telegramFileId = "f1",
                dsiMark = DsiMark.CLOVER, dateTaken = E2eFixtures.epochMillis(2025, 8, 25, 9, 0)
            ),
            E2eFixtures.mediaItem(
                "c2", localUri = null, syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = 2L, telegramFileId = "f2",
                dsiMark = DsiMark.CLOVER, dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 15, 0)
            ),
            E2eFixtures.mediaItem(
                "c3", localUri = null, syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = 3L, telegramFileId = "f3",
                dsiMark = DsiMark.HEART, dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 16, 0)
            ),
            E2eFixtures.mediaItem(
                "l4", syncState = SyncState.LOCAL_ONLY,
                dsiMark = DsiMark.CLOVER, dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 17, 0)
            )
        )

        val filtered = VisualSearchEngine.filter(
            items = library,
            filters = AdvancedSearchFilters(onlyCloudOnly = true, dsiMark = DsiMark.CLOVER),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("c1", "c2"), filtered.map { it.id })

        val slots = AlbumStripBuilder.build(filtered, ZoneOffset.UTC)
        assertEquals(4, slots.size) // 2 days -> 2 milestones + 2 media slots
        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(3, AlbumStripBuilder.slotIndexForMediaIndex(slots, 1))
        assertEquals(1, AlbumStripBuilder.nextMediaIndex(0, filtered.size))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(1, filtered.size))
    }

    @Test
    fun multiBatchSortOrderAndMultiTimezoneDsiStripPair() {
        // F-E2E-4 x F-E2E-3: Virtual album ordered NEWEST_FIRST vs OLDEST_FIRST feeds Modo Mesa across UTC-4
        val caracas = ZoneId.of("America/Caracas")
        val items = listOf(
            E2eFixtures.mediaItem("t0", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 2, 30, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("t1", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 6, 30, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("t2", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 23, 0, zoneId = ZoneOffset.UTC))
        )
        val explicit = items.map { it.id }.toSet()

        val newestPlanned = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                explicitIds = explicit,
                sortOrder = BatchSortOrder.NEWEST_FIRST
            ),
            subBatchMaxFiles = 2
        ).flatMap { it.selectedItems }
        assertEquals(listOf("t2", "t1", "t0"), newestPlanned.map { it.id })

        val utcSlots = AlbumStripBuilder.build(newestPlanned, ZoneOffset.UTC)
        val caracasSlots = AlbumStripBuilder.build(newestPlanned, caracas)

        assertEquals(1, utcSlots.filterIsInstance<AlbumStripSlot.DateMilestone>().size)
        assertEquals(2, caracasSlots.filterIsInstance<AlbumStripSlot.DateMilestone>().size)
        assertEquals(caracasSlots.size, caracasSlots.map { it.slotKey }.toSet().size)
    }

    @Test
    fun dsiExclusiveMarksIndexCodecRoundTripAndSearchRequeryPair() {
        // F-E2E-8 x F-E2E-7: Exclusive DSi marks + legacy favorite survive gzip index and remain searchable
        val snapshot = CloudIndexSnapshot(
            generatedAt = E2eFixtures.epochMillis(2025, 8, 26, 20, 0),
            items = listOf(
                E2eFixtures.cloudIndexedMedia("i1", dsiMark = DsiMark.NONE.name, isFavorite = true),
                E2eFixtures.cloudIndexedMedia("i2", dsiMark = DsiMark.CLOVER.name, isFavorite = false),
                E2eFixtures.cloudIndexedMedia("i3", dsiMark = DsiMark.STAR.name, isFavorite = false)
            )
        )
        val restored = IndexCodec.decodeGzip(IndexCodec.encodeGzip(snapshot)).items.map { c ->
            E2eFixtures.mediaItem(
                id = c.id,
                fileName = c.fileName,
                localUri = null,
                syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = c.telegramMessageId,
                telegramFileId = c.telegramFileId,
                telegramThumbFileId = c.telegramThumbFileId,
                dsiMark = DsiMark.valueOf(c.dsiMark),
                isFavorite = c.isFavorite
            )
        }

        val hearts = VisualSearchEngine.filter(
            restored,
            AdvancedSearchFilters(dsiMark = DsiMark.HEART),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 27),
            zoneId = ZoneOffset.UTC
        )
        val stars = VisualSearchEngine.filter(
            restored,
            AdvancedSearchFilters(dsiMark = DsiMark.STAR),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 27),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("i1"), hearts.map { it.id })
        assertEquals(listOf("i3"), stars.map { it.id })
    }

    @Test
    fun antiAiSlopTypographyAndReleasePackagingContractsPair() {
        // F-E2E-2 x F-E2E-10: Bundled OFL fonts + zero .agents tracked + R8 release config align cleanly
        val fonts = RepoPaths.mainFontDir.listFiles { f -> f.isFile && f.extension == "ttf" }.orEmpty()
        assertTrue("Expected >= 2 bundled .ttf fonts for release APK", fonts.size >= 2)

        val gradle = RepoPaths.stripKotlinComments(RepoPaths.appBuildGradle.readText(Charsets.UTF_8))
        assertTrue(gradle.contains("versionName = \"1.2.0\""))
        assertTrue(Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(gradle))
        assertTrue(Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(gradle))

        val trackedAgents = RepoPaths.runProcess(listOf("git", "ls-files", ".agents"))
        assertEquals(0, trackedAgents.exitCode)
        assertTrue(trackedAgents.output.isBlank())

        if (!RepoPaths.isApkBinaryCheckSkipped() && RepoPaths.releaseApkFile.isFile) {
            val violations = RepoPaths.verifyLiveReleaseApk()
            assertTrue("Live APK verification failed:\n${violations.joinToString("\n")}", violations.isEmpty())
        }
    }
}
