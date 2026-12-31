package com.cista.app.e2e.tier3

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.CistaDatabase
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.VirtualAlbumSummary
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.CloudIndexedAlbum
import com.cista.app.data.telegram.CloudIndexedAlbumLink
import com.cista.app.data.telegram.CloudIndexedChunk
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.JvmStorageContext
import com.cista.app.e2e.support.RepoPaths
import com.cista.app.e2e.support.RoomMigrationHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/**
 * Tier 3 — Pairwise Cross-Feature Combinations: Cloud Restore × Index Checkpointing × Preview Isolation × Room v3 × Privacy × ProGuard.
 */
class T3_03_CloudRestoreIndexMigrationPairsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun indexCodecRestoreAndCloudOnlyDownloadBatchPlannerPair() {
        // F-E2E-7 x F-E2E-4: Fresh install decodes gzip index and plans DOWNLOAD only for items missing locally
        val indexed = (0 until 15).map { i ->
            E2eFixtures.cloudIndexedMedia(
                id = "cloud-$i",
                fileName = if (i == 0) "movie_4k.mp4" else "IMG_$i.jpg",
                mimeType = if (i == 0) "video/mp4" else "image/jpeg",
                mediaType = if (i == 0) MediaType.VIDEO.name else MediaType.PHOTO.name,
                sizeBytes = if (i == 0) 38L * 1024L * 1024L else 3L * 1024L * 1024L,
                isChunked = i == 0,
                chunkCount = if (i == 0) 2 else 1,
                chunks = if (i == 0) {
                    listOf(
                        CloudIndexedChunk(1, 2, "c1", 10L, 19_922_944L, "a".repeat(64)),
                        CloudIndexedChunk(2, 2, "c2", 11L, 19_922_944L, "b".repeat(64))
                    )
                } else {
                    emptyList()
                }
            )
        }
        val snapshot = CloudIndexSnapshot(
            generatedAt = E2eFixtures.epochMillis(2025, 8, 26),
            items = indexed,
            albums = listOf(CloudIndexedAlbum("alb-trip", "Viaje", 1_756_200_000_000L)),
            albumLinks = indexed.take(6).map { CloudIndexedAlbumLink("alb-trip", it.id) }
        )

        val decoded = IndexCodec.decodeGzip(IndexCodec.encodeGzip(snapshot))
        val reconstructed = decoded.items.mapIndexed { idx, c ->
            // Simulate first 3 already matched locally on phone; remaining 12 are CLOUD_ONLY
            val matchedLocally = idx in 1..3
            E2eFixtures.mediaItem(
                id = c.id,
                fileName = c.fileName,
                mimeType = c.mimeType,
                mediaType = MediaType.valueOf(c.mediaType),
                sizeBytes = c.sizeBytes,
                localUri = if (matchedLocally) "content://media/$idx" else null,
                syncState = if (matchedLocally) SyncState.BACKED_UP else SyncState.CLOUD_ONLY,
                telegramMessageId = c.telegramMessageId,
                telegramFileId = c.telegramFileId,
                telegramThumbFileId = c.telegramThumbFileId,
                isChunked = c.isChunked,
                chunkCount = c.chunkCount
            )
        }

