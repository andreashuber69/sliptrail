package app.sliptrail.scan

import app.sliptrail.R
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.strings.english
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageListTest {
    private fun ids(n: Int) = (1..n).map { "p$it" }

    @Test
    fun theCameraAppAlwaysEndsOnThePagesScreen() {
        assertTrue(endsOnPages(PageSource.CAMERA_APP, 1, false))
    }

    @Test
    fun thePickerEndsThereOnlyWithSeveralImages() {
        assertFalse(endsOnPages(PageSource.PICKER, 1, false))
        assertTrue(endsOnPages(PageSource.PICKER, 2, false))
        assertTrue(endsOnPages(PageSource.PICKER, MAX_PAGES, false))
    }

    @Test
    fun theInAppCameraEndsThereOnlyWithMultiPageOn() {
        assertFalse(endsOnPages(PageSource.IN_APP, 1, false))
        assertTrue(endsOnPages(PageSource.IN_APP, 1, true))
    }

    @Test
    fun pagesAreAddedInOrder() {
        assertEquals(listOf("p1", "p2", "p3"), PageList(ids(1)).add(listOf("p2", "p3")).ids)
    }

    @Test
    fun noMoreThanTheCapFit() {
        val full = PageList(ids(MAX_PAGES - 1)).add(listOf("a", "b", "c"))
        assertEquals(MAX_PAGES, full.size)
        assertEquals(0, full.room)
        assertEquals("a", full.ids.last())
        assertEquals(full, full.add(listOf("d")))
    }

    @Test
    fun aPageIsNotAddedTwice() {
        assertEquals(ids(2), PageList(ids(2)).add(listOf("p1")).ids)
    }

    @Test
    fun removingAPageKeepsTheOthersInOrder() {
        assertEquals(listOf("p1", "p3"), PageList(ids(3)).remove("p2").ids)
        assertEquals(ids(3), PageList(ids(3)).remove("zz").ids)
        assertEquals(MAX_PAGES - 1, PageList(ids(MAX_PAGES)).remove("p5").size)
    }

    @Test
    fun aPageMovesOnePlace() {
        assertEquals(listOf("p2", "p1", "p3"), PageList(ids(3)).moveUp("p2").ids)
        assertEquals(listOf("p1", "p3", "p2"), PageList(ids(3)).moveDown("p2").ids)
    }

    @Test
    fun theFirstCannotMoveUpNorTheLastDown() {
        assertEquals(ids(3), PageList(ids(3)).moveUp("p1").ids)
        assertEquals(ids(3), PageList(ids(3)).moveDown("p3").ids)
        assertEquals(ids(3), PageList(ids(3)).moveDown("zz").ids)
    }

    @Test
    fun theDeleteNoteFitsTheNumberOfPhotos() {
        assertEquals("Its photo is deleted too.", photosDeletedNote(1).english())
        assertEquals("Its 3 photos are deleted too.", photosDeletedNote(3).english())
        assertEquals("This cannot be undone.", photosDeletedNote(0).english())
    }

    @Test
    fun theDiscardNoteFitsTheNumberOfPhotos() {
        assertEquals("The photo and what was read from it are thrown away.", scanDiscardNote(1).english())
        assertEquals("The 2 photos and what was read from them are thrown away.", scanDiscardNote(2).english())
    }

    @Test
    fun skippedImagesAreSaidOnlyWhenThereAreSome() {
        assertNull(skippedImagesNote(0))
        assertEquals("2 of the images could not be read", skippedImagesNote(2)?.english())
    }

    @Test
    fun cutPagesAreSaidOnlyWhenThereAreSome() {
        assertNull(cutPagesNote(0))
        assertEquals("1 more page did not fit and was left out", cutPagesNote(1)?.english())
        assertEquals("5 more pages did not fit and were left out", cutPagesNote(5)?.english())
    }

    @Test
    fun onlyAnImportOfOnePageWithNothingToTellGoesStraightToTheReview() {
        assertTrue(goesToReview(pages = 1, failed = 0, cut = 0))
        assertFalse(goesToReview(pages = 1, failed = 2, cut = 0))
        assertFalse(goesToReview(pages = 1, failed = 0, cut = 1))
        assertFalse(goesToReview(pages = 2, failed = 0, cut = 0))
    }

    @Test
    fun anImportProblemSpeaksForItselfAndOtherFailuresDoNot() {
        assertEquals("The PDF is protected by a password", importFailure(ImportProblem(R.string.import_pdf_password)).english())
        assertEquals("Cannot read this file", importFailure(IllegalStateException("decoder: bad header")).english())
    }

    @Test
    fun pagesWhoseFileIsGoneLeave() {
        val dir = createTempDirectory().toFile()
        try {
            fun file(id: String) = File(dir, "$id.jpg")
            listOf("p1", "p3").forEach { file(it).writeText("photo") }
            val gone = gonePages(ids(4), ::file).also { assertEquals(listOf("p2", "p4"), it) }
            assertEquals(listOf("p1", "p3"), PageList(ids(4)).removeAll(gone).ids)
            assertEquals(emptyList<String>(), gonePages(listOf("p1", "p3"), ::file))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun goneFilesAreSaidOnlyWhenThereAreSome() {
        assertNull(gonePhotosNote(0))
        assertEquals("A photo was no longer there and was left out.", gonePhotosNote(1)?.english())
        assertEquals("3 photos were no longer there and were left out.", gonePhotosNote(3)?.english())
    }
}
