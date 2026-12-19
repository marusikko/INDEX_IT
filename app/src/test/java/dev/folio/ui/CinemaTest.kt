package dev.folio.ui
import dev.folio.data.*
import org.junit.Test
import org.junit.Assert.assertEquals

class CinemaTest {
    @Test fun returnIndexIncludesOnlyVisibleMonthHeaders() {
        val entries = listOf("2026-11-03","2026-11-01","2026-10-02",null).mapIndexed { i,date ->
            Entry(i+1L,"Title",Kind.BOOK,1990,Stage.DONE,finishedOn=date)
        }
        assertEquals(listOf(1,2,4,6), entries.indices.map { cinemaIndex(entries,it,true) })
        assertEquals(3,cinemaIndex(entries,3,false))
    }
}
