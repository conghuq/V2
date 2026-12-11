package com.example.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipSafeExtractorTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun zip(entries: Map<String, String>): File {
        val file = temp.newFile("model.zip")
        ZipOutputStream(file.outputStream()).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun extractsNestedArchiveStructure() {
        val zip = zip(
            mapOf(
                "vosk-model-small-en/conf/config.json" to "{}",
                "vosk-model-small-en/am/final.mdl" to "model"
            )
        )
        val dest = temp.newFolder("out")
        ZipSafeExtractor.extract(zip, dest)
        assertTrue(File(dest, "vosk-model-small-en/conf/config.json").exists())
        assertEquals("model", File(dest, "vosk-model-small-en/am/final.mdl").readText())
    }

    @Test(expected = SecurityException::class)
    fun rejectsPathTraversalEntries() {
        val zip = zip(mapOf("../escaped.txt" to "pwned"))
        ZipSafeExtractor.extract(zip, temp.newFolder("out"))
    }

    @Test(expected = java.io.IOException::class)
    fun enforcesUncompressedSizeLimit() {
        val zip = zip(mapOf("big.bin" to "x".repeat(4096)))
        ZipSafeExtractor.extract(zip, temp.newFolder("out"), maxUncompressedBytes = 1024)
    }

    @Test
    fun createsDestinationDirectory() {
        val zip = zip(mapOf("a/b.txt" to "hi"))
        val dest = File(temp.root, "nested/deeper")
        ZipSafeExtractor.extract(zip, dest)
        assertTrue(File(dest, "a/b.txt").exists())
    }
}
