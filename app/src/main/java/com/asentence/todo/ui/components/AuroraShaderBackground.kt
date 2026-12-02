package com.asentence.todo.ui.components

import android.graphics.RuntimeShader
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.asentence.todo.R
import com.asentence.todo.ui.theme.LocalASentenceColors
import kotlin.math.PI

enum class AuroraMood {
    AMBIENT,
    ALARM_URGENT,
}

private const val AURORA_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform half4 uBaseColor;
uniform half4 uCanvasTop;
uniform half4 uCanvasMid;
uniform half4 uCanvasBottom;
uniform half4 uGlowA;
uniform half4 uGlowB;
uniform half4 uGlowC;
uniform half4 uGlowD;
uniform float uIntensity;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float starGlint(float2 p, float scale, float t, float seed) {
    float2 gv = fract(p * scale) - 0.5;
    float2 id = floor(p * scale) + seed;
    float n = hash21(id);
    float2 offset = float2(hash21(id + 17.3), hash21(id + 41.9)) - 0.5;
    float d = length(gv - offset * 0.58);
    float mask = step(0.84, n);
    float twinkle = 0.55 + 0.45 * sin(t * (1.1 + n * 1.4) + n * 6.28318);
    float dotCore = exp(-d * d * 190.0);
    return mask * twinkle * dotCore;
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    float t = uTime;
    float2 c1 = float2(0.32 * sin(t), 0.30 * cos(t * 0.85)) + float2(-0.22, -0.28);
    float2 c2 = float2(0.36 * cos(t * 0.75 + 1.4), 0.28 * sin(t + 0.9)) + float2(0.24, -0.04);
    float2 c3 = float2(0.28 * sin(t * 1.12 + 2.6), 0.32 * cos(t * 0.65 + 2.1)) + float2(-0.14, 0.34);
    float2 c4 = float2(0.30 * cos(t * 0.92 + 3.4), 0.26 * sin(t * 1.08 + 1.7)) + float2(0.20, 0.26);

    float wave = 0.08 * sin(p.x * 4.2 + t * 1.25) * cos(p.y * 3.8 - t * 0.95);
    float d1 = length(p - c1) + wave;
    float d2 = length(p - c2) - wave * 0.85;
    float d3 = length(p - c3) + wave * 0.65;
    float d4 = length(p - c4) - wave * 0.75;

    float g1 = exp(-d1 * d1 * 2.35);
    float g2 = exp(-d2 * d2 * 2.15);
    float g3 = exp(-d3 * d3 * 2.55);
    float g4 = exp(-d4 * d4 * 2.65);

    // Sweeping oblique aurora silk ribbons (domain-warped flowing curtains)
    float warpA = 0.16 * sin(p.y * 3.2 - t * 0.72) + 0.09 * cos(p.x * 2.7 + t * 0.54);
    float bandA = (p.x * 0.72 + p.y * 0.50) + warpA - 0.14 * sin(t * 0.42);
    float ribbonA = exp(-bandA * bandA * 10.5) * (0.68 + 0.32 * sin(p.y * 4.6 + t * 0.85));

    float warpB = 0.14 * cos(p.x * 3.0 + t * 0.65) - 0.11 * sin(p.y * 3.5 - t * 0.50);
    float bandB = (p.x * 0.56 - p.y * 0.68) + warpB + 0.18 * cos(t * 0.38 + 1.2);
    float ribbonB = exp(-bandB * bandB * 12.0) * (0.64 + 0.36 * cos(p.x * 4.2 - t * 0.78));

    // Rich 3-stop diagonal full-screen canvas gradient + peripheral depth vignette
    float gradDiag = clamp(uv.x * 0.48 + uv.y * 0.62, 0.0, 1.0);
    half4 canvasCol = gradDiag < 0.5
        ? mix(uCanvasTop, uCanvasMid, gradDiag * 2.0)
        : mix(uCanvasMid, uCanvasBottom, (gradDiag - 0.5) * 2.0);
    half4 col = mix(uBaseColor, canvasCol, 1.0);

    col = mix(col, uGlowA, clamp(g1 * uIntensity, 0.0, 0.76));
    col = mix(col, uGlowB, clamp(g2 * uIntensity * 0.96, 0.0, 0.74));
    col = mix(col, uGlowC, clamp(g3 * uIntensity * 0.88, 0.0, 0.68));
    col = mix(col, uGlowD, clamp(g4 * uIntensity * 0.84, 0.0, 0.64));

    half4 silkTintA = mix(uGlowA, uGlowC, 0.5 + 0.5 * sin(p.y * 2.2 + t * 0.5));
    half4 silkTintB = mix(uGlowB, uGlowD, 0.5 + 0.5 * cos(p.x * 2.4 - t * 0.45));
    col = mix(col, silkTintA, clamp(ribbonA * uIntensity * 0.44, 0.0, 0.34));
    col = mix(col, silkTintB, clamp(ribbonB * uIntensity * 0.40, 0.0, 0.30));

    // Subtle peripheral vignette for card separation without darkening center readability
    float centerDist = length((uv - 0.5) * float2(1.0, 1.15));
    float vig = smoothstep(0.38, 0.95, centerDist);
    col = mix(col, uBaseColor, vig * 0.24);

    // Whisper-soft stardust bokeh micro-glints accented near aurora streams
    float stardust = starGlint(p, 7.5, t, 11.0) * 0.65 + starGlint(p + 0.37, 13.0, t * 0.85, 37.0) * 0.45;
    float streamBoost = clamp(0.45 + ribbonA + ribbonB + g1 * 0.5, 0.0, 1.4);
    half3 starCol = mix(uGlowA.rgb, half3(1.0), 0.72);
    col.rgb += starCol * half(stardust * streamBoost * uIntensity * 0.42);

    // Subtle OLED micro-dither to prevent gradient banding
    float dither = (hash21(fragCoord) - 0.5) * (1.4 / 255.0);
    col.rgb += half3(dither);
    return half4(col.rgb, 1.0);
}
"""

@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f,
            ) > 0f
        }.getOrDefault(true)
    }
}

@Composable
fun AuroraShaderBackground(
    modifier: Modifier = Modifier,
    mood: AuroraMood = AuroraMood.AMBIENT,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalASentenceColors.current
    val motionEnabled = rememberMotionEnabled()

    val phaseState = remember { mutableFloatStateOf(0.8f) }
    LaunchedEffect(motionEnabled, mood) {
        if (!motionEnabled) return@LaunchedEffect
        val speed = if (mood == AuroraMood.ALARM_URGENT) 0.58f else 0.24f
        val minFrameNanos = if (mood == AuroraMood.ALARM_URGENT) 33_000_000L else 55_000_000L
        var lastCommitNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastCommitNanos == 0L) {
                    lastCommitNanos = frameNanos
                } else {
                    val elapsedNanos = frameNanos - lastCommitNanos
                    if (elapsedNanos >= minFrameNanos) {
                        val dt = (elapsedNanos / 1_000_000_000f).coerceIn(0f, 0.1f)
                        phaseState.floatValue = (phaseState.floatValue + dt * speed) % (2f * PI.toFloat() * 12f)
                        lastCommitNanos = frameNanos
                    }
                }
            }
        }
    }

    val shader = remember { RuntimeShader(AURORA_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }

    val base = if (mood == AuroraMood.ALARM_URGENT) {
        Color(0xFF13060B)
    } else {
        colors.canvasBase
    }
    val canvasTop = when {
        mood == AuroraMood.ALARM_URGENT -> Color(0xFF1A070F)
        colors.isDark -> Color(0xFF050B1C)
        else -> Color(0xFFD2ECFF)
    }
    val canvasMid = when {
        mood == AuroraMood.ALARM_URGENT -> Color(0xFF280B18)
        colors.isDark -> Color(0xFF0D1736)
        else -> Color(0xFFF6E3F4)
    }
    val canvasBottom = when {
        mood == AuroraMood.ALARM_URGENT -> Color(0xFF14071A)
        colors.isDark -> Color(0xFF1D103A)
        else -> Color(0xFFDCE2FF)
    }
    val glowA = if (mood == AuroraMood.ALARM_URGENT) colors.alarmGlowA else colors.auroraA
    val glowB = if (mood == AuroraMood.ALARM_URGENT) colors.alarmGlowB else colors.auroraB
    val glowC = if (mood == AuroraMood.ALARM_URGENT) colors.alarmGlowA.copy(alpha = 0.72f) else colors.auroraC
    val glowD = if (mood == AuroraMood.ALARM_URGENT) Color(0xFFC084FC) else colors.auroraD
    val intensity = when {
        mood == AuroraMood.ALARM_URGENT -> 0.72f
        colors.isDark -> 0.64f
        else -> 0.62f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                shader.setFloatUniform("uResolution", size.width, size.height)
                shader.setColorUniform("uBaseColor", base)
                shader.setColorUniform("uCanvasTop", canvasTop)
                shader.setColorUniform("uCanvasMid", canvasMid)
                shader.setColorUniform("uCanvasBottom", canvasBottom)
                shader.setColorUniform("uGlowA", glowA)
                shader.setColorUniform("uGlowB", glowB)
                shader.setColorUniform("uGlowC", glowC)
                shader.setColorUniform("uGlowD", glowD)
                shader.setFloatUniform("uIntensity", intensity)
                onDrawBehind {
                    shader.setFloatUniform("uTime", phaseState.floatValue)
                    drawRect(brush = brush)
                }
            },
        content = content,
    )
}

/**
 * Pure wordless dynamic iridescent glass orb for empty states.
 */
@Composable
fun AnimatedAuroraOrb(modifier: Modifier = Modifier) {
    val colors = LocalASentenceColors.current
    val motionEnabled = rememberMotionEnabled()

    val pulseState: androidx.compose.runtime.State<Float>?
    val rotationState: androidx.compose.runtime.State<Float>?
    if (motionEnabled) {
        val infinite = rememberInfiniteTransition(label = "aurora_orb")
        pulseState = infinite.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "orb_scale",
        )
        rotationState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(9000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orb_rot",
        )
    } else {
        pulseState = null
        rotationState = null
    }

    val ringColors = listOf(
        colors.auroraA,
        colors.auroraB,
        colors.auroraD,
        colors.auroraC,
        colors.auroraA,
    )

    Box(
        modifier = modifier.size(128.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Outer breathing aura halo
        Box(
            modifier = Modifier
                .size(116.dp)
                .graphicsLayer {
                    val s = pulseState?.value ?: 1f
                    scaleX = s
                    scaleY = s
                    rotationZ = rotationState?.value ?: 0f
                }
                .clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        colors = ringColors.map { it.copy(alpha = if (colors.isDark) 0.30f else 0.24f) },
                    ),
                ),
        )
        // Rotating prism ring
        Box(
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer { rotationZ = -(rotationState?.value ?: 0f) * 0.7f }
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.accentPrimary.copy(alpha = 0.24f),
                            colors.accentSecondary.copy(alpha = 0.24f),
                            colors.accentTertiary.copy(alpha = 0.22f),
                        ),
                    ),
                )
                .border(
                    BorderStroke(1.5.dp, Brush.sweepGradient(ringColors)),
                    shape = CircleShape,
                ),
        )
        // Inner frosted core
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.glassSurfaceElevated,
                            colors.glassSurface,
                        ),
                    ),
                )
                .border(BorderStroke(1.dp, colors.glassBorderStart), shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tile_capture),
                contentDescription = null,
                tint = colors.accentPrimary,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

private fun RuntimeShader.setColorUniform(name: String, color: Color) {
    setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
}

/**
 * Translucent aurora-infused twilight veil for floating sheets, confirmation overlays,
 * quick capture windows, and modals. Zero `FLAG_BLUR_BEHIND` so launch & IME stay instant.
 */
@Composable
fun AuroraOverlayBackdrop(
    modifier: Modifier = Modifier,
    mood: AuroraMood = AuroraMood.AMBIENT,
    contentAlignment: Alignment = Alignment.Center,
    onClickOutside: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalASentenceColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val glowA = if (mood == AuroraMood.ALARM_URGENT) colors.alarmGlowA else colors.auroraA
    val glowB = if (mood == AuroraMood.ALARM_URGENT) colors.alarmGlowB else colors.auroraB
    val glowC = if (mood == AuroraMood.ALARM_URGENT) Color(0xFFC084FC) else colors.auroraC
    val glowD = if (mood == AuroraMood.ALARM_URGENT) colors.alarmGlowA else colors.auroraD

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val veilColors = when {
                    mood == AuroraMood.ALARM_URGENT -> listOf(
                        Color(0xC213060E),
                        Color(0xCA1F0816),
                        Color(0xC4130719),
                    )
                    colors.isDark -> listOf(
                        Color(0xBC050A1B),
                        Color(0xC40D1633),
                        Color(0xBE1A0F35),
                    )
                    else -> listOf(
                        Color(0xB6CFE8FF),
                        Color(0xC0F0DFF3),
                        Color(0xB8D8E0FF),
                    )
                }
                val veilBrush = Brush.linearGradient(
                    colors = veilColors,
                    start = androidx.compose.ui.geometry.Offset.Zero,
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                )
                val radialRadius = maxOf(size.width, size.height) * 0.72f
                val auroraSpotA = Brush.radialGradient(
                    colors = listOf(
                        glowA.copy(alpha = if (colors.isDark || mood == AuroraMood.ALARM_URGENT) 0.24f else 0.28f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.16f, size.height * 0.18f),
                    radius = radialRadius,
                )
                val auroraSpotB = Brush.radialGradient(
                    colors = listOf(
                        glowB.copy(alpha = if (colors.isDark || mood == AuroraMood.ALARM_URGENT) 0.22f else 0.24f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.86f, size.height * 0.36f),
                    radius = radialRadius * 0.9f,
                )
                val auroraSpotC = Brush.radialGradient(
                    colors = listOf(
                        glowC.copy(alpha = if (colors.isDark || mood == AuroraMood.ALARM_URGENT) 0.16f else 0.18f),
                        glowD.copy(alpha = if (colors.isDark || mood == AuroraMood.ALARM_URGENT) 0.10f else 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.42f, size.height * 0.86f),
                    radius = radialRadius * 0.95f,
                )
                onDrawBehind {
                    drawRect(brush = veilBrush)
                    drawRect(brush = auroraSpotA)
                    drawRect(brush = auroraSpotB)
                    drawRect(brush = auroraSpotC)
                }
            }
            .let { base ->
                if (onClickOutside != null) {
                    base.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClickOutside,
                    )
                } else {
                    base
                }
            },
        contentAlignment = contentAlignment,
        content = content,
    )
}
