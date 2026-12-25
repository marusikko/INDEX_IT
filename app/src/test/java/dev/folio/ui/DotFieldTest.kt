package dev.folio.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class DotFieldTest {
    @Test fun pressureIsLocalAndReturnsToRest() {
        val grid = DotField(360f, 720f)
        grid.disturb(180f, 110f, 180f, 110f, down = true)
        assertTrue(grid.advance(.016f, 0f, 0f))
        assertTrue(grid.sample(grid.dx, 160f, 110f) < 0f)
        assertTrue(grid.sample(grid.dx, 200f, 110f) > 0f)
        assertEquals(0f, grid.sample(grid.dy, 180f, 250f), 0f)
        repeat(150) { grid.advance(1f / 60, 0f, 0f) }
        assertFalse(grid.advance(.016f, 0f, 0f))
        assertTrue(grid.dx.all { it == 0f } && grid.dy.all { it == 0f })
    }

    @Test fun fastStrokeReachesCounterBetweenSamples() {
        val grid = DotField(380f, 800f)
        grid.disturb(20f, 120f, 360f, 120f, down = false)
        grid.advance(.016f, 0f, 0f)
        assertTrue(grid.sample(grid.dx, 190f, 120f) > 1f)
        assertTrue(grid.sample(grid.dy, 190f, 105f) < 0f)
    }

    @Test fun tiltVariesAcrossScreenAndSettles() {
        val grid = DotField(360f, 720f)
        repeat(180) { grid.advance(1f / 90, -.8f, 0f) }
        assertFalse(grid.advance(.016f, -.8f, 0f))
        assertTrue(grid.dx.all { it in -11f..0f })
        assertTrue(grid.dx.max() - grid.dx.min() > 5f)
        assertTrue(grid.dy.all { it == 0f })
        repeat(45) { grid.advance(.05f, 0f, 0f) }
        assertTrue(grid.dx.all { abs(it) < .01f })
    }

    @Test fun repeatedGesturesAreBoundedOnLargeAndSmallScreens() {
        for (width in listOf(250f, 1100f)) {
            val grid = DotField(width, width * 2)
            repeat(60) {
                grid.disturb(width / 2, 80f, width / 2, 80f, down = true)
                grid.advance(.1f, 0f, 1f)
            }
            assertTrue(grid.dx.all { abs(it) < 100f })
            assertTrue(grid.dy.all { abs(it) < 100f })
        }
    }
}
