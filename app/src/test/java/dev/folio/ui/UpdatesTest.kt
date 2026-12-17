package dev.folio.ui

import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    @Test fun compareNumericParts() {
        assertTrue(newerVersion("v1.10","1.9.9"))
        assertTrue(newerVersion("v1.6.3","1.6.2"))
        assertFalse(newerVersion("v1.6.2","1.6.2"))
        assertFalse(newerVersion("v1.6.0","1.6"))
        assertFalse(newerVersion("v1.5","1.6.2"))
        assertFalse(newerVersion("v2.0-beta","1.6.2"))
    }
}
