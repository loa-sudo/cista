package com.cista.app.data.media

import android.content.Context
import java.io.File

/**
 * Manages persistent dual-tier local previews (under noBackupFilesDir so Android does not
 * evict them on low-cache pressure) and temporary full-resolution cloud downloads (cacheDir).
 */
class PreviewStorageManager(context: Context) {

    val thumbsDir: File = File(context.noBackupFilesDir, "cista_thumbs").apply { mkdirs() }
    val hdPreviewsDir: File = File(context.noBackupFilesDir, "cista_previews_hd").apply { mkdirs() }
    val cloudCacheDir: File = File(context.cacheDir, "cista_cloud_previews").apply { mkdirs() }

    private val legacyThumbsDir: File = File(context.cacheDir, "cista_thumbs")

    init {
        migrateLegacyThumbsIfPresent()
    }

    /**
     * Migrates legacy cacheDir/cista_thumbs files into persistent noBackupFilesDir/cista_thumbs
     * without overwriting any existing newer persistent file.
     */
    private fun migrateLegacyThumbsIfPresent() {
        if (!legacyThumbsDir.isDirectory) return
        val legacyFiles = legacyThumbsDir.listFiles { f -> f.isFile } ?: return
        for (src in legacyFiles) {
            val dest = File(thumbsDir, src.name)
            if (dest.exists()) {
                // Keep the existing persistent file; remove redundant legacy copy
                runCatching { src.delete() }
                continue
            }
            val moved = runCatching { src.renameTo(dest) }.getOrDefault(false)
            if (!moved) {
                runCatching {
                    src.copyTo(dest, overwrite = false)
                    dest.setLastModified(src.lastModified())
                    src.delete()
                }
            }
        }
        runCatching {
            if (legacyThumbsDir.listFiles().isNullOrEmpty()) {
                legacyThumbsDir.delete()
            }
        }
    }

    fun thumbFileFor(mediaId: String): File {
        thumbsDir.mkdirs()
        return File(thumbsDir, "${sanitizeKey(mediaId)}_thumb.jpg")
    }

    fun hdPreviewFileFor(mediaId: String): File {
        hdPreviewsDir.mkdirs()
        return File(hdPreviewsDir, "${sanitizeKey(mediaId)}_hd.webp")
    }

    fun cloudCacheFileFor(mediaId: String, fileName: String): File {
        cloudCacheDir.mkdirs()
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(cloudCacheDir, "${sanitizeKey(mediaId)}_$safeName")
    }

    /**
     * Evicts least-recently-used regular files in [dir] sorted ascending by [File.lastModified]
     * until total size is <= [maxBytes]. Returns the exact number of deleted files.
     */
    fun evictLruIfNeeded(dir: File, maxBytes: Long): Int {
        if (!dir.isDirectory) return 0
        val files = dir.listFiles { f -> f.isFile } ?: return 0
        if (files.isEmpty()) return 0

        if (maxBytes <= 0L) {
            var deleted = 0
            for (file in files) {
                if (file.delete()) deleted++
            }
            return deleted
        }

        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= maxBytes) return 0

        val sorted = files.sortedWith(compareBy<File>({ it.lastModified() }, { it.name }))
        var deleted = 0
        for (file in sorted) {
            if (totalBytes <= maxBytes) break
            val len = file.length()
            if (file.delete()) {
                totalBytes -= len
                deleted++
            }
        }
        return deleted
    }

    fun dirSizeBytes(dir: File): Long {
        if (!dir.isDirectory) return 0L
        return dir.listFiles { f -> f.isFile }?.sumOf { it.length() } ?: 0L
    }

    fun touch(file: File) {
        if (file.exists()) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
        }
    }

    fun clearCloudCache(): Long {
        return clearDirectory(cloudCacheDir)
    }

    fun clearHdPreviews(): Long {
        return clearDirectory(hdPreviewsDir)
    }

    private fun clearDirectory(dir: File): Long {
        if (!dir.isDirectory) return 0L
        var freed = 0L
        dir.listFiles { f -> f.isFile }?.forEach { file ->
            val len = file.length()
            if (file.delete()) {
                freed += len
            }
        }
        return freed
    }

    private fun sanitizeKey(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }

    companion object {
        const val DEFAULT_CLOUD_CACHE_CAP_BYTES: Long = 500L * 1024L * 1024L // 500 MB
    }
}
