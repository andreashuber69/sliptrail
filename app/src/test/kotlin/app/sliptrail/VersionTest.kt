package app.sliptrail

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionTest {
    @Test
    fun theCodeFollowsTheNameAfterADot() {
        assertEquals("1.4.0.41", fullVersion("1.4.0", 41))
        assertEquals("0.0.0-dev.1", fullVersion("0.0.0-dev", 1))
    }

    @Test
    fun aMissingNameLeavesTheCode() {
        assertEquals(".7", fullVersion(null, 7))
    }
}
