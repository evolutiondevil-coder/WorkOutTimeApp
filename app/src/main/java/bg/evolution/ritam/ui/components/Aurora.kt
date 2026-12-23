package bg.evolution.ritam.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import kotlin.math.cos
import kotlin.math.sin

/**
 * Light of the activity's colours flowing behind the content. On Android 13 and later it is a
 * shader: silk-like folds of light with a touch of noise, so the dark gradients have no visible
 * bands. Older phones get three soft glows. It moves only while [clock] is awake.
 */
@Composable
fun AuroraBackground(accent: Accent, modifier: Modifier = Modifier, intensity: Float = 1f, clock: LivingClock = rememberLivingClock(accent)) {
    val c = LocalRitam.current
    val main by animateColorAsState(accent.main, tween(900), label = "auroraMain")
    val deep by animateColorAsState(accent.deep, tween(900), label = "auroraDeep")
    val glow by animateColorAsState(accent.glow, tween(900), label = "auroraGlow")
    val strength by animateFloatAsState(intensity, tween(700), label = "auroraIntensity")
    val silk = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { Silk() }.getOrNull() else null }
    Canvas(modifier.fillMaxSize()) {
        val a = (if (c.dark) 0.62f else 0.30f) * strength
        // A canvas in memory (a screenshot by some tools) can't run shaders.
        if (silk != null && Build.VERSION.SDK_INT >= 33 && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawRect(silk.brush(size.width, size.height, clock.time, a, c.background, main, deep, glow))
        } else {
            glows(clock.time * 0.35f, a * 0.7f, c.background, main, deep)
        }
    }
}

private fun DrawScope.glows(phase: Float, a: Float, background: Color, main: Color, deep: Color) {
    drawRect(background)
    val w = size.width
    val h = size.height
    blob(Offset(w * (0.15f + 0.12f * cos(phase)), h * (0.06f + 0.04f * sin(phase))), w * 0.95f, main.copy(alpha = a))
    blob(Offset(w * (0.98f + 0.07f * sin(phase * 2)), h * (0.26f + 0.05f * cos(phase))), w * 0.75f, deep.copy(alpha = a * 0.8f))
    blob(Offset(w * (0.35f + 0.15f * sin(phase)), h * (1.02f + 0.03f * cos(phase * 2))), w * 0.85f, deep.copy(alpha = a * 0.45f))
}

private fun DrawScope.blob(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
}

@RequiresApi(33)
private class Silk {
    private val shader = RuntimeShader(SILK)

    fun brush(w: Float, h: Float, time: Float, strength: Float, background: Color, main: Color, deep: Color, glow: Color): ShaderBrush {
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("strength", strength)
        shader.setColorUniform("bg", background.toArgb())
        shader.setColorUniform("mainC", main.toArgb())
        shader.setColorUniform("deepC", deep.toArgb())
        shader.setColorUniform("glowC", glow.toArgb())
        // A new brush each time, or the canvas would keep the picture it already has.
        return ShaderBrush(shader)
    }
}

private const val SILK = """
uniform float2 size;
uniform float time;
uniform float strength;
layout(color) uniform half4 bg;
layout(color) uniform half4 mainC;
layout(color) uniform half4 deepC;
layout(color) uniform half4 glowC;

half4 main(float2 p) {
    float2 uv = p / size.x;
    float t = time * 0.16;
    float2 q = uv * 1.15;
    q += 0.42 * sin(1.6 * q.yx + float2(t, 1.7 - t * 0.8));
    q += 0.24 * sin(3.1 * q.yx + float2(2.1 - t * 1.1, t * 0.9));
    q += 0.12 * sin(5.7 * q.yx + float2(t * 0.7, 4.2 + t));
    float fold = 0.5 + 0.5 * sin(3.4 * q.x + 1.3 * q.y + 0.6);
    float ridge = pow(fold, 3.0);
    float hue = 0.5 + 0.5 * cos(2.1 * q.y - 1.2 * q.x);
    // Brightest at the top, gone by two thirds of the way down, a breath of colour at the bottom.
    float y = p.y / size.y;
    float top = 1.0 - smoothstep(0.05, 0.72, y);
    float low = smoothstep(0.82, 1.08, y) * 0.35;
    float light = (0.30 + 0.70 * ridge) * top * top + low * fold;
    half3 col = mix(deepC.rgb, mainC.rgb, half(hue));
    col = mix(col, glowC.rgb, half(ridge * 0.28 * top));
    float noise = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    half3 rgb = mix(bg.rgb, col, half(clamp(light * strength, 0.0, 1.0))) + half(noise * 0.012);
    return half4(clamp(rgb, half3(0.0), half3(1.0)), 1.0);
}
"""
