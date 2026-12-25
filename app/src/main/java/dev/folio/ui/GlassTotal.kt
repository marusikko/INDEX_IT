package dev.folio.ui

import android.graphics.Canvas as NativeCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.min
import kotlin.math.sin

// A single, continuous centreline per numeral lets an open stroke close into a loop
// without cross-fading two pieces of text or trying to interpolate incompatible fonts.
private const val SAMPLES = 96
private const val PITCH = 78f

private fun trace(draw: Path.() -> Unit): FloatArray {
    val measure = PathMeasure(Path().apply(draw), false)
    val points = FloatArray(2 * SAMPLES)
    val p = FloatArray(2)
    repeat(SAMPLES) {
        measure.getPosTan(measure.length * it / (SAMPLES - 1), p, null)
        points[it * 2] = p[0]
        points[it * 2 + 1] = p[1]
    }
    return points
}

private val glyphs by lazy {
    listOf(
        trace {
            moveTo(0f, -38f)
            cubicTo(25f, -38f, 23f, -12f, 23f, 0f)
            cubicTo(23f, 12f, 25f, 38f, 0f, 38f)
            cubicTo(-25f, 38f, -23f, 12f, -23f, 0f)
            cubicTo(-23f, -12f, -25f, -38f, 0f, -38f)
        },
        trace { moveTo(-16f, -21f); lineTo(5f, -38f); lineTo(5f, 38f) },
        trace {
            moveTo(-22f, -20f)
            cubicTo(-17f, -48f, 26f, -43f, 21f, -13f)
            cubicTo(19f, 3f, -15f, 18f, -23f, 37f)
            lineTo(23f, 37f)
        },
        trace {
            moveTo(-21f, -37f); lineTo(20f, -37f); lineTo(-4f, -5f)
            cubicTo(34f, -11f, 29f, 38f, 0f, 38f)
            quadTo(-17f, 38f, -23f, 24f)
        },
        trace { moveTo(12f, 38f); lineTo(12f, -38f); lineTo(-25f, 13f); lineTo(25f, 13f) },
        trace {
            moveTo(19f, -37f); lineTo(-17f, -37f); lineTo(-21f, -2f)
            cubicTo(0f, -18f, 23f, -8f, 23f, 14f)
            cubicTo(23f, 40f, -10f, 46f, -23f, 26f)
        },
        trace {
            moveTo(13f, -38f)
            cubicTo(-10f, -31f, -23f, -11f, -23f, 14f)
            cubicTo(-23f, 46f, 23f, 46f, 23f, 14f)
            cubicTo(23f, -17f, -19f, -17f, -23f, 10f)
        },
        trace { moveTo(-23f, -37f); lineTo(23f, -37f); lineTo(-12f, 38f) },
        trace {
            moveTo(0f, -38f)
            cubicTo(25f, -38f, 29f, -11f, 0f, -2f)
            cubicTo(-33f, 7f, -29f, 38f, 0f, 38f)
            cubicTo(29f, 38f, 33f, 7f, 0f, -2f)
            cubicTo(-29f, -11f, -25f, -38f, 0f, -38f)
        },
        trace {
            moveTo(-13f, 38f)
            cubicTo(10f, 31f, 23f, 11f, 23f, -14f)
            cubicTo(23f, -46f, -23f, -46f, -23f, -14f)
            cubicTo(-23f, 17f, 19f, 17f, 23f, -10f)
        }
    )
}

private class NumeralStroke(val points: FloatArray, val weight: Float) {
    // Choose the direction of travel that avoids twisting the stroke inside out.
    fun alignedTo(other: NumeralStroke): NumeralStroke {
        var cost = 0f
        for (i in points.indices) {
            val a = points[i] - other.points[i]
            val b = points[(points.lastIndex - i) xor 1] - other.points[i]
            cost += a * a - b * b
        }
        if (cost <= 0f) return this
        return NumeralStroke(FloatArray(points.size) { points[(points.lastIndex - it) xor 1] }, weight)
    }
}

// Least significant first, so 99 -> 100 grows a new leading stroke and recentres the rest.
private fun strokes(count: Int): List<NumeralStroke> {
    val digits = count.toString().padStart(2, '0').reversed()
    return digits.mapIndexed { index, digit ->
        val x = ((digits.length - 1) * .5f - index) * PITCH
        val p = glyphs[digit.digitToInt()]
        NumeralStroke(FloatArray(p.size) { p[it] + if (it % 2 == 0) x else 0f }, 1f)
    }
}

private fun drop(length: Int) = NumeralStroke(FloatArray(SAMPLES * 2) {
    if (it % 2 == 0) -length * PITCH * .5f else 0f
}, 0f)

