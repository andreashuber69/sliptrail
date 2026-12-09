package ledger.receipt.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HelperProblemTest {
    @Test
    fun acceptsAHelperWithTheSameKeyAndNoNetwork() {
        assertNull(helperProblem(true, 7, 7, listOf("ledger.receipt.permission.OCR")))
    }

    @Test
    fun refusesAHelperSignedWithAnotherKey() {
        assertEquals(
            "The OCR helper app is signed with a different key than this app",
            helperProblem(false, 7, 7, emptyList()),
        )
    }

    @Test
    fun refusesAHelperThatMayUseTheNetwork() {
        assertEquals(
            "The OCR helper app has the INTERNET permission",
            helperProblem(true, 7, 7, listOf("android.permission.INTERNET")),
        )
    }

    @Test
    fun refusesAHelperFromAnotherRelease() {
        val expected = "The OCR helper app is from another release. Install both APKs from the same release."
        assertEquals(expected, helperProblem(true, 8, 7, emptyList()))
        assertEquals(expected, helperProblem(true, 7, 8, emptyList()))
    }

    @Test
    fun namesTheKeyBeforeTheRelease() {
        assertEquals(
            "The OCR helper app is signed with a different key than this app",
            helperProblem(false, 8, 7, emptyList()),
        )
    }
}
