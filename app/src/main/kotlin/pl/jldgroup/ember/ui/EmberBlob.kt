package pl.jldgroup.ember.ui

import android.graphics.RuntimeShader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import kotlinx.coroutines.delay
import pl.jldgroup.ember.session.Phase
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The heart of the app. Shape: seven gaussian metaballs on lissajous orbits, contour frayed
 * by noise. Texture: fbm on a sin-free hash with BOUNDED flow offsets (a sin-hash with
 * unbounded time produced square artifacts on the phone GPU). The colour field churns
 * IN PLACE via domain warping — patches morph where they are instead of sliding across
 * the shape. No rotation anywhere: state changes only recolour, inflate and accelerate,
 * so start/stop can't lurch. Voice inflates the balls, stretches orbits, deepens the
 * fraying and speeds the churn.
 */
private const val BLOB_SHADER = """
uniform float2 uSize;
uniform float uLevel;      // smoothed mic level 0..1
uniform float uMorph;      // 0 idle -> 1 recording
uniform float uSpin;       // 0 -> 1 processing (pulse, no rotation)
uniform float uDark;       // 0 cream background, 1 charcoal
// everything below depends on time alone, so the CPU computes it once per frame
// instead of the GPU once per pixel
uniform float2 uDrift;
uniform float2 uFlow1;
uniform float2 uFlow2;
uniform float uGrow;
uniform float2 uBall[6];

// sin-free hash — stable on mobile GPUs where fract(sin(big)) falls apart
float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i),                    hash12(i + float2(1.0, 0.0)), u.x),
               mix(hash12(i + float2(0.0, 1.0)), hash12(i + float2(1.0, 1.0)), u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = p * 2.13 + float2(7.3, 3.1);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 frag) {
    // zoomed out a touch so the glow has room to breathe inside the canvas
    float2 uv = (frag - 0.5 * uSize) / min(uSize.x, uSize.y) * 1.18;
    // nothing is ever visible outside this circle; skipping it saves a quarter of the work
    float r = length(uv);
    if (r > 0.58) return half4(0.0);
    float voice = uLevel * uMorph;
    float2 p = uv - uDrift;

    // the warp field is the only thing that moves; the colour/contour noise reads
    // through it, so patches churn in place instead of streaming in one direction.
    // voice pushes extra motion INTO the noise itself, so speech visibly stirs the texture
    float2 warp = float2(fbm(p * 1.8 + uFlow1), fbm(p * 1.8 - uFlow2)) - 0.5;

    // organic fraying of the silhouette — deepens sharply with voice
    p += warp * (0.05 + 0.16 * uMorph * (0.2 + 0.8 * uLevel) + 0.03 * uSpin);

    float grow = uGrow;

    float2 q;
    float g;
    float field = 0.0;
    half3 acc = half3(0.0);

    g = exp(-dot(p, p) / (0.040 * grow)); field += g; acc += half(g) * half3(1.00, 0.55, 0.35);

    q = p - uBall[0];
    g = exp(-dot(q, q) / (0.042 * grow)); field += g; acc += half(g) * half3(1.00, 0.78, 0.45);

    q = p - uBall[1];
    g = exp(-dot(q, q) / (0.036 * grow)); field += g; acc += half(g) * half3(1.00, 0.48, 0.30);

    q = p - uBall[2];
    g = exp(-dot(q, q) / (0.030 * grow)); field += g; acc += half(g) * half3(0.91, 0.22, 0.25);

    q = p - uBall[3];
    g = exp(-dot(q, q) / (0.026 * grow)); field += g; acc += half(g) * half3(1.00, 0.56, 0.64);

    q = p - uBall[4];
    g = exp(-dot(q, q) / (0.022 * grow)); field += g; acc += half(g) * half3(1.00, 0.36, 0.20);

    q = p - uBall[5];
    g = exp(-dot(q, q) / (0.019 * grow)); field += g; acc += half(g) * half3(1.00, 0.85, 0.62);

    half3 ballCol = acc / half(max(field, 0.001));

    // molten noise gradient, churning in place through the warp field;
    // voice cranks the warp so the texture itself churns harder while speaking
    float wamp = 1.1 + 0.9 * voice;
    float m1 = fbm(p * 2.3 + wamp * warp);
    float m2 = fbm(p * 1.9 + wamp * float2(warp.y, warp.x) + 4.7);

    // recording palette spans dark crimson -> bright salmon, so the red stays a GRADIENT
    half3 A = mix(half3(1.00, 0.82, 0.50), half3(0.42, 0.01, 0.09), half(uMorph)); // amber -> darkest crimson
    half3 B = mix(half3(1.00, 0.52, 0.32), half3(0.96, 0.16, 0.16), half(uMorph)); // coral -> bright scarlet
    half3 C = mix(half3(0.92, 0.25, 0.27), half3(1.00, 0.44, 0.16), half(uMorph)); // red   -> hot orange-red
    half3 D = mix(half3(1.00, 0.58, 0.66), half3(1.00, 0.56, 0.50), half(uMorph)); // rose  -> light salmon

    // wide, partial bands: colours flow into each other instead of hard camo patches
    half3 col = mix(A, B, half(0.85 * smoothstep(0.28, 0.62, m1)));
    col = mix(col, C, half(0.80 * smoothstep(0.44, 0.74, m2)));
    col = mix(col, D, half(0.70 * smoothstep(0.54, 0.84, 0.5 * m1 + 0.5 * m2)));
    col = mix(col, ballCol, half(0.25));

    // hot molten centre when speaking loudly — noise keeps it textured, not flat
    col = mix(col, half3(1.00, 0.55, 0.32),
              half(voice * smoothstep(1.5, 2.6, field) * (0.45 + 0.55 * m1)));

    float core = smoothstep(0.68, 1.05, field);
    // wide misty glow riding the gaussian tails, shaped by in-place noise
    float halo = pow(smoothstep(0.004, 0.85, field), 0.85);
    halo *= 0.55 + 0.45 * fbm(p * 2.6 + 1.3 * warp + 2.9);
    halo *= 0.70 + 0.30 * uLevel;
    halo *= 1.0 - 0.38 * uDark;

    float edge = 1.0 - smoothstep(0.44, 0.58, r);
    float alpha = clamp(core + halo * 0.85, 0.0, 1.0) * edge;

    // on cream the glow is light mist; on charcoal it has to be light given off by embers,
    // because a pale veil over black reads as fog
    half3 haloDay = mix(half3(1.00, 0.88, 0.75), half3(1.00, 0.42, 0.34), half(uMorph));
    half3 haloNight = mix(half3(1.00, 0.44, 0.20), half3(0.95, 0.18, 0.16), half(uMorph));
    half3 haloTint = mix(haloDay, haloNight, half(uDark));

    half3 outCol = mix(mix(col, haloTint, half(0.45)), col, half(core));

    // film grain: fine per-pixel speckle + coarser clumps, strongest on the body
    float g1 = hash12(frag) - 0.5;
    float g2 = vnoise(frag * 0.31 + 17.0) - 0.5;
    float grain = g1 * 0.65 + g2 * 0.45;
    outCol += half3(half(grain * (0.085 * core + 0.03)));

    return half4(outCol * half(alpha), half(alpha));
}
"""