private class FigureFlow(private val a: NumeralStroke, private val b: NumeralStroke) {
    val path = Path()
    private val p = FloatArray(SAMPLES * 2)
    private val swell = if (a.weight == 1f && b.weight == 1f && !a.points.contentEquals(b.points)) .16f else 0f

    fun weight(t: Float) = a.weight + (b.weight - a.weight) * t + swell * 4f * t * (1f - t)

    fun update(t: Float) {
        val wave = t * (1f - t) * 4f
        for (i in p.indices step 2) {
            // The crest crosses the figure from top to bottom, then the lens settles.
            val dx = b.points[i] - a.points[i]
            val dy = b.points[i + 1] - a.points[i + 1]
            val phase = t - wave * a.points[i + 1] * .0026f
            p[i] = a.points[i] + dx * phase - dy * wave * .11f
            p[i + 1] = a.points[i + 1] + dy * phase + dx * wave * .08f
        }
        path.rewind()
        path.moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1])
    }

    fun freeze(t: Float): NumeralStroke {
        update(t)
        return NumeralStroke(p.copyOf(), weight(t))
    }
}

private class Numerals(initial: Int) {
    private var target = initial
    private var flows = strokes(initial).map { FigureFlow(it, it) }
    private val clock = Animatable(1f)
    private val time: Float get() = clock.value.let { it * it * (3f - 2f * it) }

    suspend fun change(count: Int) {
        if (target == count) return
        val current = flows.map { it.freeze(time) }.dropLastWhile { it.weight <= .001f }
        val next = strokes(count)
        flows = List(maxOf(current.size, next.size)) { i ->
            val from = current.getOrNull(i) ?: drop(current.size)
            val to = next.getOrNull(i) ?: drop(next.size)
            FigureFlow(from, to.alignedTo(from))
        }
        target = count
        clock.snapTo(0f)
        clock.animateTo(1f, tween(560, easing = LinearEasing))
    }

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val glaze = LinearGradient(-9f, -46f, 9f, 46f,
        intArrayOf(0xafffebe0.toInt(), 0x61ffaaa3, 0x06ffced5, 0x5e970023, 0x20ff5043, 0xa3ffbc9a.toInt()),
        floatArrayOf(0f, .12f, .36f, .61f, .81f, 1f), Shader.TileMode.CLAMP)

    private fun NativeCanvas.layer(path: Path, weight: Float, width: Float, color: Int, y: Float = 0f, x: Float = 0f) {
        pen.strokeWidth = width * weight
        pen.color = color
        save()
        translate(x * weight, y * weight)
        drawPath(path, pen)
        restore()
    }

    fun draw(canvas: NativeCanvas, width: Float, height: Float, dark: Boolean) = with(canvas) {
        val t = time
        var length = 0f
        for (flow in flows) length += flow.weight(t)
        val unit = min(height / 130f, width / (length * PITCH))
        save()
        translate(width * .5f, height * .5f)
        scale(unit, unit)
        for (flow in flows) {
            val weight = flow.weight(t)
            if (weight < .01f) continue
            flow.update(t)
            val line = flow.path
            // A soft cast below the lens, a warm body, and opposed glints on the bevel.
            layer(line, weight, 26f, 0x0aff3020, 4f)
            layer(line, weight, 21f, 0x19f92818, 3f)
            layer(line, weight, 19f, if (dark) 0x92ff7164.toInt() else 0x5ab50e04)
            layer(line, weight, 17.5f, 0x91ff3322.toInt())
            layer(line, weight, 15.3f, 0x81ffefe5.toInt(), -1f, -.6f)
            layer(line, weight, 14.9f, 0xb6f51e14.toInt(), .55f, .32f)
            pen.shader = glaze
            layer(line, weight, 13f, -1, -.2f)
            pen.shader = null
        }
        restore()
    }
}

@Composable
internal fun GlassTotal(count: Int, modifier: Modifier, scroll: CountScroll? = null) {
    val digits = remember { Numerals(count) }
    LaunchedEffect(count) { digits.change(count) }
    Canvas(modifier.semantics { contentDescription = count.toString() }.graphicsLayer {
        if (scroll != null) {
            val p = (scroll.hidden / scroll.limit * 1.6f).coerceIn(0f, 1f)
            alpha = 1f - p * p * (3f - 2f * p)
            translationY = -scroll.hidden * .66f
            scaleX = 1f + sin(p * 3.141593f) * .09f
            scaleY = 1f - p * p * .65f
        }
    }) {
        drawIntoCanvas { digits.draw(it.nativeCanvas, size.width, size.height, night) }
    }
}
