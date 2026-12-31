package com.cista.app.e2e.tier1

import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.JvmStorageContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Tier 1 — F-E2E-6: Cloud-Only Previews & LRU Cache Budget Feature Coverage.
 */
class T1_06_CloudOnlyPreviewsAndLruTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun previewStorageDirectoriesIsolatePersistentNoBackupFromVolatileCache() {
        val ctx = JvmStorageContext(tempFolder.newFolder("storage_dirs"))
        val manager = PreviewStorageManager(ctx)

        assertEquals(File(ctx.noBackupDirRoot, "cista_thumbs").canonicalFile, manager.thumbsDir.canonicalFile)
        assertEquals(File(ctx.noBackupDirRoot, "cista_previews_hd").canonicalFile, manager.hdPreviewsDir.canonicalFile)
        assertEquals(File(ctx.cacheDirRoot, "cista_cloud_previews").canonicalFile, manager.cloudCacheDir.canonicalFile)

        assertTrue("thumbsDir must exist under noBackupFilesDir", manager.thumbsDir.isDirectory)
        assertTrue("hdPreviewsDir must exist under noBackupFilesDir", manager.hdPreviewsDir.isDirectory)
        assertTrue("cloudCacheDir must exist under cacheDir", manager.cloudCacheDir.isDirectory)

