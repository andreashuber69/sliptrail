package app.sliptrail.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FilesTest {
    private val folder = File("/data/app/files")

    @Test
    fun resolvesAPathThatStaysInTheFolder() {
        assertEquals(File("/data/app/files/photos/a.jpg"), folder.fileInside("photos/a.jpg"))
        assertEquals(File("/data/app/files/b.jpg"), folder.fileInside("photos/../b.jpg"))
    }

    @Test
    fun refusesAPathThatLeavesTheFolder() {
        for (path in listOf("../outside.jpg", "photos/../../outside.jpg", "../files-of-another/a.jpg", "/etc/passwd")) {
            assertNull(folder.fileInside(path), path)
        }
    }
}
