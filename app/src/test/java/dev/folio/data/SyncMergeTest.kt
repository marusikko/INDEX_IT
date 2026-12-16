package dev.folio.data

import org.junit.Assert.*
import org.junit.Test
import dev.folio.ui.layoutFor

class SyncMergeTest {
    private val item=Entry(14,"Title",Kind.BOOK,2023,Stage.PLANNED)
    private val base=mapOf(item.id to fingerprint(item))
    @Test fun neverDeleteOnAbsence() {
        assertEquals(listOf(item),reconcile(listOf(item),emptyList(),base))
        assertEquals(listOf(item),reconcile(emptyList(),listOf(item),base))
    }
    @Test fun singleSideChange() {
        val edit=item.copy(rating=8)
        assertEquals(edit,reconcile(listOf(item),listOf(edit),base).single())
        assertEquals(edit,reconcile(listOf(edit),listOf(item),base).single())
    }
    @Test fun preserveBothConflictingEdits() {
        val a=item.copy(rating=2)
        val b=item.copy(rating=8)
        val result=reconcile(listOf(a),listOf(b),base)
        assertEquals(listOf(2,8),result.map { it.rating })
        assertEquals(result,reconcile(result,listOf(b),base))
    }
    @Test fun posterSizes() {
        for(count in listOf(1,3,17,123,1000,50000)) {
            val (cols,width)=layoutFor(count)
            val rows=(count+cols-1)/cols
            assertTrue(cols*rows>=count && (rows-1)*cols<count)
            assertTrue(width/cols>=3)
        }
    }
}
