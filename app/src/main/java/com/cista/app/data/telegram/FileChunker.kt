package com.cista.app.data.telegram

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

data class FileChunkSpec(
    val partIndex: Int, // 1-based
    val totalParts: Int,
    val file: File,
    val uploadName: String,
    val sizeBytes: Long,
    val sha256: String
)

object FileChunker {
    /**
     * Telegram Bot API standard getFile download limit is 20 MB.
     * Files <= 20 MB upload intact in 1 message (directly viewable & downloadable in Telegram).
     * Files > 20 MB split transparently into 19 MB parts and reassemble automatically in Cista.
     */
    const val SINGLE_FILE_LIMIT_BYTES: Long = 20L * 1024L * 1024L
    const val DEFAULT_CHUNK_SIZE_BYTES: Long = 19L * 1024L * 1024L
    const val MAX_SUPPORTED_FILE_BYTES: Long = 2L * 1024L * 1024L * 1024L // 2 GB

    fun needsChunking(sizeBytes: Long, singleLimitBytes: Long = SINGLE_FILE_LIMIT_BYTES): Boolean {
        return sizeBytes > singleLimitBytes
    }

    fun calculatePartCount(sizeBytes: Long, chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES): Int {
        if (sizeBytes <= 0L) return 1
        return ((sizeBytes + chunkSizeBytes - 1L) / chunkSizeBytes).toInt()
    }

    fun chunkUploadFileName(originalName: String, partIndex: Int, totalParts: Int): String {
        val digits = totalParts.toString().length.coerceAtLeast(2)
        val padded = partIndex.toString().padStart(digits, '0')
        return "$originalName.cista.part$padded"
    }

    /**
     * Splits an input stream into sequential temporary part files in [workDir],
     * computing per-part SHA-256 and returning both the full-file SHA-256 and chunk list.
     */
    fun splitStream(
        input: InputStream,
        originalFileName: String,
        totalSizeBytes: Long,
        workDir: File,
        chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES
    ): Pair<String, List<FileChunkSpec>> {
        workDir.mkdirs()
        val expectedParts = calculatePartCount(totalSizeBytes, chunkSizeBytes)
        val fullDigest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val result = mutableListOf<FileChunkSpec>()

        var partIndex = 1
        var bytesInCurrentPart = 0L
        var partDigest = MessageDigest.getInstance("SHA-256")
        var partFile = File(workDir, "part_$partIndex.bin")
        var partOut = FileOutputStream(partFile)

        try {
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                fullDigest.update(buffer, 0, read)

                var offset = 0
                var remaining = read
                while (remaining > 0) {
                    val spaceLeft = (chunkSizeBytes - bytesInCurrentPart).toInt()
                    val toWrite = minOf(remaining, spaceLeft)
                    partOut.write(buffer, offset, toWrite)
                    partDigest.update(buffer, offset, toWrite)
                    bytesInCurrentPart += toWrite
                    offset += toWrite
                    remaining -= toWrite

                    if (bytesInCurrentPart >= chunkSizeBytes) {
                        partOut.flush()
                        partOut.close()
                        result.add(
                            FileChunkSpec(
                                partIndex = partIndex,
                                totalParts = expectedParts,
                                file = partFile,
                                uploadName = chunkUploadFileName(originalFileName, partIndex, expectedParts),
                                sizeBytes = bytesInCurrentPart,
                                sha256 = partDigest.digest().toHex()
                            )
                        )
                        partIndex++
                        bytesInCurrentPart = 0L
                        partDigest = MessageDigest.getInstance("SHA-256")
                        partFile = File(workDir, "part_$partIndex.bin")
                        partOut = FileOutputStream(partFile)
                    }
                }
            }

            partOut.flush()
            partOut.close()

            if (bytesInCurrentPart > 0L || result.isEmpty()) {
                result.add(
                    FileChunkSpec(
                        partIndex = partIndex,
                        totalParts = expectedParts,
                        file = partFile,
                        uploadName = chunkUploadFileName(originalFileName, partIndex, expectedParts),
                        sizeBytes = bytesInCurrentPart,
                        sha256 = partDigest.digest().toHex()
                    )
                )
            } else {
                partFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { partOut.close() }
            result.forEach { it.file.delete() }
            partFile.delete()
            throw t
        }

        // Normalize totalParts in case reported totalSizeBytes differed slightly from actual bytes read
        val actualTotal = result.size
        val normalized = result.map { spec ->
            spec.copy(
                totalParts = actualTotal,
                uploadName = chunkUploadFileName(originalFileName, spec.partIndex, actualTotal)
            )
        }
        return fullDigest.digest().toHex() to normalized
    }

    /**
     * Reassembles ordered chunk files into [outputFile] and verifies SHA-256 integrity if provided.
     */
    fun reassemble(
        orderedPartFiles: List<File>,
        outputFile: File,
        expectedFullSha256: String? = null
    ): File {
        require(orderedPartFiles.isNotEmpty()) { "No hay partes para reensamblar." }
        outputFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)

        FileOutputStream(outputFile).use { out ->
            for (part in orderedPartFiles) {
                FileInputStream(part).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                    }
                }
            }
            out.flush()
        }

        val actualSha = digest.digest().toHex()
        if (!expectedFullSha256.isNullOrBlank() && !actualSha.equals(expectedFullSha256, ignoreCase = true)) {
            outputFile.delete()
            throw IllegalStateException(
                "La verificación de integridad falló al reensamblar el archivo (SHA-256 distinto)."
            )
        }
        return outputFile
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