/** The motion of the blob: integrates time on the CPU and fills in the shader's uniforms. */
private class BlobMotion {
    // Double: a Float runs out of precision after a few hours of accumulated time
    private var time = 0.0
    private var level = 0f
    private val balls = FloatArray(12)

    val isLevelSettled: Boolean get() = level < 0.004f

    fun advance(dt: Float, target: Float, morph: Float, spin: Float) {
        // all motion integrates here — changing speed never causes jumps
        time += dt * (0.9f + 0.5f * morph + 0.4f * spin + 1.3f * level * morph)
        // fast attack, slow release, the same at any refresh rate
        val tau = if (target > level) 0.020f else 0.095f
        level += (target - level) * (1f - exp(-dt / tau))
    }

    fun apply(shader: RuntimeShader, width: Float, height: Float, morph: Float, spin: Float) {
        val t = time
        val voice = level * morph
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uLevel", level)
        shader.setFloatUniform("uMorph", morph)
        shader.setFloatUniform("uSpin", spin)
        // lazy drift of the whole cluster — identical in every state, so nothing lurches
        shader.setFloatUniform(
            "uDrift",
            (0.035 * (sin(t * 0.311) + 0.5 * sin(t * 0.727))).toFloat(),
            (0.035 * (cos(t * 0.253) + 0.5 * cos(t * 0.593))).toFloat(),
        )
        // flow through noise space on bounded circles — coordinates never grow.
        // voice pushes extra motion INTO the noise itself, so speech visibly stirs the texture
        val vx = 0.55 * voice * sin(t * 1.9)
        val vy = 0.55 * voice * cos(t * 1.7)
        shader.setFloatUniform("uFlow1", (2.1 * sin(t * 0.093) + vx).toFloat(), (1.7 * cos(t * 0.071) + vy).toFloat())
        shader.setFloatUniform("uFlow2", (1.6 * cos(t * 0.117) + vx).toFloat(), (2.3 * sin(t * 0.083) + vy).toFloat())
        // voice inflates every ball; processing adds a gentle heartbeat pulse
        val grow = (1.0 + 0.65 * voice + 0.12 * spin) * (1.0 + 0.05 * spin * sin(t * 2.6))
        shader.setFloatUniform("uGrow", grow.toFloat())
        // voice stretches the orbits outward, and each ball dances with its own rhythm — the
        // shape DEFORMS asymmetrically instead of just zooming
        val orb = 1.0 + 0.40 * voice
        for (i in 0 until 6) {
            val o = ORBITS[i]
            val reach = orb * (1.0 + o[0] * voice * sin(o[1] * t + o[2]))
            balls[2 * i] = (reach * o[3] * sin(o[4] * t + o[5])).toFloat()
            balls[2 * i + 1] = (reach * o[6] * cos(o[7] * t + o[8])).toFloat()
        }
        shader.setFloatUniform("uBall", balls)
    }