        assertFalse(
            "thumbsDir must NOT live inside volatile cacheDir",
            manager.thumbsDir.canonicalPath.startsWith(ctx.cacheDirRoot.canonicalPath)
        )
        assertFalse(
            "hdPreviewsDir must NOT live inside volatile cacheDir",
            manager.hdPreviewsDir.canonicalPath.startsWith(ctx.cacheDirRoot.canonicalPath)
        )
    }

    @Test
    fun evictLruIfNeededDeletesOldestFilesFirstUntilWithinCap() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_oldest"))
        val manager = PreviewStorageManager(ctx)
        val dir = manager.hdPreviewsDir
        val baseTime = 1_750_000_000_000L

        val files = (0 until 5).map { idx ->
            File(dir, "preview_$idx.webp").apply {
                writeBytes(ByteArray(10_000) { idx.toByte() })
                assertTrue(setLastModified(baseTime + idx * 10_000L))
            }
        }

        // 5 x 10 KB = 50 KB; cap at 25 KB -> must evict oldest 3 files (0, 1, 2), leaving 3 & 4 (20 KB)
        val evicted = manager.evictLruIfNeeded(dir, 25_000L)
        assertEquals(3, evicted)
        assertFalse(files[0].exists())
        assertFalse(files[1].exists())
        assertFalse(files[2].exists())
        assertTrue(files[3].exists())
        assertTrue(files[4].exists())
        val remainingBytes = dir.listFiles()?.sumOf { it.length() } ?: 0L
        assertTrue("Remaining bytes ($remainingBytes) must be <= 25000", remainingBytes <= 25_000L)
    }

    @Test
    fun evictLruIfNeededPreservesRecentlyTouchedFileOverUnaccessedPeer() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_touch"))
        val manager = PreviewStorageManager(ctx)
        val dir = manager.hdPreviewsDir
        val baseTime = 1_750_100_000_000L

        val f0 = File(dir, "p0.webp").apply {
            writeBytes(ByteArray(10_000) { 1 })
            setLastModified(baseTime)
        }
        val f1 = File(dir, "p1.webp").apply {
            writeBytes(ByteArray(10_000) { 2 })
            setLastModified(baseTime + 10_000L)
        }
        val f2 = File(dir, "p2.webp").apply {
            writeBytes(ByteArray(10_000) { 3 })
            setLastModified(baseTime + 20_000L)
        }

        // User views f0 again -> promote f0 to most-recently-used
        assertTrue(f0.setLastModified(baseTime + 60_000L))

        val evicted = manager.evictLruIfNeeded(dir, 20_000L)
        assertEquals(1, evicted)
        assertTrue("Recently viewed f0 must survive LRU eviction", f0.exists())
        assertFalse("Unaccessed oldest f1 must be evicted", f1.exists())
        assertTrue("Newer f2 must survive", f2.exists())
    }

    @Test
    fun evictLruIfNeededReturnsZeroAndPreservesAllFilesWhenUnderBudget() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_under"))
        val manager = PreviewStorageManager(ctx)
        val dir = manager.hdPreviewsDir
        val baseTime = 1_750_200_000_000L

        val files = (0 until 3).map { idx ->
            File(dir, "keep_$idx.webp").apply {
                writeBytes(ByteArray(4_096) { idx.toByte() })
                setLastModified(baseTime + idx * 10_000L)
            }
        }

        val evicted = manager.evictLruIfNeeded(dir, 100_000L)
        assertEquals(0, evicted)
        assertTrue(files.all { it.exists() })
    }

    @Test
    fun legacyCacheThumbsMigrateToPersistentNoBackupDirectoryOnInit() {
        val ctx = JvmStorageContext(tempFolder.newFolder("legacy_migration"))
        val legacyDir = File(ctx.cacheDirRoot, "cista_thumbs").apply { mkdirs() }
        val payloadA = E2eFixtures.deterministicBytes(2_048, seed = 0x1061L)
        val payloadB = E2eFixtures.deterministicBytes(3_072, seed = 0x1062L)
        File(legacyDir, "media_a.jpg").writeBytes(payloadA)
        File(legacyDir, "media_b.jpg").writeBytes(payloadB)

        val manager = PreviewStorageManager(ctx)
        val migratedA = File(manager.thumbsDir, "media_a.jpg")
        val migratedB = File(manager.thumbsDir, "media_b.jpg")

        assertTrue("Legacy media_a.jpg must migrate to noBackupFilesDir/cista_thumbs", migratedA.isFile)
        assertTrue("Legacy media_b.jpg must migrate to noBackupFilesDir/cista_thumbs", migratedB.isFile)
        assertArrayEquals(payloadA, migratedA.readBytes())
        assertArrayEquals(payloadB, migratedB.readBytes())
    }

    @Test
    fun cloudOnlyMediaEntityRetainsDualTierPreviewPathsAndConfigDefaultBudget() {
        val cfg = CistaConfig()
        assertTrue(cfg.hdCloudPreviewsEnabled)
        assertEquals(300, cfg.hdPreviewBudgetMb)

        val ctx = JvmStorageContext(tempFolder.newFolder("cloud_only_entity"))
        val manager = PreviewStorageManager(ctx)
        val thumbFile = File(manager.thumbsDir, "photo-1.jpg").apply { writeBytes(ByteArray(12_000)) }
        val hdFile = File(manager.hdPreviewsDir, "photo-1.webp").apply { writeBytes(ByteArray(62_000)) }

        val freed = E2eFixtures.mediaItem(
            id = "photo-1",
            localUri = null,
            mediaStoreId = null,
            syncState = SyncState.CLOUD_ONLY,
            telegramMessageId = 5501L,
            telegramFileId = "BQACAgIAAxkBA_5501",
            telegramThumbFileId = "AAMCAgADGQE_5501",
            localThumbPath = thumbFile.absolutePath,
            localHdPreviewPath = hdFile.absolutePath,
            verifiedAt = E2eFixtures.epochMillis(2025, 8, 26, 19, 0)
        )

        assertFalse(freed.hasLocalCopy)
        assertTrue(freed.isInCloud)
        assertEquals(SyncState.CLOUD_ONLY, freed.syncState)
        assertEquals("AAMCAgADGQE_5501", freed.telegramThumbFileId)
        assertTrue(File(freed.localThumbPath!!).isFile)
        assertTrue(File(freed.localHdPreviewPath!!).isFile)
    }
}
