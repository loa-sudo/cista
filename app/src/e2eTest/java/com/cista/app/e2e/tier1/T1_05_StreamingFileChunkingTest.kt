package com.cista.app.e2e.tier1

import com.cista.app.data.telegram.FileChunker
import com.cista.app.e2e.support.E2eFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Tier 1 — F-E2E-5: Streaming 19 MB File Chunking & SHA-256 Reassembly Feature Coverage.
 */
class T1_05_StreamingFileChunkingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun needsChunkingAndCalculatePartCountRespectTelegram20MbLimitAnd19MbParts() {
        assertEquals(20L * 1024L * 1024L, FileChunker.SINGLE_FILE_LIMIT_BYTES)
        assertEquals(19L * 1024L * 1024L, FileChunker.DEFAULT_CHUNK_SIZE_BYTES)
        assertEquals(2L * 1024L * 1024L * 1024L, FileChunker.MAX_SUPPORTED_FILE_BYTES)

        assertFalse(FileChunker.needsChunking(10L * 1024L * 1024L))
        assertFalse(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES))
        assertTrue(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES + 1L))

        assertEquals(1, FileChunker.calculatePartCount(FileChunker.DEFAULT_CHUNK_SIZE_BYTES))
        assertEquals(2, FileChunker.calculatePartCount(FileChunker.SINGLE_FILE_LIMIT_BYTES + 1L))
        assertEquals(3, FileChunker.calculatePartCount(42L * 1024L * 1024L))
        assertEquals(108, FileChunker.calculatePartCount(FileChunker.MAX_SUPPORTED_FILE_BYTES))
    }

    @Test
    fun chunkUploadFileNameAppliesZeroPaddingForTwoAndThreeDigitPartCounts() {
        assertEquals("clip.mp4.cista.part01", FileChunker.chunkUploadFileName("clip.mp4", 1, 3))
        assertEquals("clip.mp4.cista.part09", FileChunker.chunkUploadFileName("clip.mp4", 9, 9))
        assertEquals("clip.mp4.cista.part001", FileChunker.chunkUploadFileName("clip.mp4", 1, 108))
        assertEquals("clip.mp4.cista.part108", FileChunker.chunkUploadFileName("clip.mp4", 108, 108))
    }

    @Test
    fun splitStreamAndReassemblePreserveExactBytesAndFullSha256() {
        val payload = E2eFixtures.deterministicBytes(size = 260_000, seed = 0x1051L)
        val expectedSha = E2eFixtures.sha256Hex(payload)
        val workDir = tempFolder.newFolder("split_stream")

        val (computedSha, chunks) = FileChunker.splitStream(
            input = ByteArrayInputStream(payload),
            originalFileName = "vacation_4k.mp4",
            totalSizeBytes = payload.size.toLong(),
            workDir = workDir,
            chunkSizeBytes = 64 * 1024L
        )

        assertEquals(expectedSha, computedSha)
        assertEquals(4, chunks.size)
        assertEquals(payload.size.toLong(), chunks.sumOf { it.sizeBytes })
        chunks.forEachIndexed { idx, spec ->
            assertEquals(idx + 1, spec.partIndex)
            assertEquals(4, spec.totalParts)
            assertEquals(E2eFixtures.sha256Hex(spec.file), spec.sha256)
        }

        val reassembled = File(tempFolder.root, "reassembled_stream.mp4")
        FileChunker.reassemble(chunks.map { it.file }, reassembled, expectedFullSha256 = computedSha)
        assertArrayEquals(payload, reassembled.readBytes())
    }

    @Test
    fun splitStreamingStreamsSequentialPartsWithExactPartSha256() = runTest {
        val payload = E2eFixtures.deterministicBytes(size = 310_000, seed = 0x1052L)
        val chunkSize = 100_000L
        val workDir = tempFolder.newFolder("streaming_parts")
        val observedIndices = mutableListOf<Int>()
        val observedTotals = mutableListOf<Int>()
        var totalObservedBytes = 0L

        FileChunker.splitStreaming(
            ByteArrayInputStream(payload),
            "sunset_4k.mp4",
            payload.size.toLong(),
            workDir,
            chunkSize
        ) { partIndex, totalParts, partFile, partSha256 ->
            assertTrue("Part file must exist during callback", partFile.isFile)
            assertEquals(E2eFixtures.sha256Hex(partFile), partSha256)
            observedIndices.add(partIndex)
            observedTotals.add(totalParts)
            totalObservedBytes += partFile.length()
        }

        assertEquals(listOf(1, 2, 3, 4), observedIndices)
        assertEquals(listOf(4, 4, 4, 4), observedTotals)
        assertEquals(payload.size.toLong(), totalObservedBytes)
    }

    @Test
    fun splitStreamingReassemblesToByteExactOriginalWithFullSha256Match() = runTest {
        val totalSize = 21L * 1024L * 1024L // Real >20 MiB payload at default 19 MiB chunk size
        val expectedFullSha = E2eFixtures.sha256Hex(E2eFixtures.deterministicInputStream(totalSize, seed = 0x1053L))
        val workDir = tempFolder.newFolder("streaming_21mb_work")
        val downloadedPartsDir = tempFolder.newFolder("streaming_21mb_downloaded")
        val savedParts = mutableListOf<File>()

        FileChunker.splitStreaming(
            E2eFixtures.deterministicInputStream(totalSize, seed = 0x1053L),
            "drone_4k.mp4",
            totalSize,
            workDir,
            FileChunker.DEFAULT_CHUNK_SIZE_BYTES
        ) { partIndex, totalParts, partFile, partSha256 ->
            assertEquals(2, totalParts)
            assertEquals(E2eFixtures.sha256Hex(partFile), partSha256)
            val stored = File(downloadedPartsDir, "downloaded_part_$partIndex.bin")
            partFile.copyTo(stored, overwrite = true)
            savedParts.add(stored)
        }

        assertEquals(2, savedParts.size)
        assertEquals(FileChunker.DEFAULT_CHUNK_SIZE_BYTES, savedParts[0].length())
        assertEquals(2L * 1024L * 1024L, savedParts[1].length())

        val restoredFile = File(tempFolder.root, "restored_drone_4k.mp4")
        FileChunker.reassemble(savedParts, restoredFile, expectedFullSha256 = expectedFullSha)
        assertEquals(totalSize, restoredFile.length())
        assertEquals(expectedFullSha, E2eFixtures.sha256Hex(restoredFile))
    }

    @Test
    fun splitStreamingDeletesTempChunkFilesImmediatelyKeepingBoundedDiskFootprint() = runTest {
        val payload = E2eFixtures.deterministicBytes(size = 250_000, seed = 0x1054L)
        val workDir = tempFolder.newFolder("streaming_cleanup")
        var maxConcurrentFiles = 0

        FileChunker.splitStreaming(
            ByteArrayInputStream(payload),
            "cleanup_test.mp4",
            payload.size.toLong(),
            workDir,
            50_000L
        ) { _, _, partFile, _ ->
            assertTrue(partFile.isFile)
            val activeFiles = workDir.listFiles()?.count { it.isFile } ?: 0
            if (activeFiles > maxConcurrentFiles) {
                maxConcurrentFiles = activeFiles
            }
        }

        assertEquals(
            "Streaming chunker must keep at most 1 temp chunk file on disk at any callback",
            1,
            maxConcurrentFiles
        )
        val leftoverFiles = workDir.listFiles()?.filter { it.isFile }.orEmpty()
        assertTrue(
            "Zero temp chunk files may remain after splitStreaming completes; found ${leftoverFiles.map { it.name }}",
            leftoverFiles.isEmpty()
        )
    }
}
