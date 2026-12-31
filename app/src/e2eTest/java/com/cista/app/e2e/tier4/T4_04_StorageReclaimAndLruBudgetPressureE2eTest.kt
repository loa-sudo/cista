package com.cista.app.e2e.tier4

import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.JvmStorageContext
import com.cista.app.e2e.support.RoomMigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/**
 * Tier 4 — End-to-End Application Journey #4:
 * Low-storage device reclaiming space on 120 backed-up photos, exercising dual-tier persistent
 * previews in `noBackupFilesDir`, LRU budget eviction under heavy viewing pressure, bulk DAO
 * transition, and `CLOUD_ONLY` visual search continuity.
 */
class T4_04_StorageReclaimAndLruBudgetPressureE2eTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun storageReclaimAndLruBudgetPressurePreservesThumbsAndCloudSearch() = runTest {
        val ctx = JvmStorageContext(tempFolder.newFolder("reclaim_storage"))
        val storage = PreviewStorageManager(ctx)
        val baseTime = 1_754_000_000_000L

        // 1. Create 120 backed-up photos with persistent 320px thumbs + crisp ~900px WebP previews
        val backedUpItems = (0 until 120).map { i ->
            val thumb = File(storage.thumbsDir, "photo_$i.jpg").apply {
                writeBytes(ByteArray(4_096) { (i % 127).toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
            val hd = File(storage.hdPreviewsDir, "photo_$i.webp").apply {
                writeBytes(ByteArray(20_000) { (i % 127).toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
            E2eFixtures.mediaItem(
                id = "reclaim-$i",
                fileName = "IMG_RECLAIM_$i.jpg",
                sizeBytes = 5L * 1024L * 1024L,
                syncState = SyncState.BACKED_UP,
                telegramMessageId = 40_000L + i,
                telegramFileId = "DOC_R_$i",
                telegramThumbFileId = "TH_R_$i",
                localThumbPath = thumb.absolutePath,
                localHdPreviewPath = hd.absolutePath,
                dsiMark = if (i % 10 == 0) DsiMark.HEART else DsiMark.NONE,
                dominantColor = DominantColorBucket.BLUE.name,
                aiLabelsCsv = "playa,mar",
                verifiedAt = baseTime + i * 10_000L
            )
        }

        // 2. Free Up Space via chunked bulk DAO method (all 120 items -> CLOUD_ONLY)
        val daoRecorder = RoomMigrationHarness.ChunkedMediaDaoRecorder()
        val idsToFree = backedUpItems.map { it.id }
        daoRecorder.dao.markLocalFreedBatch(idsToFree)
        assertEquals(idsToFree, daoRecorder.calls.flatMap { it.ids })

        val cloudOnlyItems = backedUpItems.map {
            it.copy(localUri = null, mediaStoreId = null, syncState = SyncState.CLOUD_ONLY)
        }
        assertTrue(cloudOnlyItems.all { !it.hasLocalCopy && it.isInCloud })

        // 3. User frequently views photo_0 and photo_5 -> promote them to MRU
        val favHd0 = File(storage.hdPreviewsDir, "photo_0.webp")
        val favHd5 = File(storage.hdPreviewsDir, "photo_5.webp")
        val newestMtime = baseTime + 200 * 10_000L
        assertTrue(favHd0.setLastModified(newestMtime + 10_000L))
        assertTrue(favHd5.setLastModified(newestMtime + 20_000L))

        // 4. Simulate full-res cloud viewer downloads into volatile cloudCacheDir
        repeat(10) { i ->
            File(storage.cloudCacheDir, "full_dl_$i.jpg").apply {
                writeBytes(ByteArray(50_000) { i.toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
        }

        // 5. Enforce LRU caps: 500 KB on HD previews (25 files x 20 KB) and 150 KB on volatile cloud cache (3 files)
        val evictedCloud = storage.evictLruIfNeeded(storage.cloudCacheDir, 150_000L)
        assertEquals(7, evictedCloud)
        assertEquals(3, storage.cloudCacheDir.listFiles().orEmpty().size)

        val evictedHd = storage.evictLruIfNeeded(storage.hdPreviewsDir, 500_000L)
        assertEquals(95, evictedHd)
        assertEquals(25, storage.hdPreviewsDir.listFiles().orEmpty().size)
        assertTrue(storage.hdPreviewsDir.listFiles().orEmpty().sumOf { it.length() } <= 500_000L)

        // Recently viewed photo_0 and photo_5 survived; unaccessed old photo_1 was evicted cleanly
        assertTrue("Recently viewed photo_0 HD preview must survive LRU", favHd0.isFile)
        assertTrue("Recently viewed photo_5 HD preview must survive LRU", favHd5.isFile)
        assertFalse("Old unaccessed photo_1 HD preview must be evicted", File(storage.hdPreviewsDir, "photo_1.webp").exists())

        // ALL 120 persistent 320px thumbs survive intact in noBackupFilesDir/cista_thumbs
        assertEquals(120, storage.thumbsDir.listFiles().orEmpty().size)

        // 6. Visual search still discovers all 120 CLOUD_ONLY items and all 12 HEART items
        val allCloudFound = VisualSearchEngine.filter(
            items = cloudOnlyItems,
            filters = AdvancedSearchFilters(onlyCloudOnly = true, query = "playa"),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 27),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(120, allCloudFound.size)

        val heartsFound = VisualSearchEngine.filter(
            items = cloudOnlyItems,
            filters = AdvancedSearchFilters(onlyCloudOnly = true, dsiMark = DsiMark.HEART),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 27),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(12, heartsFound.size)
    }
}
