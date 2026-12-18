package dev.folio.data

import org.junit.Assert.*
import org.junit.Test

class ChronologyTest {
    private val game = Entry(42L,"Test",Kind.GAME,1998,Stage.DONE,rating=9,platform="PC",
        description="One\nTwo",finishedOn="2024-02-29")

    @Test fun dateSurvivesCategoryChange() {
        val moved = game.copy(categoryId="BOOK",shelfPosition=10)
        moved.validate()
        assertEquals(game,moved.copy(categoryId="GAME",shelfPosition=game.shelfPosition))
        assertNotEquals(fingerprint(game),fingerprint(game.copy(finishedOn="2025-02-28")))
    }

    @Test fun monthLabelsAreLocalized() {
        val before = dev.folio.ui.language
        try {
            dev.folio.ui.language="ru"
            assertEquals("Декабрь 2027",dev.folio.ui.monthLabel("2027-12"))
            assertEquals("Без даты",dev.folio.ui.monthLabel(null))
        } finally { dev.folio.ui.language=before }
    }

    @Test fun invalidDatesAreRejected() {
        assertThrows(java.time.format.DateTimeParseException::class.java) {
            game.copy(finishedOn="2025-02-29").validate()
        }
    }
}
