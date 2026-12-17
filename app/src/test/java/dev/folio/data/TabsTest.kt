package dev.folio.data

import org.junit.Assert.*
import org.junit.Test

class TabsTest {
    private val custom = Category.custom("Series",CategoryIcon.WAVE)
    private val tabs = Category.defaults + custom

    @Test fun restoreAfterRestart() {
        val one = tabs.withTabs(listOf("MOVIE")).normalizedTabs()
        assertEquals(listOf("MOVIE"),one.visibleTabs().map { it.id })
        val restored = one.withTabs(listOf("MOVIE",custom.id,"GAME"))
        assertEquals(custom.label,restored[1].label)
        assertEquals(ARCHIVED,restored.single { it.id == "BOOK" }.position)
        assertEquals(restored,restored.normalizedTabs())
    }

    @Test fun noEmptyOrDuplicateOrFifthSlot() {
        val expanded = tabs + Category.custom("Albums", CategoryIcon.DISC)
        for (ids in listOf(emptyList(),listOf("BOOK","BOOK"),expanded.map { it.id })) {
            assertThrows(IllegalArgumentException::class.java) { expanded.withTabs(ids) }
        }
        assertEquals(4,expanded.normalizedTabs().visibleTabs().size)
        assertEquals(5,expanded.normalizedTabs().size)
    }

    @Test fun separateListsCanReplaceBuiltins() {
        val extra = Category.custom("Albums",CategoryIcon.DISC)
        val result = (tabs+extra).withTabs(listOf(extra.id,custom.id)).visibleTabs()
        assertEquals(listOf("Albums","Series"),result.map { it.label })
    }
}
