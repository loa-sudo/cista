package com.cista.app.e2e.tier2

import com.cista.app.data.telegram.FileChunker
import com.cista.app.e2e.support.E2eFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/**
 * Tier 2 — F-E2E-5: Streaming 19 MB Chunker Boundary, Corruption & Failure-Cleanup Robustness.
 */
class T2_05_StreamingChunkerBoundaryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exactTwentyMiBThresholdDoesNotNeedChunkingWhilePlusOneByteDoes() {
        assertFalse(FileChunker.needsChunking(0L))
        assertFalse(FileChunker.needsChunking(1L))
        assertFalse(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES - 1L))
        assertFalse(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES))
        assertTrue(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES + 1L))

        assertEquals(1, FileChunker.calculatePartCount(0L))
        assertEquals(1, FileChunker.calculatePartCount(1L))
        assertEquals(2, FileChunker.calculatePartCount(FileChunker.DEFAULT_CHUNK_SIZE_BYTES + 1L))
    }

    @Test
    fun zeroByteAndOneBytePayloadsSplitAndReassembleCleanly() {
        val emptySha = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        val zeroDir = tempFolder.newFolder("zero_bytes")
        val (sha0, parts0) = FileChunker.splitStream(
            input = ByteArrayInputStream(ByteArray(0)),
            originalFileName = "empty.bin",
            totalSizeBytes = 0L,
            workDir = zeroDir,
            chunkSizeBytes = 1024L
        )
        assertEquals(emptySha, sha0)
        assertEquals(1, parts0.size)
        assertEquals(0L, parts0[0].sizeBytes)

        val out0 = File(tempFolder.root, "out_empty.bin")
        FileChunker.reassemble(parts0.map { it.file }, out0, expectedFullSha256 = emptySha)
        assertEquals(0L, out0.length())

        val oneByte = byteArrayOf(0x5A)
        val oneDir = tempFolder.newFolder("one_byte")
        val (sha1, parts1) = FileChunker.splitStream(
            input = ByteArrayInputStream(oneByte),
            originalFileName = "one.bin",
            totalSizeBytes = 1L,
            workDir = oneDir,
            chunkSizeBytes = 1024L
        )
        assertEquals(E2eFixtures.sha256Hex(oneByte), sha1)
        assertEquals(1, parts1.size)
        val out1 = File(tempFolder.root, "out_one.bin")
        FileChunker.reassemble(parts1.map { it.file }, out1, expectedFullSha256 = sha1)
        assertArrayEquals(oneByte, out1.readBytes())
    }

    @Test
    fun payloadExactMultipleOfChunkSizeEmitsZeroTrailingEmptyPart() = runTest {
        val chunkSize = 32_768L
        val payload = E2eFixtures.deterministicBytes(size = (chunkSize * 3).toInt(), seed = 0x2051L)

        // Check splitStream
        val dirA = tempFolder.newFolder("exact_mult_stream")
        val (_, streamParts) = FileChunker.splitStream(
            input = ByteArrayInputStream(payload),
            originalFileName = "exact.mp4",
            totalSizeBytes = payload.size.toLong(),
            workDir = dirA,
            chunkSizeBytes = chunkSize
        )
        assertEquals("Exact 3x chunk size must emit strictly 3 parts (no empty 4th part)", 3, streamParts.size)
        assertTrue(streamParts.all { it.sizeBytes == chunkSize })

        // Check splitStreaming
        val dirB = tempFolder.newFolder("exact_mult_streaming")
        val streamingSizes = mutableListOf<Long>()
        FileChunker.splitStreaming(
            ByteArrayInputStream(payload),
            "exact.mp4",
            payload.size.toLong(),
            dirB,
            chunkSize
        ) { _, totalParts, partFile, _ ->
            assertEquals(3, totalParts)
            streamingSizes.add(partFile.length())
        }
        assertEquals(listOf(chunkSize, chunkSize, chunkSize), streamingSizes)
    }

    @Test
    fun singleBitFlipCorruptionInMiddleChunkFailsReassembleAndDeletesCorruptOutput() {
        val payload = E2eFixtures.deterministicBytes(size = 120_000, seed = 0x2052L)
        val dir = tempFolder.newFolder("corrupt_chunk")
        val (fullSha, parts) = FileChunker.splitStream(
            input = ByteArrayInputStream(payload),
            originalFileName = "corrupt_test.mp4",
            totalSizeBytes = payload.size.toLong(),
            workDir = dir,
            chunkSizeBytes = 40_000L
        )
        assertEquals(3, parts.size)

        // Flip 1 bit in middle chunk
        val middleFile = parts[1].file
        val bytes = middleFile.readBytes()
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x01).toByte()
        middleFile.writeBytes(bytes)

        val output = File(tempFolder.root, "must_not_survive.mp4")
        try {
            FileChunker.reassemble(parts.map { it.file }, output, expectedFullSha256 = fullSha)
            fail("Expected IllegalStateException on corrupted chunk SHA-256 mismatch")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message?.contains("SHA-256") == true || expected.message?.isNotBlank() == true)
        }
        assertFalse("Corrupted output file must be deleted on integrity failure", output.exists())
    }

    @Test
    fun emptyPartListRejectedAndUppercaseOrNullExpectedShaHandledCleanly() {
        val dummyOut = File(tempFolder.root, "empty_parts_out.bin")
        try {
            FileChunker.reassemble(emptyList(), dummyOut, expectedFullSha256 = null)
            fail("Expected IllegalArgumentException for empty orderedPartFiles")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        val payload = E2eFixtures.deterministicBytes(size = 10_000, seed = 0x2053L)
        val dir = tempFolder.newFolder("case_sha")
        val (sha, parts) = FileChunker.splitStream(
            input = ByteArrayInputStream(payload),
            originalFileName = "clip.mp4",
            totalSizeBytes = payload.size.toLong(),
            workDir = dir,
            chunkSizeBytes = 4_096L
        )

        val outUpper = File(tempFolder.root, "out_upper.mp4")
        FileChunker.reassemble(parts.map { it.file }, outUpper, expectedFullSha256 = sha.uppercase())
        assertArrayEquals(payload, outUpper.readBytes())

        val outNull = File(tempFolder.root, "out_null_sha.mp4")
        FileChunker.reassemble(parts.map { it.file }, outNull, expectedFullSha256 = null)
        assertArrayEquals(payload, outNull.readBytes())
    }

    @Test
    fun splitStreamingCleansUpTempChunkFileEvenWhenCallbackThrowsException() = runTest {
        val payload = E2eFixtures.deterministicBytes(size = 150_000, seed = 0x2054L)
        val workDir = tempFolder.newFolder("streaming_error_cleanup")
        var thrownCaught = false

        try {
            FileChunker.splitStreaming(
                ByteArrayInputStream(payload),
                "abort_mid_upload.mp4",
                payload.size.toLong(),
                workDir,
                50_000L
            ) { partIndex, _, partFile, _ ->
                assertTrue(partFile.isFile)
                if (partIndex == 2) {
                    throw IOException("Simulated Telegram 429 abort on part 2")
                }
            }
        } catch (ex: IOException) {
            thrownCaught = ex.message?.contains("429") == true
        }

        assertTrue("Callback IOException must propagate to caller", thrownCaught)
        val remaining = workDir.listFiles()?.filter { it.isFile }.orEmpty()
        assertTrue(
            "Zero temp chunk files may leak after callback exception; found ${remaining.map { it.name }}",
            remaining.isEmpty()
        )
    }
}
