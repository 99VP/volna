package com.volna.player

import com.volna.player.update.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun versionComparison() {
        val base = "1.0.8"
        assertFalse(UpdateChecker.isNewerThan("0.9.9", base))
        assertFalse(UpdateChecker.isNewerThan("1.0.0", base))
        assertFalse(UpdateChecker.isNewerThan("1.0.1", base))
        assertFalse(UpdateChecker.isNewerThan("1.0.8", base))
        assertTrue(UpdateChecker.isNewerThan("1.0.9", base))
        assertTrue(UpdateChecker.isNewerThan("1.1.0", base))
    }
}
