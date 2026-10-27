package com.volna.player

import com.volna.player.update.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun versionComparison() {
        // BuildConfig.VERSION_NAME is 2.1 in this release.
        assertFalse(UpdateChecker.isNewer("2.0.9"))
        assertFalse(UpdateChecker.isNewer("2.1"))
        assertTrue(UpdateChecker.isNewer("2.1.1"))
    }
}
