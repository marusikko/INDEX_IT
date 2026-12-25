package dev.folio.ui

import android.os.Build
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.max

// All coordinates in the effects below are physical pixels. Never apply a shader to
// the whole window while the control is at rest: the selected lens only needs the rail.
private const val LENS = """
uniform shader scene;
uniform float2 center;
uniform float2 halfSize;
uniform float dark;
half4 main(float2 p) {
    float2 local = p - center;
    float r = min(halfSize.x, halfSize.y);
    float2 v = local - clamp(local, -halfSize + r, halfSize - r);
    float d = length(v) - r;
    float2 n = v / max(0.001, length(v));
    float bevel = smoothstep(-r * 0.51, 0.0, d);
    float2 shift = local * 0.074 + n * bevel * r * .21;
    half4 base = scene.eval(p);
    float shade = .28 * exp(-abs(d - r*.055) / (r*.095));
    if (d > 1.0) return base * half4(half3(1.0 - shade), 1.0);
    half4 refracted = scene.eval(p - shift);
    refracted.r = scene.eval(p - shift * 1.15).r;
    refracted.b = scene.eval(p - shift * .85).b;
    float light = dot(n, normalize(float2(-.55,-.9)));
    float spec = pow(abs(light), 4.0);
    float rim = exp(-abs(d + r * .055) / (r * .044));
    float reflection = spec * (.15 * bevel + rim * .8);
    float top = .14 * (1.0 - smoothstep(-r, -.2 * r, local.y));
    half3 rgb = mix(refracted.rgb, half3(.67,.78,.95) * refracted.a, .12 + dark * .05);
    rgb = mix(rgb, half3(refracted.a), min(.96, reflection + top));
    rgb *= 1.0 - .22 * exp(-abs(d + r*.14) / (r*.085));
    return mix(half4(rgb,refracted.a), base, smoothstep(-1.0,1.0,d));
}
"""

private const val WAVE = """
uniform shader scene;
uniform float2 origin;
uniform float radius;
uniform float band;
uniform float amplitude;
half4 main(float2 p) {
    float2 v = p - origin;
    float dist = length(v);
    float phase = (dist - radius) / band;
    if (abs(phase) > 3.0) return scene.eval(p);
    float power = exp(-phase * phase) * amplitude;
    float2 bend = (v / max(1.0,dist)) * sin(phase*3.4) * power * band * .39;
    half4 c = scene.eval(p - bend);
    c.r = scene.eval(p - bend * 1.09).r;
    c.b = scene.eval(p - bend * .91).b;
    float shine = exp(-abs(phase+.07)*19.0)*.51 + .09;
    c.rgb = mix(c.rgb, half3(c.a), power*shine);
    return c;
}
"""

@RequiresApi(33)
@Composable
private fun Modifier.optics(source: String, uniforms: GraphicsLayerScope.(RuntimeShader) -> Unit): Modifier {
    val shader = remember(source) { runCatching { RuntimeShader(source) }.getOrNull() } ?: return this
    return graphicsLayer {
        uniforms(shader)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "scene").asComposeRenderEffect()
    }
}

@Composable
internal fun Modifier.railLens(slots: Int, position: () -> Float): Modifier {
    if (glass2 || !glass || Build.VERSION.SDK_INT < 33) return this
    val dark = night
    return optics(LENS) { shader ->
        val inset = 5.dp.toPx()
        val stride = (size.width - 2 * inset) / slots
        shader.setFloatUniform("center", inset + (position() + .5f) * stride, size.height / 2f)
        shader.setFloatUniform("halfSize", max(1f, stride * .5f - 1.dp.toPx()), 23.dp.toPx())
        shader.setFloatUniform("dark", if (dark) 1f else 0f)
    }
}

internal fun waveRadius(width: Float, height: Float, origin: Offset): Float =
    hypot(max(origin.x, width - origin.x), max(origin.y, height - origin.y))

@Composable
internal fun Modifier.glassWave(origin: Offset, progress: () -> Float): Modifier {
    if (overcast) return this
    if (Build.VERSION.SDK_INT < 33) return this
    return optics(WAVE) { shader ->
        val t = progress()
        val band = 50.dp.toPx()
        shader.setFloatUniform("origin", origin.x, origin.y)
        shader.setFloatUniform("radius", waveRadius(size.width, size.height, origin) * t)
        shader.setFloatUniform("band", band)
        shader.setFloatUniform("amplitude", minOf(1f, (1f-t) * 7f))
    }
}
