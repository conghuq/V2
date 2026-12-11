package com.example.asr

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Extracts a downloaded archive into [destDir] with two guarantees:
 *
 * 1. Zip-slip protection: nothing may be written outside [destDir].
 * 2. Bounded output: a hostile or corrupt archive cannot fill the device's storage (zip bomb).
 *
 * Pure `java.io` so it can be unit-tested on the JVM without Android.
 */
object ZipSafeExtractor {

    /** Generous cap for the largest Vosk pack (~90 MB zipped) with headroom. */
    const val DEFAULT_MAX_UNCOMPRESSED_BYTES: Long = 512L * 1024L * 1024L

    private const val MAX_ENTRIES = 10_000
    private const val BUFFER_SIZE = 16 * 1024

    @Throws(IOException::class)
    fun extract(
        zipFile: File,
        destDir: File,
        maxUncompressedBytes: Long = DEFAULT_MAX_UNCOMPRESSED_BYTES
    ) {
        val canonicalDest = destDir.canonicalFile
        if (!canonicalDest.exists() && !canonicalDest.mkdirs()) {
            throw IOException("Không thể tạo thư mục giải nén: ${canonicalDest.absolutePath}")
        }
        val destPrefix = canonicalDest.canonicalPath + File.separator

        var entryCount = 0
        var totalBytes = 0L

        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw IOException("Tệp ZIP có quá nhiều mục (giới hạn $MAX_ENTRIES)")
                }

                val outFile = File(canonicalDest, entry.name)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(destPrefix)) {
                    throw SecurityException("Phát hiện đường dẫn ZIP không hợp lệ: ${entry.name}")
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val count = zis.read(buffer)
                            if (count == -1) break
                            totalBytes += count
                            if (totalBytes > maxUncompressedBytes) {
                                throw IOException("Tệp ZIP giải nén vượt quá dung lượng cho phép")
                            }
                            fos.write(buffer, 0, count)
                        }
                    }
                }
                zis.closeEntry()
            }
        }
    }
}
