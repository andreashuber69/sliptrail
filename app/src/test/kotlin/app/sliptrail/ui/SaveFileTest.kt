package app.sliptrail.ui

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** A file on the disk, as a provider's: opening it for writing truncates it. */
    private class DiskFile(
        val file: File,
        private val readable: Boolean = true,
        private val writable: Boolean = true,
        private val deletable: Boolean = true,
    ) : PickedFile {
        override fun read(): InputStream = if (readable) file.inputStream() else throw IOException("Not readable")

        override fun write(): OutputStream = if (writable) file.outputStream() else throw IOException("Not writable")

        override fun delete() = deletable && file.delete()
    }

    private val spare by lazy { File(folder.root, "spare") }

    private fun picked(content: String) = File(folder.root, "picked").apply { writeText(content) }

    /** Writes part of the new content and then fails, as a full storage does. */
    private fun fail(file: PickedFile) = assertThrows(IOException::class.java) {
        runTest {
            fillOrPutBack(file, spare) { out ->
                out.write("new".toByteArray())
                out.flush()
                throw IOException("No space left")
            }
        }
    }

    @Test
    fun aSaveWritesTheFileAndKeepsNothing() = runTest {
        val file = picked("an old backup that is longer than the new one")
        val result = fillOrPutBack(DiskFile(file), spare) { it.write("new".toByteArray()); 7 }
        assertEquals(7, result)
        assertEquals("new", file.readText())
        assertFalse(spare.exists())
    }

    @Test
    fun aFailedSaveOverAFileGivesItBack() {
        val file = picked("an old backup that is longer than the new one")
        assertEquals("No space left", fail(DiskFile(file)).message)
        assertEquals("an old backup that is longer than the new one", file.readText())
        assertFalse(spare.exists())
    }

    @Test
    fun aFailureBeforeAnythingIsWrittenGivesItBackToo() {
        val file = picked("an old backup")
        assertThrows(IOException::class.java) { runTest { fillOrPutBack(DiskFile(file), spare) { throw IOException("The password was lost") } } }
        assertEquals("an old backup", file.readText())
    }

    @Test
    fun aFailedSaveDeletesTheNewFile() {
        val file = picked("")
        fail(DiskFile(file))
        assertFalse(file.exists())
    }

    @Test
    fun aNewFileThatCannotBeDeletedStaysEmpty() {
        val file = picked("")
        fail(DiskFile(file, deletable = false))
        assertEquals("", file.readText())
    }

    @Test
    fun aFileThatCannotBeReadIsTakenToBeNew() {
        val file = picked("")
        fail(DiskFile(file, readable = false))
        assertFalse(file.exists())
    }

    @Test
    fun aFileThatCannotBeOpenedStaysAsItWas() {
        val file = picked("an old backup")
        assertThrows(IOException::class.java) { runTest { fillOrPutBack(DiskFile(file, writable = false), spare) { } } }
        assertEquals("an old backup", file.readText())
    }

    @Test
    fun nothingIsWrittenWhenTheOldContentCannotBeKept() {
        val file = picked("an old backup")
        val nowhere = File(folder.root, "no such folder/spare")
        assertThrows(IOException::class.java) { runTest { fillOrPutBack(DiskFile(file), nowhere) { it.write(1) } } }
        assertArrayEquals("an old backup".toByteArray(), file.readBytes())
    }
}