        val albumMediaIds = decoded.albumLinks.map { it.mediaId }.toSet()
        val downloadBatches = BatchPlanner.planAllBatches(
            allMedia = reconstructed,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.DOWNLOAD,
                explicitIds = albumMediaIds
            )
        )
        assertEquals(1, downloadBatches.size)
        // Album had indices 0..5; 1..3 are already local -> only 0, 4, 5 need download
        assertEquals(setOf("cloud-0", "cloud-4", "cloud-5"), downloadBatches[0].selectedItems.map { it.id }.toSet())
        assertEquals(1, downloadBatches[0].chunkedItemsCount)
    }

    @Test
    fun multiBatchIncrementalIndexCheckpointingZeroDuplicatesPair() {
        // F-E2E-4 x F-E2E-7: Checkpointing cista-index.json.gz after each sub-batch yields exact union with 0 duplicates
        val items = (0 until 240).map { i ->
            E2eFixtures.mediaItem("cp-$i", sizeBytes = 2L * 1024L * 1024L, dateTaken = 1_750_000_000_000L + i * 1_000L)
        }
        val subBatches = BatchPlanner.planAllBatches(items, BatchSelectionCriteria(), subBatchMaxFiles = 100)
        assertEquals(listOf(100, 100, 40), subBatches.map { it.selectedItems.size })

        val catalogById = linkedMapOf<String, com.cista.app.data.telegram.CloudIndexedMedia>()
        var latestGzip = ByteArray(0)

        subBatches.forEachIndexed { batchIdx, planned ->
            planned.selectedItems.forEachIndexed { itemIdx, item ->
                catalogById[item.id] = E2eFixtures.cloudIndexedMedia(
                    id = item.id,
                    fileName = item.fileName,
                    dateTaken = item.dateTaken,
                    telegramMessageId = (batchIdx * 1000 + itemIdx + 1).toLong()
                )
            }
            val snap = CloudIndexSnapshot(
                generatedAt = 1_756_200_000_000L + batchIdx * 60_000L,
                items = catalogById.values.toList()
            )
            latestGzip = IndexCodec.encodeGzip(snap)
            val checkpointDecoded = IndexCodec.decodeGzip(latestGzip)
            assertEquals(catalogById.size, checkpointDecoded.items.size)
        }

        val finalDecoded = IndexCodec.decodeGzip(latestGzip)
        assertEquals(240, finalDecoded.items.size)
        assertEquals(240, finalDecoded.items.map { it.id }.toSet().size)
    }

    @Test
    fun dualTierPreviewStorageIsolationAcrossThumbsHdAndCloudCachePair() {
        // F-E2E-6: Evicting HD previews never deletes 320px thumbs; evicting volatile cloud cache never touches HD previews
        val ctx = JvmStorageContext(tempFolder.newFolder("t3_storage_isolation"))
        val manager = PreviewStorageManager(ctx)
        val baseTime = 1_752_000_000_000L

        val thumbs = (0 until 5).map { i ->
            File(manager.thumbsDir, "t_$i.jpg").apply {
                writeBytes(ByteArray(5_000) { i.toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
        }
        val hdPreviews = (0 until 5).map { i ->
            File(manager.hdPreviewsDir, "hd_$i.webp").apply {
                writeBytes(ByteArray(20_000) { i.toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
        }
        val cloudFullDownloads = (0 until 3).map { i ->
            File(manager.cloudCacheDir, "full_$i.jpg").apply {
                writeBytes(ByteArray(40_000) { i.toByte() })
                setLastModified(baseTime + i * 10_000L)
            }
        }

        // Evict volatile cloudCacheDir down to 40 KB -> must leave all thumbs & HD previews untouched
        assertEquals(2, manager.evictLruIfNeeded(manager.cloudCacheDir, 40_000L))
        assertTrue(thumbs.all { it.isFile })
        assertTrue(hdPreviews.all { it.isFile })
        assertEquals(1, cloudFullDownloads.count { it.isFile })

        // Evict hdPreviewsDir down to 40 KB -> must leave all 5 persistent 320px thumbs untouched
        assertEquals(3, manager.evictLruIfNeeded(manager.hdPreviewsDir, 40_000L))
        assertTrue("320px persistent thumbs must NEVER be deleted by HD preview LRU eviction", thumbs.all { it.isFile })
        assertEquals(2, hdPreviews.count { it.isFile })
    }

    @Test
    fun roomV3SqliteMigrationAndVirtualAlbumCoverAndHdPreviewPair() {
        // F-E2E-9 x F-E2E-6: SQLite v2->v3 migration adds localHdPreviewPath matching 3.json & VirtualAlbumSummary carries coverMediaId
        val sql = RoomMigrationHarness.captureMigrationSql(CistaDatabase.MIGRATION_2_3)
        val replay = RoomMigrationHarness.replayV2ToV3OnSqlite(tempFolder.newFolder("t3_sqlite_v3"), sql)
        val schema3 = RoomMigrationHarness.parseSchema3()
        val mismatches = RoomMigrationHarness.crossCheckMigratedSqliteAgainstSchema3(schema3, replay)
        assertTrue("Schema 3 mismatch:\n${mismatches.joinToString("\n")}", mismatches.isEmpty())

        val mediaCols = replay.tables["media_items"]!!.map { it.name }.toSet()
        assertTrue("localHdPreviewPath" in mediaCols)

        val summary = VirtualAlbumSummary(
            albumId = "alb-1",
            name = "Favoritas 2025",
            createdAt = 1_756_200_000_000L,
            itemCount = 1,
            backedUpCount = 1,
            totalBytes = 4_200_000L,
            coverMediaId = "v2-cloud-1"
        )
        assertEquals("v2-cloud-1", summary.coverMediaId)
    }

    @Test
    fun captionGpsPrivacyAndVisualSearchExifCameraFilterPair() {
        // F-E2E-7 x F-E2E-8: GPS omitted from Telegram caption by default while camera metadata stays searchable in Cista
        val meta = E2eFixtures.richMetadata(
            fileName = "IMG_CARACAS.jpg",
            cameraMake = "Leica",
            cameraModel = "Q3",
            latitude = 10.48059,
            longitude = -66.90360
        )
        val caption = TelegramCaptionFormatter.formatPrimaryCaption(meta, includeGps = false, zoneId = ZoneOffset.UTC)
        assertFalse(caption.contains("10.48059"))
        assertFalse(caption.contains("Ubicación"))
        assertTrue(caption.contains("Leica"))

        val entity = E2eFixtures.mediaItem(
            id = "leica-1",
            fileName = meta.fileName,
            dsiMark = DsiMark.HEART,
            metadataJson = """{"cameraMake":"Leica","cameraModel":"Q3","latitude":10.48059}"""
        )
        val found = VisualSearchEngine.filter(
            items = listOf(entity),
            filters = AdvancedSearchFilters(cameraQuery = "Leica Q3"),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 28),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("leica-1"), found.map { it.id })
    }

    @Test
    fun proguardSerializationKeepRulesAndIndexCodecGzipPair() {
        // F-E2E-10 x F-E2E-7: R8 ProGuard keeps @Serializable Telegram DTOs while IndexCodec round-trips them cleanly
        val proguard = RepoPaths.proguardRules.readText(Charsets.UTF_8)
        assertTrue(proguard.contains("kotlinx.serialization"))
        assertTrue(proguard.contains("com.cista.app.data.telegram"))

        val snapshot = CloudIndexSnapshot(
            generatedAt = E2eFixtures.epochMillis(2025, 8, 26),
            items = listOf(E2eFixtures.cloudIndexedMedia("pg-1", dsiMark = DsiMark.CLOVER.name))
        )
        val roundTripped = IndexCodec.decodeGzip(IndexCodec.encodeGzip(snapshot))
        assertEquals(snapshot, roundTripped)
    }
}
