package dev.folio.ui

import kotlin.math.*

/**
 * A shared displacement grid in dp. The background uses the nodes directly;
 * the finer dot matrix of the counter samples the same flow between them.
 */
internal class DotField(val width: Float, val height: Float) {
    // Two extra nodes at each edge allow dots to drift into the visible area.
    val pitch = max(10f, sqrt(width * height / 6600f))
    val columns = ceil(width / pitch).toInt() + 5
    val rows = ceil(height / pitch).toInt() + 5
    val left = (width - pitch * (columns - 1)) / 2
    val top = (height - pitch * (rows - 1)) / 2
    private val count = columns * rows
    val x = FloatArray(count) { left + it % columns * pitch }
    val y = FloatArray(count) { top + it / columns * pitch }
    val dx = FloatArray(count)
    val dy = FloatArray(count)
    private val vx = FloatArray(count)
    private val vy = FloatArray(count)

    // Broad, overlapping pools of varying depth keep the grid from moving as one sheet.
    private val depth = FloatArray(count) {
        val w = .52f + .28f * sin(x[it] * .031f + y[it] * .017f) +
            .24f * cos(y[it] * .036f - x[it] * .012f)
        13f * w.coerceIn(.05f, 1f).pow(1.6f)
    }

    /** Deposit momentum along the entire stroke, including the gaps between input samples. */
    fun disturb(startX: Float, startY: Float, endX: Float, endY: Float, down: Boolean) {
        val mx = endX - startX
        val my = endY - startY
        val distance = hypot(mx, my)
        if (!down && distance < .01f) return
        val steps = ceil(distance / 10f).toInt().coerceIn(1, 128)
        val radius = 74f
        for (step in 1..steps) {
            val part = (step - .5f) / steps
            val cx = startX + part * mx
            val cy = startY + part * my
            val first = max(0, ((cx - radius - left) / pitch).toInt())
            val last = min(columns - 1, ((cx + radius - left) / pitch).toInt())
            val firstRow = max(0, ((cy - radius - top) / pitch).toInt())
            val lastRow = min(rows - 1, ((cy + radius - top) / pitch).toInt())
            val impulse = if (down) 445f else 11f * distance / steps
            for (r in firstRow..lastRow) for (col in first..last) {
                val i = r * columns + col
                val rx = x[i] - cx
                val ry = y[i] - cy
                val d2 = rx * rx + ry * ry
                if (d2 >= radius * radius) continue
                val f = 1f - d2 / (radius * radius)
                val weight = f * f * f
                val outward = impulse / sqrt(d2 + 64f)
                vx[i] += (rx * outward + 7f * mx / steps) * weight
                vy[i] += (ry * outward + 7f * my / steps) * weight
            }
        }
    }

    /** Substeps keep the spring stable on 60/90/120 Hz screens and after a missed frame. */
    fun advance(seconds: Float, tiltX: Float, tiltY: Float): Boolean {
        val dt = seconds.coerceIn(0f, .05f)
        val steps = ceil(dt * 100).toInt().coerceAtLeast(1)
        val h = dt / steps
        var moving = false
        for (i in dx.indices) {
            val targetX = depth[i] * tiltX
            val targetY = depth[i] * tiltY
            var px = dx[i] - targetX
            var py = dy[i] - targetY
            var u = vx[i]
            var v = vy[i]
            if (px == 0f && py == 0f && u == 0f && v == 0f) continue
            val speed2 = u * u + v * v
            if (speed2 > 760f * 760f) {
                val limit = 760f / sqrt(speed2)
                u *= limit
                v *= limit
            }
            repeat(steps) {
                u -= (105f * px + 13f * u) * h
                v -= (105f * py + 13f * v) * h
                px += u * h
                py += v * h
            }
            if (px * px + py * py < .0025f && u * u + v * v < .16f) {
                px = 0f
                py = 0f
                u = 0f
                v = 0f
            } else moving = true
            dx[i] = targetX + px
            dy[i] = targetY + py
            vx[i] = u
            vy[i] = v
        }
        return moving
    }

    fun sample(values: FloatArray, atX: Float, atY: Float): Float {
        val gx = ((atX - left) / pitch).coerceIn(0f, columns - 1f)
        val gy = ((atY - top) / pitch).coerceIn(0f, rows - 1f)
        val col = min(gx.toInt(), columns - 2)
        val row = min(gy.toInt(), rows - 2)
        val i = row * columns + col
        val a = gx - col
        val b = gy - row
        val upper = values[i] + a * (values[i + 1] - values[i])
        val lower = values[i + columns] + a * (values[i + columns + 1] - values[i + columns])
        return upper + b * (lower - upper)
    }
}
