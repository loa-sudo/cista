package com.cista.app.e2e.tier2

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
 * Tier 2 — F-E2E-6: Preview Storage & LRU Cache Budget Boundary & Negative Robustness.
 */
class T2_06_PreviewStorageLruBoundaryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun evictLruOnMissingOrEmptyDirectoryReturnsZeroWithoutThrowing() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_empty"))
        val manager = PreviewStorageManager(ctx)

        val missingDir = File(tempFolder.root, "does_not_exist_dir")
        assertFalse(missingDir.exists())
        assertEquals(0, manager.evictLruIfNeeded(missingDir, 1024L))

        val emptyDir = tempFolder.newFolder("truly_empty")
        assertEquals(0, manager.evictLruIfNeeded(emptyDir, 1024L))
    }

    @Test
    fun evictLruWithZeroByteBudgetDeletesAllFilesCleanly() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_zero_cap"))
        val manager = PreviewStorageManager(ctx)
        val dir = manager.hdPreviewsDir
        val baseTime = 1_751_000_000_000L

        repeat(4) { i ->
            File(dir, "z_$i.webp").apply {
                writeBytes(ByteArray(2_048) { i.toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
        }

        val evicted = manager.evictLruIfNeeded(dir, 0L)
        assertEquals(4, evicted)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun evictLruAtExactBudgetBoundaryEvictsZeroFiles() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_exact_cap"))
        val manager = PreviewStorageManager(ctx)
        val dir = manager.hdPreviewsDir
        val baseTime = 1_751_100_000_000L

        val files = (0 until 3).map { i ->
            File(dir, "exact_$i.webp").apply {
                writeBytes(ByteArray(10_000) { i.toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
        }

        val evicted = manager.evictLruIfNeeded(dir, 30_000L)
        assertEquals("Total size == maxBytes must evict 0 files", 0, evicted)
        assertTrue(files.all { it.isFile })
    }

    @Test
    fun evictLruWithSingleFileLargerThanBudgetEvictsWithoutInfiniteLoop() {
        val ctx = JvmStorageContext(tempFolder.newFolder("lru_single_oversize"))
        val manager = PreviewStorageManager(ctx)
        val dir = manager.cloudCacheDir
        val oversizedFile = File(dir, "big_clip.mp4").apply {
            writeBytes(ByteArray(50_000) { 0x42 })
            setLastModified(1_751_200_000_000L)
        }

        val evicted = manager.evictLruIfNeeded(dir, 10_000L)
        assertEquals(1, evicted)
        assertFalse(oversizedFile.exists())
        assertEquals(0, manager.evictLruIfNeeded(dir, 10_000L))
    }

    @Test
    fun legacyThumbMigrationDoesNotClobberNewerExistingNoBackupFile() {
        val ctx = JvmStorageContext(tempFolder.newFolder("legacy_no_clobber"))
        val legacyDir = File(ctx.cacheDirRoot, "cista_thumbs").apply { mkdirs() }
        val persistentDir = File(ctx.noBackupDirRoot, "cista_thumbs").apply { mkdirs() }

        val oldBytes = "OLD_LEGACY_THUMB".toByteArray()
        val newBytes = "NEWER_PERSISTENT_THUMB_V120".toByteArray()

        File(legacyDir, "shared_id.jpg").apply {
            writeBytes(oldBytes)
            setLastModified(1_750_000_000_000L)
        }
        File(persistentDir, "shared_id.jpg").apply {
            writeBytes(newBytes)
            setLastModified(1_755_000_000_000L)
        }

        val manager = PreviewStorageManager(ctx)
        val finalFile = File(manager.thumbsDir, "shared_id.jpg")
        assertTrue(finalFile.isFile)
        assertArrayEquals(
            "Existing persistent thumb must not be overwritten by older legacy cache file",
            newBytes,
            finalFile.readBytes()
        )
    }

    @Test
    fun staleOrDeletedLocalPreviewPathsAreCleanlyDetectableOnCloudOnlyItems() {
        val ctx = JvmStorageContext(tempFolder.newFolder("stale_preview"))
        val manager = PreviewStorageManager(ctx)
        val hdFile = File(manager.hdPreviewsDir, "evicted_item.webp").apply {
            writeBytes(ByteArray(32_000))
            setLastModified(1_750_000_000_000L)
        }
        val item = E2eFixtures.mediaItem(
            id = "evicted_item",
            localUri = null,
            syncState = SyncState.CLOUD_ONLY,
            telegramMessageId = 8001L,
            telegramFileId = "DOC_8001",
            telegramThumbFileId = "THUMB_8001",
            localHdPreviewPath = hdFile.absolutePath
        )

        assertTrue(File(item.localHdPreviewPath!!).exists())
        assertEquals(1, manager.evictLruIfNeeded(manager.hdPreviewsDir, 0L))
        assertFalse("Deleted HD preview path must be detectable as stale", File(item.localHdPreviewPath!!).exists())
        assertTrue("Cloud item remains backed up with Telegram thumbnail fallback", item.isInCloud && !item.telegramThumbFileId.isNullOrBlank())
    }
}
