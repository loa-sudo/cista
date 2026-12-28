package com.cista.app

import com.cista.app.data.telegram.FileChunker
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.random.Random

class FileChunkerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `files at or below 20 MB do not require chunking`() {
        assertFalse(FileChunker.needsChunking(1_900_000L))
        assertFalse(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES))
        assertTrue(FileChunker.needsChunking(FileChunker.SINGLE_FILE_LIMIT_BYTES + 1L))
    }

    @Test
    fun `split and reassemble restores exact original bytes with SHA-256 verification`() {
        val original = Random(42).nextBytes(250_000) // ~250 KB test payload
        val workDir = tempFolder.newFolder("chunks")

        val (fullSha, parts) = FileChunker.splitStream(
            input = ByteArrayInputStream(original),
            originalFileName = "vacaciones_4k.mp4",
            totalSizeBytes = original.size.toLong(),
            workDir = workDir,
            chunkSizeBytes = 100_000L // 100 KB chunks -> 3 parts (100k, 100k, 50k)
        )

        assertEquals(3, parts.size)
        assertEquals("vacaciones_4k.mp4.cista.part01", parts[0].uploadName)
        assertEquals("vacaciones_4k.mp4.cista.part02", parts[1].uploadName)
        assertEquals("vacaciones_4k.mp4.cista.part03", parts[2].uploadName)
        assertEquals(100_000L, parts[0].sizeBytes)
        assertEquals(100_000L, parts[1].sizeBytes)
        assertEquals(50_000L, parts[2].sizeBytes)

        val outputFile = File(tempFolder.root, "restored.mp4")
        FileChunker.reassemble(
            orderedPartFiles = parts.map { it.file },
            outputFile = outputFile,
            expectedFullSha256 = fullSha
        )

        assertArrayEquals(original, outputFile.readBytes())
    }

    @Test(expected = IllegalStateException::class)
    fun `reassemble fails if SHA-256 integrity check does not match`() {
        val original = Random(7).nextBytes(120_000)
        val workDir = tempFolder.newFolder("corrupt_chunks")
        val (_, parts) = FileChunker.splitStream(
            input = ByteArrayInputStream(original),
            originalFileName = "clip.mp4",
            totalSizeBytes = original.size.toLong(),
            workDir = workDir,
            chunkSizeBytes = 50_000L
        )
        val outputFile = File(tempFolder.root, "corrupt_out.mp4")
        FileChunker.reassemble(
            orderedPartFiles = parts.map { it.file },
            outputFile = outputFile,
            expectedFullSha256 = "0000000000000000000000000000000000000000000000000000000000000000"
        )
    }
}
