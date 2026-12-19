package app.sliptrail.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ZipStoreTest {
    private val root: File = Files.createTempDirectory("zip-store-test").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun entries(bytes: ByteArray): List<Triple<String, Int, ByteArray>> = buildList {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                add(Triple(entry.name, entry.method, zip.readAllBytes()))
            }
        }
    }

    @Test
    fun storesAFileAfterACompressedEntryAndReadsItBack() {
        val photo = root.resolve("photo.jpg").apply { writeBytes(ByteArray(300_000) { (it * 31 % 251).toByte() }) }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("text.csv"))
            zip.write("a,b\r\n".repeat(1000).toByteArray())
            zip.putStored("photos/1-1.jpg", photo)
            zip.putStored("photos/1-2.jpg", photo)
        }
        val read = entries(out.toByteArray())
        assertEquals(listOf("text.csv", "photos/1-1.jpg", "photos/1-2.jpg"), read.map { it.first })
        assertEquals(listOf(ZipEntry.DEFLATED, ZipEntry.STORED, ZipEntry.STORED), read.map { it.second })
        assertContentEquals(photo.readBytes(), read[1].third)
        assertContentEquals(photo.readBytes(), read[2].third)
    }

    @Test
    fun writesNothingForAFileThatCannotBeRead() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("text.csv"))
            zip.write("a".toByteArray())
            assertFailsWith<IOException> { zip.putStored("photos/gone.jpg", root.resolve("gone.jpg")) }
        }
        assertEquals(listOf("text.csv"), entries(out.toByteArray()).map { it.first })
    }
}
