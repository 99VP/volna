package com.volna.player

import com.volna.player.update.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun versionComparison() {
        assertFalse(UpdateChecker.isNewer("0.9.9"))
        assertFalse(UpdateChecker.isNewer("1.0.0"))
        assertTrue(UpdateChecker.isNewer("1.0.1"))
        assertTrue(UpdateChecker.isNewer("1.1.0"))
    }
}
