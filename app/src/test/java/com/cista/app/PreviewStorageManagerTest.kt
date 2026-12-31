package com.cista.app

import android.content.Context
import android.content.ContextWrapper
import com.cista.app.data.media.PreviewStorageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PreviewStorageManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeStorageContext(
        private val noBackup: File,
        private val cache: File
    ) : ContextWrapper(null) {
        override fun getNoBackupFilesDir(): File = noBackup
        override fun getCacheDir(): File = cache
        override fun getApplicationContext(): Context = this
    }

    @Test
    fun evictsOldestFilesFirstUntilUnderBudget() {
        val noBackup = tempFolder.newFolder("noBackup")
        val cache = tempFolder.newFolder("cache")
        val manager = PreviewStorageManager(FakeStorageContext(noBackup, cache))

        val f1 = File(manager.hdPreviewsDir, "oldest.webp").apply {
            writeBytes(ByteArray(40))
            setLastModified(1_000L)
        }
        val f2 = File(manager.hdPreviewsDir, "middle.webp").apply {
            writeBytes(ByteArray(40))
            setLastModified(2_000L)
        }
        val f3 = File(manager.hdPreviewsDir, "newest.webp").apply {
            writeBytes(ByteArray(40))
            setLastModified(3_000L)
        }

        val evicted = manager.evictLruIfNeeded(manager.hdPreviewsDir, maxBytes = 85L)
        assertEquals(1, evicted)
        assertFalse(f1.exists())
        assertTrue(f2.exists())
        assertTrue(f3.exists())
        assertEquals(80L, manager.dirSizeBytes(manager.hdPreviewsDir))
    }

    @Test
    fun migratesLegacyThumbsWithoutClobberingExistingFiles() {
        val noBackup = tempFolder.newFolder("noBackup2")
        val cache = tempFolder.newFolder("cache2")
        val legacyDir = File(cache, "cista_thumbs").apply { mkdirs() }
        File(legacyDir, "a.jpg").writeText("legacy_a")
        File(legacyDir, "b.jpg").writeText("legacy_b")

        val destDir = File(noBackup, "cista_thumbs").apply { mkdirs() }
        File(destDir, "a.jpg").writeText("new_a")

        val manager = PreviewStorageManager(FakeStorageContext(noBackup, cache))
        assertEquals("new_a", File(manager.thumbsDir, "a.jpg").readText())
        assertEquals("legacy_b", File(manager.thumbsDir, "b.jpg").readText())
    }
}
