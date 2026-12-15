package dev.folio.ui

// Traverse only the exact, four-connected interior. Fringe pixels never seed more flood.
internal fun flood(source: IntArray, width: Int, seed: Int, color: Int,
                   changed: (Int, Int) -> Unit): IntArray {
    val target = source[seed]
    val out = source.copyOf()
    if (target == color) return out
    val queue = IntArray(out.size)
    var head = 0
    var tail = 0
    fun blend(edge: Int, alpha: Int): Int {
        fun channel(shift: Int): Int {
            val a = (edge ushr shift) and 255
            val b = (color ushr shift) and 255
            return ((a * alpha + b * (255-alpha) + 127) / 255) shl shift
        }
        return -0x1000000 or channel(16) or channel(8) or channel(0)
    }
    fun visit(i: Int, step: Int) {
        if (out[i] != source[i]) return
        val edge = source[i]
        val alpha = edge ushr 24
        if (edge == target) {
            out[i] = color
            queue[tail++] = i
        } else if (target ushr 24 == 0 && alpha in 1..254) {
            // Composite the original antialiased stroke over the new opaque pigment.
            out[i] = blend(edge, alpha)
            // A sloped brush can cover two pixels. Stop at the opaque core or falling coverage.
            val next = i + step
            if (next in source.indices && (step != 1 && step != -1 || next / width == i / width)) {
                val coverage = source[next] ushr 24
                if (coverage > alpha && coverage < 255) {
                    out[next] = blend(source[next], coverage)
                    changed(next % width, next / width)
                }
            }
        } else return
        changed(i % width, i / width)
    }
    visit(seed, 0)
    while (head < tail) {
        val p = queue[head++]
        val x = p % width
        if (x > 0) visit(p-1, -1)
        if (x+1 < width) visit(p+1, 1)
        if (p >= width) visit(p-width, -width)
        if (p+width < out.size) visit(p+width, width)
    }
    return out
}
