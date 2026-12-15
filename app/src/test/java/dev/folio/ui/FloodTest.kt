package dev.folio.ui

import org.junit.Assert.*
import org.junit.Test

class FloodTest {
    private val red = 0xffff0000.toInt()
    private val ink = 0xff000000.toInt()

    @Test fun blendsTwoEdgePixelsWithoutCrossingStroke() {
        val source = intArrayOf(0, 0x40000000, 0x80000000.toInt(), ink, 0x40000000, 0)
        val changes = mutableSetOf<Int>()
        val result = flood(source, 6, 0, red) { x, _ -> changes.add(x) }
        assertArrayEquals(intArrayOf(red, 0xffbf0000.toInt(), 0xff7f0000.toInt(), ink, 0x40000000, 0), result)
        assertEquals(setOf(0,1,2), changes)
        assertEquals(0, source[0])
    }

    @Test fun closedShapeAndDiagonalContact() {
        val src = IntArray(49)
        for (y in 1..5) for (x in 1..5) {
            if (x == 1 || x == 5 || y == 1 || y == 5) src[y*7+x] = ink
        }
        src[8] = 0
        val out = flood(src, 7, 24, red) { _, _ -> }
        assertEquals(9, out.count { it == red })
        assertEquals(0, out[8])
        assertEquals(0, out[0])
    }

    @Test fun doesNotWrapAcrossRows() {
        val src = intArrayOf(ink, ink, 0, 0, ink, ink)
        assertEquals(1, flood(src, 3, 2, red) { _, _ -> }.count { it == red })
    }
}
