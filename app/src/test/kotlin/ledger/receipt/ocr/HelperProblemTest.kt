package ledger.receipt.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HelperProblemTest {
    @Test
    fun acceptsAHelperWithTheSameKeyAndNoNetwork() {
        assertNull(helperProblem(signaturesMatch = true, helperPermissions = listOf("ledger.receipt.permission.OCR")))
    }

    @Test
    fun refusesAHelperSignedWithAnotherKey() {
        assertEquals(
            "The OCR helper app is signed with a different key than this app",
            helperProblem(signaturesMatch = false, helperPermissions = emptyList()),
        )
    }

    @Test
    fun refusesAHelperThatMayUseTheNetwork() {
        assertEquals(
            "The OCR helper app has the INTERNET permission",
            helperProblem(signaturesMatch = true, helperPermissions = listOf("android.permission.INTERNET")),
        )
    }
}