    private companion object {
        /** dance depth, rate, phase; then radius, rate and phase of the orbit in x and in y */
        val ORBITS = arrayOf(
            doubleArrayOf(0.28, 4.1, 0.5, 0.15, 0.41, 0.0, 0.12, 0.35, 1.7),
            doubleArrayOf(0.26, 3.3, 2.0, 0.17, 0.29, 2.1, 0.15, 0.47, 0.6),
            doubleArrayOf(0.31, 4.7, 3.4, 0.12, 0.53, 4.0, 0.16, 0.31, 3.2),
            doubleArrayOf(0.24, 3.9, 1.2, 0.16, 0.37, 5.3, 0.11, 0.59, 2.4),
            doubleArrayOf(0.33, 5.3, 4.1, 0.10, 0.61, 1.1, 0.14, 0.43, 5.0),
            doubleArrayOf(0.27, 4.4, 5.6, 0.14, 0.23, 3.6, 0.10, 0.67, 4.4),
        )
    }
}

/** Below the display's refresh rate on purpose: a resting blob drifts too slowly to show it. */
private const val IDLE_FRAME_MS = 22L

/** [level] is read once per frame and never recomposes anything. */
@Composable
fun EmberBlob(
    phase: Phase,
    level: () -> Float,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val shader = remember { RuntimeShader(BLOB_SHADER) }
    val brush = remember { ShaderBrush(shader) }
    val dark = EmberColors.isDark
    val motion = remember { BlobMotion() }

    // the frame loop below runs once — it must read CURRENT values, not the ones
    // captured at first composition (that bug froze the mic level at 0)
    val levelNow by rememberUpdatedState(level)
    val resting by rememberUpdatedState(phase == Phase.IDLE)

    // bumping this redraws; the values themselves live in [motion]
    var frame by remember { mutableIntStateOf(0) }

    val morph = animateFloatAsState(
        targetValue = when (phase) {
            Phase.RECORDING -> 1f
            Phase.PAUSED -> 0.55f
            else -> 0f
        },
        animationSpec = tween(700), label = "morph"
    )
    val spin = animateFloatAsState(
        targetValue = if (phase == Phase.PROCESSING) 1f else 0f,
        animationSpec = tween(900), label = "spin"
    )

    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = 0L
        while (true) {
            if (resting && motion.isLevelSettled && morph.value < 0.01f && spin.value < 0.01f) {
                delay(IDLE_FRAME_MS)
            }
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                motion.advance(dt, levelNow(), morph.value, spin.value)
                frame++
            }
        }
    }

    Canvas(modifier) {
        frame
        motion.apply(shader, size.width, size.height, morph.value, spin.value)
        shader.setFloatUniform("uDark", if (dark) 1f else 0f)
        drawRect(brush)
    }
}
