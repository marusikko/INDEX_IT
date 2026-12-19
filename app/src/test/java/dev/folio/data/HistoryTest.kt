package dev.folio.data

import org.junit.Test
import org.junit.Assert.*

class HistoryTest {
    @Test fun historyRoundTrip() {
        val a = RepeatNote("1","2024-02-29","строка\n2")
        val b = RepeatNote("2","2025-01-01")
        assertEquals(listOf(a,b),decodeNotes(encodeNotes(listOf(b,a))))
        assertTrue(decodeNotes(null).isEmpty())
        assertTrue(runCatching { decodeNotes(encodeNotes(listOf(a,a))) }.isFailure)
    }
}
