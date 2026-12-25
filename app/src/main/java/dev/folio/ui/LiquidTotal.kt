package dev.folio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.*

// 9 × 13 dots, with round shoulders and a two-dot gap between figures.
private val numerals = listOf(
    listOf(
        "..#####..", ".#######.", "###...###", "##.....##", "##.....##",
        "##.....##", "##.....##", "##.....##", "##.....##", "##.....##",
        "###...###", ".#######.", "..#####.."
    ),
    listOf(
        "....##...", "...###...", "..####...", ".#####...", ".##.##...",
        "....##...", "....##...", "....##...", "....##...", "....##...",
        "....##...", ".#######.", ".#######."
    ),
    listOf(
        "..#####..", ".#######.", "###...###", "##.....##", ".......##",
        "......###", ".....###.", "....###..", "...###...", "..###....",
        ".###.....", "#########", "#########"
    ),
    listOf(
        ".#######.", ".#######.", "......##.", ".....##..", "....##...",
        "...####..", "...#####.", "......###", ".......##", "##.....##",
        "###...###", ".#######.", "..#####.."
    ),
    listOf(
        ".....###.", "....####.", "....####.", "...##.##.", "..###.##.",
        "..##..##.", ".##...##.", "###...##.", "#########", "#########",
        "......##.", "......##.", "......##."
    ),
    listOf(
        ".########", ".########", ".##......", ".##......", "###.###..",
        "########.", "###...###", ".......##", ".......##", "##.....##",
        "###...###", ".#######.", "..#####.."
    ),
    listOf(
        "..#####..", ".#######.", "###...###", "##.......", "##.......",
        "##.####..", "########.", "###...###", "##.....##", "##.....##",
        "###...###", ".#######.", "..#####.."
    ),
    listOf(
        "#########", "#########", ".......##", "......###", "......##.",
        ".....###.", ".....##..", "....###..", "....##...", "...###...",
        "...##....", "..###....", "..##....."
    ),
    listOf(
        "..#####..", ".#######.", "###...###", "##.....##", "###...###",
        ".#######.", "..#####..", ".#######.", "###...###", "##.....##",
        "###...###", ".#######.", "..#####.."
    ),
    listOf(
        "..#####..", ".#######.", "###...###", "##.....##", "##.....##",
        "###...###", ".########", "..####.##", ".......##", ".......##",
        "###...###", ".#######.", "..#####.."
    )
).map { rows ->
    rows.joinToString("").mapIndexedNotNull { index, ch -> index.takeIf { ch == '#' } }.toIntArray()
}

internal fun DrawScope.drawLiquidTotal(
    motion: LiquidMotion, header: Float, text: String, progress: Float, hidden: Float, collapse: Float
) {
    motion.frame
    val field = motion.field
    val signal = Signal
    val pitch = min(size.height / 18f, size.width / (text.length * 11f + 2))
    val left = center.x - (text.length * 11 - 3) * pitch / 2
    val mid = center.y - hidden * .76f
    val unit = density * motion.scale
    val inset = (field.width - size.width / unit) / 2
    text.forEachIndexed { col, digit ->
        for (dot in numerals[digit.digitToInt()]) {
            val seed = (dot * 47 + col * 13) % 113 / 113f
            val phase = if (progress < .43f) (progress - seed * .15f) / .28f
                else 1f - (progress - .43f - seed * .22f) / .35f
            val spread = max(phase, collapse * (1.75f + seed) - .08f).coerceIn(0f, 1f)
            if (spread >= 1f) continue
            val x = left + (col * 11 + dot % 9 + (seed - .5f) * 8f * spread) * pitch
            val y = mid + (dot / 9 - 6 + ((dot * 23 % 29) / 29f - .5f) * 7f * spread) * pitch
            val gx = x / unit + inset
            val gy = y / unit + header
            val dx = field.sample(field.dx, gx, gy) * unit
            val dy = field.sample(field.dy, gx, gy) * unit
            drawCircle(signal, pitch * .414f * (1f - spread),
                Offset(x + dx, y + dy), alpha = 1f - spread)
        }
    }
}
