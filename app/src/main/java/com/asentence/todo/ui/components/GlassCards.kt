package com.asentence.todo.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.SweepGradient
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.ui.theme.LocalASentenceColors
import com.asentence.todo.ui.theme.bucketGradientColors
import com.asentence.todo.ui.theme.urgencyGradientColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val PressSpringSpec = spring<Float>(
    dampingRatio = 0.78f,
    stiffness = Spring.StiffnessMedium,
)

/**
 * Tactile spring press scale implemented as a zero-subcomposition Modifier.Node
 * using placement-layer transforms so presses never trigger Composition or Layout passes.
 */
fun Modifier.pressSpringScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.972f,
): Modifier = this then PressSpringScaleElement(interactionSource, pressedScale)

private data class PressSpringScaleElement(
    val interactionSource: MutableInteractionSource,
    val pressedScale: Float,
) : ModifierNodeElement<PressSpringScaleNode>() {
    override fun create() = PressSpringScaleNode(interactionSource, pressedScale)

    override fun update(node: PressSpringScaleNode) {
        node.updateConfig(interactionSource, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressSpringScale"
        properties["pressedScale"] = pressedScale
    }
}

private class PressSpringScaleNode(
    private var interactionSource: MutableInteractionSource,
    private var pressedScale: Float,
) : Modifier.Node(), LayoutModifierNode {

    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null

    override fun onAttach() {
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
    }

    fun updateConfig(newSource: MutableInteractionSource, newPressedScale: Float) {
        pressedScale = newPressedScale
        if (newSource !== interactionSource) {
            interactionSource = newSource
            if (isAttached) {
                startCollecting()
            }
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            var activePressCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        activePressCount++
                        if (activePressCount == 1) {
                            launch { scaleAnim.animateTo(pressedScale, PressSpringSpec) }
                        }
                    }
                    is PressInteraction.Release,
                    is PressInteraction.Cancel,
                    -> {
                        if (activePressCount > 0) activePressCount--
                        if (activePressCount == 0) {
                            launch { scaleAnim.animateTo(1f, PressSpringSpec) }
                        }
                    }
                }
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
        }
    }
}

/**
 * Fires [onClick] immediately on finger-up (0ms delay instead of waiting ~300ms for
 * double-tap timeout), while still detecting a fast second tap to invoke [onDoubleClick].
 */
fun Modifier.instantTapDoubleTap(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onDoubleClick: (() -> Unit)? = null,
): Modifier = this then InstantTapDoubleTapElement(interactionSource, onClick, onDoubleClick)

private data class InstantTapDoubleTapElement(
    val interactionSource: MutableInteractionSource,
    val onClick: () -> Unit,
    val onDoubleClick: (() -> Unit)?,
) : ModifierNodeElement<InstantTapDoubleTapNode>() {
    override fun create() = InstantTapDoubleTapNode(interactionSource, onClick, onDoubleClick)

    override fun update(node: InstantTapDoubleTapNode) {
        node.interactionSource = interactionSource
        node.onClick = onClick
        node.onDoubleClick = onDoubleClick
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "instantTapDoubleTap"
    }
}

private class InstantTapDoubleTapNode(
    var interactionSource: MutableInteractionSource,
    var onClick: () -> Unit,
    var onDoubleClick: (() -> Unit)?,
) : DelegatingNode(), PointerInputModifierNode, SemanticsModifierNode {

    private var lastTapUpMillis: Long = 0L

    private val pointerInputNode = delegate(
        SuspendingPointerInputModifierNode {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                interactionSource.tryEmit(press)
                val up = waitForUpOrCancellation()
                if (up != null) {
                    up.consume()
                    interactionSource.tryEmit(PressInteraction.Release(press))
                    val now = up.uptimeMillis
                    val dbl = onDoubleClick
                    if (dbl != null && lastTapUpMillis > 0L && (now - lastTapUpMillis) <= 340L) {
                        lastTapUpMillis = 0L
                        dbl()
                    } else {
                        lastTapUpMillis = now
                        onClick()
                    }
                } else {
                    lastTapUpMillis = 0L
                    interactionSource.tryEmit(PressInteraction.Cancel(press))
                }
            }
        },
    )

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        pointerInputNode.onPointerEvent(pointerEvent, pass, bounds)
    }

    override fun onCancelPointerInput() {
        pointerInputNode.onCancelPointerInput()
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        role = Role.Button
        onClick {
            onClick()
            true
        }
    }
}

private const val AURORA_RIM_AGSL = """
uniform float2 uSize;
uniform float uRadius;
uniform float uPhase;
uniform float uSpan;
uniform float uIsDark;
uniform float uHaloSigma;
uniform float uRimSigma;
uniform float uSpecSigma;
uniform float uMaxDist;
uniform half4 uColorA;
uniform half4 uColorB;
uniform half4 uColorC;

half3 sampleTier(float t) {
    float u = fract(t);
    if (u < 0.5) {
        return mix(uColorA.rgb, uColorB.rgb, u * 2.0);
    } else {
        return mix(uColorB.rgb, uColorC.rgb, (u - 0.5) * 2.0);
    }
}

half4 main(float2 fragCoord) {
    float2 halfSize = max(uSize * 0.5, float2(1.0, 1.0));
    float r = clamp(uRadius, 1.0, min(halfSize.x, halfSize.y));
    float2 q = fragCoord - halfSize;
    float2 b = max(halfSize - float2(r, r), float2(0.0, 0.0));

    float2 d2 = abs(q) - b;
    float sd = length(max(d2, 0.0)) + min(max(d2.x, d2.y), 0.0) - r;
    float absSd = abs(sd);
    if (absSd > uMaxDist) {
        return half4(0.0);
    }

    float topLen = 2.0 * b.x;
    float sideLen = 2.0 * b.y;
    float halfPi = 1.5707963;
    float pi = 3.1415927;
    float arcLen = halfPi * r;
    float totalLen = max(2.0 * topLen + 2.0 * sideLen + 4.0 * arcLen, 1.0);

    float arcDist = 0.0;
    if (abs(q.x) <= b.x) {
        arcDist = (q.y <= 0.0)
            ? (q.x + b.x)
            : (topLen + 2.0 * arcLen + sideLen + (b.x - q.x));
    } else if (abs(q.y) <= b.y) {
        arcDist = (q.x >= 0.0)
            ? (topLen + arcLen + (q.y + b.y))
            : (2.0 * topLen + 3.0 * arcLen + sideLen + (b.y - q.y));
    } else if (q.x > b.x && q.y < -b.y) {
        float ang = atan(q.y + b.y, q.x - b.x);
        arcDist = topLen + (ang + halfPi) * r;
    } else if (q.x > b.x && q.y > b.y) {
        float ang = atan(q.y - b.y, q.x - b.x);
        arcDist = topLen + arcLen + sideLen + ang * r;
    } else if (q.x < -b.x && q.y > b.y) {
        float ang = atan(q.y - b.y, q.x + b.x);
        arcDist = 2.0 * topLen + 2.0 * arcLen + sideLen + (ang - halfPi) * r;
    } else {
        float ang = atan(q.y + b.y, q.x + b.x);
        arcDist = 2.0 * topLen + 3.0 * arcLen + 2.0 * sideLen + (ang + pi) * r;
    }

    float s = fract(arcDist / totalLen);
    float span = max(uSpan, 0.05);

    half3 rgbAccum = half3(0.0);
    float aAccum = 0.0;

    float haloMask = exp(-(absSd * absSd) / (2.0 * uHaloSigma * uHaloSigma));
    float rimMask = exp(-(absSd * absSd) / (2.0 * uRimSigma * uRimSigma));
    float specMask = exp(-(absSd * absSd) / (2.0 * uSpecSigma * uSpecSigma));

    float mistGain = mix(0.24, 0.34, uIsDark);
    float rimGain = mix(0.78, 0.86, uIsDark);
    float specGain = mix(0.92, 0.88, uIsDark);

    for (int i = 0; i < 2; i++) {
        float center = fract(uPhase + float(i) * 0.5);
        float delta = fract(s - center + 0.5) - 0.5;
        float u = delta / span + 0.5;
        if (u > 0.0 && u < 1.0) {
            float bell = pow(sin(pi * u), 1.45);
            float crest = exp(-pow((u - 0.72) / 0.22, 2.0));
            float intensity = bell * (0.45 + 0.55 * crest);

            half3 col = sampleTier(u + float(i) * 0.45);
            float mistA = intensity * mistGain * haloMask;
            float rimA = intensity * rimGain * rimMask;
            float specA = crest * bell * specGain * specMask;

            rgbAccum += col * (mistA + rimA) + half3(specA);
            aAccum += mistA + rimA + specA;
        }
    }

    float outA = clamp(aAccum, 0.0, 1.0);
    half3 outRgb = clamp(rgbAccum, half3(0.0), half3(outA));
    return half4(outRgb, outA);
}
"""

private const val UNDER1D_LIULI_MIST_AGSL = """
uniform float2 uSize;
uniform float uPhase;
uniform float uIsDark;
uniform float4 uCardVariance;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float tileNoise(float2 p, float2 period, float seed) {
    float2 i = floor(p);
    float2 f = p - i;
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);

    float2 s = float2(seed * 17.3, seed * 31.7);
    float2 i0 = mod(i, period);
    float2 i1 = mod(i + 1.0, period);

    float n00 = hash12(i0 + s);
    float n10 = hash12(float2(i1.x, i0.y) + s);
    float n01 = hash12(float2(i0.x, i1.y) + s);
    float n11 = hash12(i1 + s);

    return mix(mix(n00, n10, u.x), mix(n01, n11, u.x), u.y);
}

float tileFbm(float2 p, float2 period, float seed) {
    float n1 = tileNoise(p, period, seed);
    float n2 = tileNoise(p * 2.0, period * 2.0, seed + 1.37);
    float n3 = tileNoise(p * 4.0, period * 4.0, seed + 2.91);
    return 0.58 * n1 + 0.28 * n2 + 0.14 * n3;
}

half4 main(float2 fragCoord) {
    float2 sz = max(uSize, float2(1.0, 1.0));
    float2 uv = fragCoord / sz;
    float2 period = float2(4.0, 2.0);
    float dir = uCardVariance.z >= 0.0 ? 1.0 : -1.0;
    float sdOff = uCardVariance.w;
    float2 uvBase = float2(uv.x * 3.4 + uCardVariance.x + 0.12 * dir * uv.y, uv.y * 1.15 + uCardVariance.y);

    float q1 = tileFbm(float2(uvBase.x - uPhase * 4.0, uvBase.y + 0.25), period, 1.1 + sdOff);
    float q2 = tileFbm(float2(uvBase.x - uPhase * 4.0 + 1.6, uvBase.y + 0.90), period, 3.7 + sdOff * 0.7);
    float2 wuv = float2(uvBase.x + 1.50 * (q1 - 0.5), uvBase.y + 1.15 * (q2 - 0.5));

    float cRose   = smoothstep(0.18, 0.70, tileFbm(float2(wuv.x - uPhase * 4.0, wuv.y), period, 5.2 + sdOff));
    float cAmber  = smoothstep(0.20, 0.72, tileFbm(float2(wuv.x - uPhase * 4.0 + 1.9, wuv.y - dir * uPhase * 2.0 + 0.6), period, 8.4 + sdOff));
    float cJade   = smoothstep(0.24, 0.75, tileFbm(float2(wuv.x - uPhase * 4.0 + 3.1, wuv.y + dir * uPhase * 2.0 + 1.1), period, 11.3 + sdOff));
    float cOrchid = smoothstep(0.24, 0.75, tileFbm(float2(wuv.x - uPhase * 4.0 + 0.5, wuv.y - dir * uPhase * 2.0 + 1.7), period, 16.5 + sdOff));
    float cPearl  = pow(smoothstep(0.50, 0.88, cRose * 0.52 + cAmber * 0.48), 1.55);

    float3 col;
    float alpha;
    if (uIsDark > 0.5) {
        col = float3(18.0 / 255.0, 14.0 / 255.0, 32.0 / 255.0);
        col = mix(col, float3(244.0 / 255.0, 63.0 / 255.0, 108.0 / 255.0), cRose * 0.56);
        col = mix(col, float3(245.0 / 255.0, 168.0 / 255.0, 56.0 / 255.0), cAmber * 0.52);
        col = mix(col, float3(45.0 / 255.0, 212.0 / 255.0, 191.0 / 255.0), cJade * 0.34);
        col = mix(col, float3(192.0 / 255.0, 132.0 / 255.0, 252.0 / 255.0), cOrchid * 0.34);
        col = mix(col, float3(1.0, 232.0 / 255.0, 242.0 / 255.0), cPearl * 0.34);
        alpha = clamp(0.76 + (cRose + cAmber) * 0.08 + cPearl * 0.12, 0.0, 0.95);
    } else {
        col = float3(244.0 / 255.0, 248.0 / 255.0, 1.0);
        col = mix(col, float3(236.0 / 255.0, 62.0 / 255.0, 110.0 / 255.0), cRose * 0.54);
        col = mix(col, float3(245.0 / 255.0, 148.0 / 255.0, 38.0 / 255.0), cAmber * 0.50);
        col = mix(col, float3(20.0 / 255.0, 184.0 / 255.0, 166.0 / 255.0), cJade * 0.30);
        col = mix(col, float3(147.0 / 255.0, 92.0 / 255.0, 234.0 / 255.0), cOrchid * 0.30);
        col = mix(col, float3(1.0, 250.0 / 255.0, 246.0 / 255.0), cPearl * 0.40);
        alpha = clamp(0.75 + (cRose + cAmber) * 0.08 + cPearl * 0.12, 0.0, 0.94);
    }

    float sheenK = clamp(1.0 - uv.y / 0.30, 0.0, 1.0);
    float sheenA = sheenK * mix(0.18, 0.10, uIsDark);
    col = mix(col, float3(1.0), sheenA);

    float outA = clamp(max(alpha, sheenA * 0.30), 0.0, 0.95);
    float3 outRgb = clamp(col * outA, float3(0.0), float3(outA));
    return half4(half3(outRgb), half(outA));
}
"""

private const val WITHIN3D_LIULI_MIST_AGSL = """
uniform float2 uSize;
uniform float uPhase;
uniform float uIsDark;
uniform float4 uCardVariance;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float tileNoise(float2 p, float2 period, float seed) {
    float2 i = floor(p);
    float2 f = p - i;
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);

    float2 s = float2(seed * 17.3, seed * 31.7);
    float2 i0 = mod(i, period);
    float2 i1 = mod(i + 1.0, period);

    float n00 = hash12(i0 + s);
    float n10 = hash12(float2(i1.x, i0.y) + s);
    float n01 = hash12(float2(i0.x, i1.y) + s);
    float n11 = hash12(i1 + s);

    return mix(mix(n00, n10, u.x), mix(n01, n11, u.x), u.y);
}

float tileFbm(float2 p, float2 period, float seed) {
    float n1 = tileNoise(p, period, seed);
    float n2 = tileNoise(p * 2.0, period * 2.0, seed + 1.37);
    float n3 = tileNoise(p * 4.0, period * 4.0, seed + 2.91);
    return 0.58 * n1 + 0.28 * n2 + 0.14 * n3;
}

half4 main(float2 fragCoord) {
    float2 sz = max(uSize, float2(1.0, 1.0));
    float2 uv = fragCoord / sz;
    float2 period = float2(4.0, 2.0);
    float dir = uCardVariance.z >= 0.0 ? 1.0 : -1.0;
    float sdOff = uCardVariance.w;
    float2 uvBase = float2(uv.x * 3.4 + uCardVariance.x + 0.12 * dir * uv.y, uv.y * 1.15 + uCardVariance.y);

    float q1 = tileFbm(float2(uvBase.x - uPhase * 4.0, uvBase.y + 0.25), period, 1.1 + sdOff);
    float q2 = tileFbm(float2(uvBase.x - uPhase * 4.0 + 1.6, uvBase.y + 0.90), period, 3.7 + sdOff * 0.7);
    float2 wuv = float2(uvBase.x + 1.50 * (q1 - 0.5), uvBase.y + 1.15 * (q2 - 0.5));

    float wSky      = smoothstep(0.22, 0.72, tileFbm(float2(wuv.x - uPhase * 4.0, wuv.y + 0.3), period, 19.1 + sdOff));
    float wAmber    = smoothstep(0.24, 0.74, tileFbm(float2(wuv.x - uPhase * 4.0 + 2.0, wuv.y + dir * uPhase * 2.0 + 0.8), period, 23.7 + sdOff));
    float wLavender = smoothstep(0.28, 0.76, tileFbm(float2(wuv.x - uPhase * 4.0 + 0.9, wuv.y - dir * uPhase * 2.0 + 1.4), period, 29.3 + sdOff));
    float wPearl    = pow(smoothstep(0.52, 0.90, wSky * 0.45 + wAmber * 0.55), 1.65);

    float3 col;
    float alpha;
    if (uIsDark > 0.5) {
        col = float3(13.0 / 255.0, 21.0 / 255.0, 42.0 / 255.0);
        col = mix(col, float3(14.0 / 255.0, 165.0 / 255.0, 233.0 / 255.0), wSky * 0.44);
        col = mix(col, float3(251.0 / 255.0, 191.0 / 255.0, 36.0 / 255.0), wAmber * 0.40);
        col = mix(col, float3(167.0 / 255.0, 139.0 / 255.0, 250.0 / 255.0), wLavender * 0.28);
        col = mix(col, float3(224.0 / 255.0, 242.0 / 255.0, 254.0 / 255.0), wPearl * 0.34);
        alpha = clamp(0.68 + (wSky + wAmber) * 0.08 + wPearl * 0.12, 0.0, 0.90);
    } else {
        col = float3(238.0 / 255.0, 246.0 / 255.0, 1.0);
        col = mix(col, float3(38.0 / 255.0, 174.0 / 255.0, 242.0 / 255.0), wSky * 0.42);
        col = mix(col, float3(245.0 / 255.0, 152.0 / 255.0, 36.0 / 255.0), wAmber * 0.40);
        col = mix(col, float3(139.0 / 255.0, 92.0 / 255.0, 246.0 / 255.0), wLavender * 0.24);
        col = mix(col, float3(1.0, 252.0 / 255.0, 244.0 / 255.0), wPearl * 0.42);
        alpha = clamp(0.66 + (wSky + wAmber) * 0.08 + wPearl * 0.12, 0.0, 0.90);
    }

    float sheenK = clamp(1.0 - uv.y / 0.28, 0.0, 1.0);
    float sheenA = sheenK * mix(0.20, 0.10, uIsDark);
    col = mix(col, float3(1.0), sheenA);

    float outA = clamp(max(alpha, sheenA * 0.30), 0.0, 0.90);
    float3 outRgb = clamp(col * outA, float3(0.0), float3(outA));
    return half4(half3(outRgb), half(outA));
}
"""

private const val LIULI_MIST_NOISE_HEADER = """
uniform float2 uSize;
uniform float uPhase;
uniform float uIsDark;
uniform float4 uCardVariance;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float tileNoise(float2 p, float2 period, float seed) {
    float2 i = floor(p);
    float2 f = p - i;
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);

    float2 s = float2(seed * 17.3, seed * 31.7);
    float2 i0 = mod(i, period);
    float2 i1 = mod(i + 1.0, period);

    float n00 = hash12(i0 + s);
    float n10 = hash12(float2(i1.x, i0.y) + s);
    float n01 = hash12(float2(i0.x, i1.y) + s);
    float n11 = hash12(i1 + s);

    return mix(mix(n00, n10, u.x), mix(n01, n11, u.x), u.y);
}

float tileFbm(float2 p, float2 period, float seed) {
    float n1 = tileNoise(p, period, seed);
    float n2 = tileNoise(p * 2.0, period * 2.0, seed + 1.37);
    float n3 = tileNoise(p * 4.0, period * 4.0, seed + 2.91);
    return 0.58 * n1 + 0.28 * n2 + 0.14 * n3;
}
"""

private val WITHIN1W_LIULI_MIST_AGSL = """
$LIULI_MIST_NOISE_HEADER
half4 main(float2 fragCoord) {
    float2 sz = max(uSize, float2(1.0, 1.0));
    float2 uv = fragCoord / sz;
    float2 period = float2(4.0, 2.0);
    float dir = uCardVariance.z >= 0.0 ? 1.0 : -1.0;
    float sdOff = uCardVariance.w;
    float2 uvBase = float2(uv.x * 3.4 + uCardVariance.x + 0.14 * dir * uv.y, uv.y * 1.15 + uCardVariance.y);

    float q1 = tileFbm(float2(uvBase.x - uPhase * 4.0, uvBase.y + 0.25), period, 1.1 + sdOff);
    float q2 = tileFbm(float2(uvBase.x - uPhase * 4.0 + 1.6, uvBase.y + 0.90), period, 3.7 + sdOff * 0.7);
    float2 wuv = float2(uvBase.x + 1.50 * (q1 - 0.5), uvBase.y + 1.15 * (q2 - 0.5));

    float wSky  = smoothstep(0.22, 0.72, tileFbm(float2(wuv.x - uPhase * 4.0, wuv.y + 0.3), period, 41.3 + sdOff));
    float wTeal = smoothstep(0.24, 0.74, tileFbm(float2(wuv.x - uPhase * 4.0 + 2.0, wuv.y + dir * uPhase * 2.0 + 0.8), period, 47.9 + sdOff));
    float wIris = smoothstep(0.28, 0.76, tileFbm(float2(wuv.x - uPhase * 4.0 + 0.9, wuv.y - dir * uPhase * 2.0 + 1.4), period, 53.1 + sdOff));
    float wPearl = pow(smoothstep(0.54, 0.90, wSky * 0.48 + wTeal * 0.52), 1.65);

    float3 col;
    float alpha;
    if (uIsDark > 0.5) {
        col = float3(10.0 / 255.0, 22.0 / 255.0, 42.0 / 255.0);
        col = mix(col, float3(56.0 / 255.0, 189.0 / 255.0, 248.0 / 255.0), wSky * 0.36);
        col = mix(col, float3(20.0 / 255.0, 212.0 / 255.0, 184.0 / 255.0), wTeal * 0.34);
        col = mix(col, float3(129.0 / 255.0, 140.0 / 255.0, 248.0 / 255.0), wIris * 0.22);
        col = mix(col, float3(224.0 / 255.0, 247.0 / 255.0, 250.0 / 255.0), wPearl * 0.26);
        alpha = clamp(0.60 + (wSky + wTeal) * 0.07 + wPearl * 0.10, 0.0, 0.82);
    } else {
        col = float3(236.0 / 255.0, 248.0 / 255.0, 1.0);
        col = mix(col, float3(14.0 / 255.0, 165.0 / 255.0, 233.0 / 255.0), wSky * 0.35);
        col = mix(col, float3(13.0 / 255.0, 148.0 / 255.0, 136.0 / 255.0), wTeal * 0.33);
        col = mix(col, float3(109.0 / 255.0, 98.0 / 255.0, 246.0 / 255.0), wIris * 0.18);
        col = mix(col, float3(248.0 / 255.0, 254.0 / 255.0, 1.0), wPearl * 0.34);
        alpha = clamp(0.58 + (wSky + wTeal) * 0.07 + wPearl * 0.10, 0.0, 0.80);
    }

    float sheenK = clamp(1.0 - uv.y / 0.26, 0.0, 1.0);
    float sheenA = sheenK * mix(0.18, 0.08, uIsDark);
    col = mix(col, float3(1.0), sheenA);

    float outA = clamp(max(alpha, sheenA * 0.26), 0.0, 0.82);
    float3 outRgb = clamp(col * outA, float3(0.0), float3(outA));
    return half4(half3(outRgb), half(outA));
}
"""

private val WITHIN2W_LIULI_MIST_AGSL = """
$LIULI_MIST_NOISE_HEADER
half4 main(float2 fragCoord) {
    float2 sz = max(uSize, float2(1.0, 1.0));
    float2 uv = fragCoord / sz;
    float2 period = float2(4.0, 2.0);
    float dir = uCardVariance.z >= 0.0 ? 1.0 : -1.0;
    float sdOff = uCardVariance.w;
    float2 uvBase = float2(uv.x * 2.8 + uCardVariance.x + 0.10 * dir * uv.y, uv.y * 1.05 + uCardVariance.y);

    float q1 = tileFbm(float2(uvBase.x - uPhase * 4.0, uvBase.y + 0.35), period, 61.7 + sdOff);
    float q2 = tileFbm(float2(uvBase.x - uPhase * 4.0 + 1.4, uvBase.y + 0.85), period, 67.3 + sdOff * 0.7);
    float2 wuv = float2(uvBase.x + 0.72 * (q1 - 0.5), uvBase.y + 0.55 * (q2 - 0.5));

    float wViolet = smoothstep(0.32, 0.84, tileFbm(float2(wuv.x - uPhase * 4.0, wuv.y + 0.2), period, 71.9 + sdOff));
    float wSilver = smoothstep(0.34, 0.86, tileFbm(float2(wuv.x - uPhase * 4.0 + 1.6, wuv.y - dir * uPhase * 2.0 + 0.9), period, 79.1 + sdOff));

    float3 col;
    float alpha;
    if (uIsDark > 0.5) {
        col = float3(18.0 / 255.0, 18.0 / 255.0, 36.0 / 255.0);
        col = mix(col, float3(167.0 / 255.0, 139.0 / 255.0, 250.0 / 255.0), wViolet * 0.16);
        col = mix(col, float3(125.0 / 255.0, 211.0 / 255.0, 252.0 / 255.0), wSilver * 0.11);
        alpha = clamp(0.46 + (wViolet + wSilver) * 0.05, 0.0, 0.60);
    } else {
        col = float3(247.0 / 255.0, 246.0 / 255.0, 1.0);
        col = mix(col, float3(139.0 / 255.0, 92.0 / 255.0, 246.0 / 255.0), wViolet * 0.14);
        col = mix(col, float3(99.0 / 255.0, 102.0 / 255.0, 241.0 / 255.0), wSilver * 0.10);
        alpha = clamp(0.44 + (wViolet + wSilver) * 0.05, 0.0, 0.58);
    }

    float outA = clamp(alpha, 0.0, 0.60);
    float3 outRgb = clamp(col * outA, float3(0.0), float3(outA));
    return half4(half3(outRgb), half(outA));
}
"""

internal const val LIULI_TAU = (2.0 * PI).toFloat()
internal const val LIULI_RAD_TO_DEG = (180.0 / PI).toFloat()
internal const val VINE_RING_STEPS = 160

private enum class LiuliLeafTone { JADE, ROSE, GOLD, BAMBOO, WISTERIA }

internal data class PerimeterSample(
    val x: Float,
    val y: Float,
    val tx: Float,
    val ty: Float,
    val nx: Float,
    val ny: Float,
)

internal fun fractPositive(v: Float): Float = v - floor(v)

internal fun sampleRoundedRectPerimeter(
    s: Float,
    w: Float,
    h: Float,
    r: Float,
): PerimeterSample {
    val u = fractPositive(s)
    val cr = r.coerceIn(1f, minOf(w, h) * 0.5f)
    val lh = (w - 2f * cr).coerceAtLeast(0f)
    val lv = (h - 2f * cr).coerceAtLeast(0f)
    val lc = 0.5f * PI.toFloat() * cr
    val total = (2f * lh + 2f * lv + 4f * lc).coerceAtLeast(1f)
    var d = u * total

    if (d < lh) {
        return PerimeterSample(cr + d, 0f, 1f, 0f, 0f, -1f)
    }
    d -= lh
    if (d < lc) {
        val a = -PI.toFloat() * 0.5f + (d / lc) * PI.toFloat() * 0.5f
        val ca = cos(a)
        val sa = sin(a)
        return PerimeterSample(w - cr + ca * cr, cr + sa * cr, -sa, ca, ca, sa)
    }
    d -= lc
    if (d < lv) {
        return PerimeterSample(w, cr + d, 0f, 1f, 1f, 0f)
    }
    d -= lv
    if (d < lc) {
        val a = (d / lc) * PI.toFloat() * 0.5f
        val ca = cos(a)
        val sa = sin(a)
        return PerimeterSample(w - cr + ca * cr, h - cr + sa * cr, -sa, ca, ca, sa)
    }
    d -= lc
    if (d < lh) {
        return PerimeterSample(w - cr - d, h, -1f, 0f, 0f, 1f)
    }
    d -= lh
    if (d < lc) {
        val a = PI.toFloat() * 0.5f + (d / lc) * PI.toFloat() * 0.5f
        val ca = cos(a)
        val sa = sin(a)
        return PerimeterSample(cr + ca * cr, h - cr + sa * cr, -sa, ca, ca, sa)
    }
    d -= lc
    if (d < lv) {
        return PerimeterSample(0f, h - cr - d, 0f, -1f, -1f, 0f)
    }
    d -= lv
    val a = PI.toFloat() + (d / max(0.001f, lc)) * PI.toFloat() * 0.5f
    val ca = cos(a)
    val sa = sin(a)
    return PerimeterSample(cr + ca * cr, cr + sa * cr, -sa, ca, ca, sa)
}

private class PreparedLeaf(
    val ox: Float,
    val oy: Float,
    val baseAngleDeg: Float,
    val swayPeriodMul: Float,
    val swayPhase: Float,
    val swayAmpDeg: Float,
    val path: Path,
    val veinPath: Path,
    val fillBrush: Brush,
)

private class PreparedBud(
    val ox: Float,
    val oy: Float,
    val baseAngleDeg: Float,
    val phaseOff: Float,
    val swaySeed: Float,
    val sizePx: Float,
    val haloCenterOffset: Offset,
    val haloRadiusPx: Float,
    val haloIdleBrush: Brush,
    val haloBloomBrush: Brush,
    val coreBrush: Brush,
    val corePath: Path,
    val petalUpperBrush: Brush,
    val petalLowerBrush: Brush,
    val petalUpperPath: Path,
    val petalLowerPath: Path,
    val sepalUpperPath: Path,
    val sepalLowerPath: Path,
)

private class PreparedTendril(
    val ox: Float,
    val oy: Float,
    val baseAngleDeg: Float,
    val swayPhase: Float,
    val path: Path,
)

private fun prepareLeaf(
    ox: Float,
    oy: Float,
    angleRad: Float,
    lenPx: Float,
    widthPx: Float,
    curve: Float,
    isDark: Boolean,
    tone: LiuliLeafTone,
    swayPeriodMul: Float = 2f,
    swayPhase: Float = 0f,
    swayAmpDeg: Float = 3.2f,
): PreparedLeaf {
    val tipX = lenPx
    val tipY = curve * lenPx * 0.22f
    val path = Path().apply {
        moveTo(0f, 0f)
        cubicTo(
            lenPx * 0.30f, -widthPx + tipY * 0.35f,
            lenPx * 0.72f, -widthPx * 0.78f + tipY * 0.75f,
            tipX, tipY,
        )
        cubicTo(
            lenPx * 0.68f, widthPx * 0.72f + tipY * 0.85f,
            lenPx * 0.28f, widthPx * 0.88f + tipY * 0.40f,
            0f, 0f,
        )
        close()
    }
    val veinPath = Path().apply {
        moveTo(lenPx * 0.08f, 0f)
        quadraticTo(lenPx * 0.42f, tipY * 0.38f, lenPx * 0.78f, tipY * 0.78f)
    }
    val stops = when (tone) {
        LiuliLeafTone.ROSE -> listOf(
            if (isDark) Color(0xE02DD4BF) else Color(0xDB0D9488),
            if (isDark) Color(0xE6FB7185) else Color(0xE0E11D48),
            if (isDark) Color(0xF0FDE047) else Color(0xEBF59E0B),
        )
        LiuliLeafTone.GOLD -> listOf(
            if (isDark) Color(0xE034D399) else Color(0xDB059669),
            if (isDark) Color(0xE6FBBF24) else Color(0xE0D97706),
            if (isDark) Color(0xF0FEF08A) else Color(0xEBFB923C),
        )
        LiuliLeafTone.JADE -> listOf(
            if (isDark) Color(0xDB14B8A6) else Color(0xDB0F766E),
            if (isDark) Color(0xE05EEAD4) else Color(0xDB10B981),
            if (isDark) Color(0xE6FBBF24) else Color(0xE6D97706),
        )
        LiuliLeafTone.BAMBOO -> listOf(
            if (isDark) Color(0xDB0D9488) else Color(0xDB0F766E),
            if (isDark) Color(0xE038BDF8) else Color(0xE00284C7),
            if (isDark) Color(0xEC99F6E4) else Color(0xEC2DD4BF),
        )
        LiuliLeafTone.WISTERIA -> listOf(
            if (isDark) Color(0xD9818CF8) else Color(0xDB6366F1),
            if (isDark) Color(0xE0C4B5FD) else Color(0xE08B5CF6),
            if (isDark) Color(0xECE9D5FF) else Color(0xECC084FC),
        )
    }
    return PreparedLeaf(
        ox = ox,
        oy = oy,
        baseAngleDeg = angleRad * LIULI_RAD_TO_DEG,
        swayPeriodMul = swayPeriodMul,
        swayPhase = swayPhase,
        swayAmpDeg = swayAmpDeg,
        path = path,
        veinPath = veinPath,
        fillBrush = Brush.linearGradient(colors = stops, start = Offset.Zero, end = Offset(lenPx, 0f)),
    )
}

private fun prepareBud(
    ox: Float,
    oy: Float,
    angleRad: Float,
    sizePx: Float,
    phaseOff: Float,
    swaySeed: Float,
    isDark: Boolean,
): PreparedBud {
    val haloCenter = Offset(sizePx * 0.58f, 0f)
    val haloRadius = sizePx * 1.45f

    fun buildHalo(innerAlpha: Float, midAlpha: Float): Brush = Brush.radialGradient(
        colorStops = arrayOf(
            0f to (if (isDark) Color(0xFFFB92AC) else Color(0xFFF43F5E)).copy(alpha = innerAlpha),
            0.55f to (if (isDark) Color(0xFFFBBF24) else Color(0xFFF59E0B)).copy(alpha = midAlpha),
            1f to Color.Transparent,
        ),
        center = haloCenter,
        radius = haloRadius,
    )

    val corePath = Path().apply {
        moveTo(sizePx * 0.15f, 0f)
        cubicTo(
            sizePx * 0.42f, -sizePx * 0.28f,
            sizePx * 0.85f, -sizePx * 0.20f,
            sizePx * 1.02f, 0f,
        )
        cubicTo(
            sizePx * 0.85f, sizePx * 0.20f,
            sizePx * 0.42f, sizePx * 0.28f,
            sizePx * 0.15f, 0f,
        )
        close()
    }

    fun buildOuterPetalPath(side: Float): Path = Path().apply {
        moveTo(sizePx * 0.08f, 0f)
        cubicTo(
            sizePx * 0.28f, side * sizePx * 0.48f,
            sizePx * 0.72f, side * sizePx * 0.38f,
            sizePx * 0.96f, side * sizePx * 0.03f,
        )
        cubicTo(
            sizePx * 0.65f, side * sizePx * 0.08f,
            sizePx * 0.30f, side * sizePx * 0.12f,
            sizePx * 0.08f, 0f,
        )
        close()
    }

    fun buildOuterPetalBrush(side: Float): Brush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xF2F43F5E), Color(0xEBFF92AC), Color(0xF5FEF0F5))
        } else {
            listOf(Color(0xF0BE123C), Color(0xE0F43F5E), Color(0xF2FFE4EC))
        },
        start = Offset.Zero,
        end = Offset(sizePx * 0.96f, side * sizePx * 0.18f),
    )

    fun buildSepalPath(side: Float): Path = Path().apply {
        moveTo(-sizePx * 0.04f, 0f)
        quadraticTo(sizePx * 0.16f, side * sizePx * 0.34f, sizePx * 0.36f, side * sizePx * 0.24f)
        quadraticTo(sizePx * 0.16f, side * sizePx * 0.12f, -sizePx * 0.04f, 0f)
        close()
    }

    return PreparedBud(
        ox = ox,
        oy = oy,
        baseAngleDeg = angleRad * LIULI_RAD_TO_DEG,
        phaseOff = phaseOff,
        swaySeed = swaySeed,
        sizePx = sizePx,
        haloCenterOffset = haloCenter,
        haloRadiusPx = haloRadius,
        haloIdleBrush = buildHalo(
            innerAlpha = if (isDark) 0.42f else 0.26f,
            midAlpha = if (isDark) 0.18f else 0.12f,
        ),
        haloBloomBrush = buildHalo(
            innerAlpha = if (isDark) 0.66f else 0.44f,
            midAlpha = if (isDark) 0.30f else 0.20f,
        ),
        coreBrush = Brush.linearGradient(
            colors = listOf(
                if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48),
                if (isDark) Color(0xFFFBBF24) else Color(0xFFF59E0B),
                Color(0xFFFFF7ED),
            ),
            start = Offset(sizePx * 0.12f, 0f),
            end = Offset(sizePx * 1.05f, 0f),
        ),
        corePath = corePath,
        petalUpperBrush = buildOuterPetalBrush(-1f),
        petalLowerBrush = buildOuterPetalBrush(1f),
        petalUpperPath = buildOuterPetalPath(-1f),
        petalLowerPath = buildOuterPetalPath(1f),
        sepalUpperPath = buildSepalPath(-1f),
        sepalLowerPath = buildSepalPath(1f),
    )
}

private fun prepareTendril(
    ox: Float,
    oy: Float,
    angleRad: Float,
    lenPx: Float,
    curlDir: Float,
    swayPhase: Float,
): PreparedTendril {
    val path = Path().apply {
        moveTo(0f, 0f)
        val steps = 14
        for (i in 1..steps) {
            val k = i.toFloat() / steps
            val arch = k * lenPx - if (k > 0.7f) (k - 0.7f) * lenPx * 0.4f else 0f
            val spiral = curlDir * sin(k * PI.toFloat() * 1.35f) * lenPx * 0.32f * k
            lineTo(arch, spiral)
        }
    }
    return PreparedTendril(
        ox = ox,
        oy = oy,
        baseAngleDeg = angleRad * LIULI_RAD_TO_DEG,
        swayPhase = swayPhase,
        path = path,
    )
}

private class VineRingGeometry(
    val ringX: FloatArray,
    val ringY: FloatArray,
    val ringNx: FloatArray,
    val ringNy: FloatArray,
    val primaryPath: Path,
    val secondaryPath: Path,
)

private fun buildBotanicalVineRing(
    w: Float,
    h: Float,
    r: Float,
    dp: Float,
    primaryAmp1: Float,
    primaryFreq1: Float,
    primaryAmp2: Float,
    primaryFreq2: Float,
    secondaryAmp1: Float,
    secondaryFreq1: Float,
    secondaryAmp2: Float,
    secondaryFreq2: Float,
): VineRingGeometry {
    val ringX = FloatArray(VINE_RING_STEPS + 1)
    val ringY = FloatArray(VINE_RING_STEPS + 1)
    val ringNx = FloatArray(VINE_RING_STEPS + 1)
    val ringNy = FloatArray(VINE_RING_STEPS + 1)
    val primaryVinePath = Path()
    val secondaryVinePath = Path()

    for (i in 0..VINE_RING_STEPS) {
        val s = i.toFloat() / VINE_RING_STEPS
        val pt = sampleRoundedRectPerimeter(s, w, h, r)
        val w1 = sin(s * LIULI_TAU * primaryFreq1 + 0.4f) * primaryAmp1 * dp +
            cos(s * LIULI_TAU * primaryFreq2) * primaryAmp2 * dp
        val px1 = pt.x + pt.nx * w1
        val py1 = pt.y + pt.ny * w1
        ringX[i] = px1
        ringY[i] = py1

        val w2 = -sin(s * LIULI_TAU * secondaryFreq1 + 0.4f) * secondaryAmp1 * dp +
            sin(s * LIULI_TAU * secondaryFreq2) * secondaryAmp2 * dp
        val px2 = pt.x + pt.nx * w2
        val py2 = pt.y + pt.ny * w2

        if (i == 0) {
            primaryVinePath.moveTo(px1, py1)
            secondaryVinePath.moveTo(px2, py2)
        } else {
            primaryVinePath.lineTo(px1, py1)
            secondaryVinePath.lineTo(px2, py2)
        }
    }
    primaryVinePath.close()
    secondaryVinePath.close()

    for (i in 0..VINE_RING_STEPS) {
        val prev = (i - 1 + VINE_RING_STEPS) % VINE_RING_STEPS
        val next = (i + 1) % VINE_RING_STEPS
        val dx = ringX[next] - ringX[prev]
        val dy = ringY[next] - ringY[prev]
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        // Outward normal for clockwise rounded-rect traversal
        ringNx[i] = dy / len
        ringNy[i] = -dx / len
    }

    return VineRingGeometry(ringX, ringY, ringNx, ringNy, primaryVinePath, secondaryVinePath)
}

/**
 * Draws a continuous, uniform-width silk filament streak along [ring] using polar SweepGradient
 * and closed normal-offset geometry (zero dot segments and zero bulbous head flare).
 */
private class UniformTrailRenderer(
    private val ring: VineRingGeometry,
    private val cx: Float,
    private val cy: Float,
    private val steps: Int = 48,
) {
    private val pxBuf = FloatArray(steps + 1)
    private val pyBuf = FloatArray(steps + 1)
    private val nxBuf = FloatArray(steps + 1)
    private val nyBuf = FloatArray(steps + 1)
    private val stopPositions = FloatArray(7)
    private val stopKeys = floatArrayOf(0f, 0.22f, 0.48f, 0.72f, 0.90f, 0.985f, 1.0f)
    private val haloPath = android.graphics.Path()
    private val corePath = android.graphics.Path()
    private val shaderMatrix = android.graphics.Matrix()
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun draw(
        scope: DrawScope,
        headFrac: Float,
        trailSpan: Float,
        coreHalfW: Float,
        haloHalfW: Float,
        haloColors: IntArray,
        coreColors: IntArray,
    ) {
        val tailFrac = headFrac - trailSpan
        for (i in 0..steps) {
            val f = i.toFloat() / steps
            val s = fractPositive(tailFrac + f * trailSpan) * VINE_RING_STEPS
            val idx0 = floor(s).toInt().coerceIn(0, VINE_RING_STEPS - 1)
            val frac = s - idx0
            val idx1 = idx0 + 1
            pxBuf[i] = ring.ringX[idx0] + (ring.ringX[idx1] - ring.ringX[idx0]) * frac
            pyBuf[i] = ring.ringY[idx0] + (ring.ringY[idx1] - ring.ringY[idx0]) * frac
            val nx = ring.ringNx[idx0] + (ring.ringNx[idx1] - ring.ringNx[idx0]) * frac
            val ny = ring.ringNy[idx0] + (ring.ringNy[idx1] - ring.ringNy[idx0]) * frac
            val l = hypot(nx, ny).coerceAtLeast(0.001f)
            nxBuf[i] = nx / l
            nyBuf[i] = ny / l
        }

        val startAngleRad = atan2(pyBuf[0] - cy, pxBuf[0] - cx)
        val startAngleDeg = startAngleRad * LIULI_RAD_TO_DEG
        var prevAngle = startAngleRad
        for (j in stopKeys.indices) {
            val idx = (stopKeys[j] * steps).roundToInt().coerceIn(0, steps)
            var a = atan2(pyBuf[idx] - cy, pxBuf[idx] - cx)
            while (a < prevAngle) a += LIULI_TAU
            prevAngle = a
            val rawPos = ((a - startAngleRad) / LIULI_TAU).coerceIn(0f, 0.9995f)
            stopPositions[j] = if (j > 0) max(rawPos, stopPositions[j - 1] + 0.0004f).coerceAtMost(0.9999f) else rawPos
        }

        traceUniformRibbon(haloPath, haloHalfW)
        traceUniformRibbon(corePath, coreHalfW)

        shaderMatrix.setRotate(startAngleDeg, cx, cy)
        val haloShader = SweepGradient(cx, cy, haloColors, stopPositions).apply { setLocalMatrix(shaderMatrix) }
        val coreShader = SweepGradient(cx, cy, coreColors, stopPositions).apply { setLocalMatrix(shaderMatrix) }
        haloPaint.shader = haloShader
        corePaint.shader = coreShader

        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawPath(haloPath, haloPaint)
            canvas.nativeCanvas.drawPath(corePath, corePaint)
        }
    }

    private fun traceUniformRibbon(target: android.graphics.Path, halfW: Float) {
        target.rewind()
        for (i in 0..steps) {
            val f = i.toFloat() / steps
            val wMul = when {
                f < 0.25f -> 0.25f + (f / 0.25f) * 0.75f
                f > 0.965f -> 0.58f + ((1f - f) / 0.035f) * 0.42f
                else -> 1.0f
            }
            val hw = halfW * wMul
            val ox = pxBuf[i] + nxBuf[i] * hw
            val oy = pyBuf[i] + nyBuf[i] * hw
            if (i == 0) target.moveTo(ox, oy) else target.lineTo(ox, oy)
        }
        for (i in steps downTo 0) {
            val f = i.toFloat() / steps
            val wMul = when {
                f < 0.25f -> 0.25f + (f / 0.25f) * 0.75f
                f > 0.965f -> 0.58f + ((1f - f) / 0.035f) * 0.42f
                else -> 1.0f
            }
            val hw = halfW * wMul
            target.lineTo(pxBuf[i] - nxBuf[i] * hw, pyBuf[i] - nyBuf[i] * hw)
        }
        target.close()
    }
}

private class PreparedGinkgoFan(
    val ox: Float,
    val oy: Float,
    val baseAngleDeg: Float,
    val swayPhase: Float,
    val path: Path,
    val veinPaths: List<Path>,
    val fillBrush: Brush,
)

private class PreparedBerryCluster(
    val ox: Float,
    val oy: Float,
    val baseAngleDeg: Float,
    val phaseOff: Float,
    val offsets: List<Offset>,
    val radii: FloatArray,
    val beadBrushes: List<Brush>,
    val haloBrushes: List<Brush>,
)

private class PreparedBellflower(
    val bx: Float,
    val by: Float,
    val baseAngleDeg: Float,
    val swayPhase: Float,
    val path: Path,
    val fillBrush: Brush,
    val stamenCenter: Offset,
    val stamenRadius: Float,
)

private class PreparedWisteriaRaceme(
    val cx: Float,
    val cy: Float,
    val swayPhase: Float,
    val kWeight: Float,
    val radius: Float,
    val brush: Brush,
)

private fun prepareGinkgoFan(
    ox: Float,
    oy: Float,
    angleRad: Float,
    lenPx: Float,
    spanRad: Float,
    emeraldTone: Boolean,
    isDark: Boolean,
    swayPhase: Float,
): PreparedGinkgoFan {
    val h = spanRad * 0.5f
    val notchR = lenPx * 0.72f
    val path = Path().apply {
        moveTo(0f, 0f)
        quadraticTo(
            lenPx * 0.42f * cos(-h * 0.65f),
            lenPx * 0.42f * sin(-h * 0.65f),
            lenPx * cos(-h),
            lenPx * sin(-h),
        )
        quadraticTo(
            lenPx * 1.04f * cos(-h * 0.42f),
            lenPx * 1.04f * sin(-h * 0.42f),
            notchR,
            0f,
        )
        quadraticTo(
            lenPx * 1.04f * cos(h * 0.42f),
            lenPx * 1.04f * sin(h * 0.42f),
            lenPx * cos(h),
            lenPx * sin(h),
        )
        quadraticTo(
            lenPx * 0.42f * cos(h * 0.65f),
            lenPx * 0.42f * sin(h * 0.65f),
            0f,
            0f,
        )
        close()
    }
    val veinPaths = floatArrayOf(-0.52f, -0.22f, 0.22f, 0.52f).map { k ->
        Path().apply {
            moveTo(lenPx * 0.12f, 0f)
            lineTo(lenPx * 0.84f * cos(k * h), lenPx * 0.84f * sin(k * h))
        }
    }
    val stops = when {
        emeraldTone && isDark -> arrayOf(0f to Color(0xE00D9488), 0.58f to Color(0xECFBBF24), 1f to Color(0xF5FEF08A))
        emeraldTone -> arrayOf(0f to Color(0xDB059669), 0.58f to Color(0xE6F59E0B), 1f to Color(0xF2FDE68A))
        isDark -> arrayOf(0f to Color(0xE0D97706), 0.55f to Color(0xECFBBF24), 1f to Color(0xF5FFFBEB))
        else -> arrayOf(0f to Color(0xDBB45309), 0.55f to Color(0xE6F59E0B), 1f to Color(0xF2FEF3C7))
    }
    val fillBrush = Brush.radialGradient(
        colorStops = stops,
        center = Offset(lenPx * 0.45f, 0f),
        radius = lenPx * 1.05f,
    )
    return PreparedGinkgoFan(
        ox = ox,
        oy = oy,
        baseAngleDeg = angleRad * LIULI_RAD_TO_DEG,
        swayPhase = swayPhase,
        path = path,
        veinPaths = veinPaths,
        fillBrush = fillBrush,
    )
}

private fun prepareBerryCluster(
    ox: Float,
    oy: Float,
    angleRad: Float,
    scalePx: Float,
    phaseOff: Float,
    isDark: Boolean,
): PreparedBerryCluster {
    val centers = listOf(
        Offset(3.5f * scalePx, -2.2f * scalePx),
        Offset(5.8f * scalePx, 1.8f * scalePx),
        Offset(1.8f * scalePx, 2.8f * scalePx),
    )
    val radii = floatArrayOf(2.3f * scalePx, 2.5f * scalePx, 1.9f * scalePx)
    val beadBrushes = centers.mapIndexed { idx, c ->
        val rad = radii[idx]
        Brush.radialGradient(
            colorStops = arrayOf(
                0f to Color(0xFFFFFBEB),
                0.45f to if (isDark) Color(0xFFFDE047) else Color(0xFFFBBF24),
                1f to if (isDark) Color(0xFFD97706) else Color(0xFFB45309),
            ),
            center = Offset(c.x - rad * 0.28f, c.y - rad * 0.28f),
            radius = rad * 1.3f,
        )
    }
    val haloBrushes = centers.mapIndexed { idx, c ->
        val rad = radii[idx]
        Brush.radialGradient(
            colorStops = arrayOf(
                0f to if (isDark) Color(0x7AFDE047) else Color(0x52F59E0B),
                1f to Color.Transparent,
            ),
            center = c,
            radius = rad * 2.2f,
        )
    }
    return PreparedBerryCluster(
        ox = ox,
        oy = oy,
        baseAngleDeg = angleRad * LIULI_RAD_TO_DEG,
        phaseOff = phaseOff,
        offsets = centers,
        radii = radii,
        beadBrushes = beadBrushes,
        haloBrushes = haloBrushes,
    )
}

private fun prepareBellflower(
    bx: Float,
    by: Float,
    angleRad: Float,
    bellSize: Float,
    swayPhase: Float,
    isDark: Boolean,
): PreparedBellflower {
    val path = Path().apply {
        moveTo(0f, 0f)
        cubicTo(bellSize * 0.35f, -bellSize * 0.55f, bellSize * 0.78f, -bellSize * 0.48f, bellSize, -bellSize * 0.65f)
        quadraticTo(bellSize * 0.85f, -bellSize * 0.15f, bellSize * 1.06f, 0f)
        quadraticTo(bellSize * 0.85f, bellSize * 0.15f, bellSize, bellSize * 0.65f)
        cubicTo(bellSize * 0.78f, bellSize * 0.48f, bellSize * 0.35f, bellSize * 0.55f, 0f, 0f)
        close()
    }
    val fillBrush = Brush.linearGradient(
        colors = listOf(
            if (isDark) Color(0xEB0EA5E9) else Color(0xEB0284C7),
            if (isDark) Color(0xE87DD3FC) else Color(0xE638BDF8),
            Color(0xF5F0FDFA),
        ),
        start = Offset.Zero,
        end = Offset(bellSize * 1.05f, 0f),
    )
    return PreparedBellflower(
        bx = bx,
        by = by,
        baseAngleDeg = angleRad * LIULI_RAD_TO_DEG,
        swayPhase = swayPhase,
        path = path,
        fillBrush = fillBrush,
        stamenCenter = Offset(bellSize * 1.02f, 0f),
        stamenRadius = bellSize * 0.21f,
    )
}

private fun DrawScope.drawPreparedLeaves(
    leaves: List<PreparedLeaf>,
    tRad: Float,
    rimColor: Color,
    veinColor: Color,
    rimStroke: Stroke,
    veinStroke: Stroke,
) {
    for (i in leaves.indices) {
        val leaf = leaves[i]
        val swayDeg = sin(tRad + leaf.swayPhase) * leaf.swayAmpDeg
        withTransform({
            translate(left = leaf.ox, top = leaf.oy)
            rotate(degrees = leaf.baseAngleDeg + swayDeg, pivot = Offset.Zero)
        }) {
            drawPath(path = leaf.path, brush = leaf.fillBrush)
            drawPath(path = leaf.path, color = rimColor, style = rimStroke)
            drawPath(path = leaf.veinPath, color = veinColor, style = veinStroke)
        }
    }
}

private fun Modifier.liuliUnder1dBotanicalBorder(
    cornerRadius: Dp,
    isDark: Boolean,
    phaseState: State<Float>?,
    phaseOffset: Float,
): Modifier = drawWithCache {
    val dp = density
    val w = size.width
    val h = size.height
    val r = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)

    val auraPath = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = 0f,
                top = 0f,
                right = w,
                bottom = h,
                topLeftCornerRadius = CornerRadius(r, r),
                topRightCornerRadius = CornerRadius(r, r),
                bottomRightCornerRadius = CornerRadius(r, r),
                bottomLeftCornerRadius = CornerRadius(r, r),
            ),
        )
    }
    val auraColor = if (isDark) Color(0x38FB7185) else Color(0x24E11D48)
    val auraStroke = Stroke(width = 4.5f * dp)

    val vineRing = buildBotanicalVineRing(
        w = w, h = h, r = r, dp = dp,
        primaryAmp1 = 1.15f, primaryFreq1 = 9f, primaryAmp2 = 0.40f, primaryFreq2 = 15f,
        secondaryAmp1 = 1.25f, secondaryFreq1 = 9f, secondaryAmp2 = 0.45f, secondaryFreq2 = 13f,
    )
    val primaryVinePath = vineRing.primaryPath
    val secondaryVinePath = vineRing.secondaryPath

    val stemBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFF2DD4BF), Color(0xFFFB7185), Color(0xFFFBBF24), Color(0xFF34D399))
        } else {
            listOf(Color(0xFF0D9488), Color(0xFFE11D48), Color(0xFFD97706), Color(0xFF059669))
        },
        start = Offset.Zero,
        end = Offset(w, h),
    )
    val primaryVineStroke = Stroke(width = 2.0f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val secondaryVineColor = if (isDark) Color(0xB8FDE047) else Color(0xADD97706)
    val secondaryVineStroke = Stroke(width = 1.15f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)

    val leaves = ArrayList<PreparedLeaf>(26)
    val buds = ArrayList<PreparedBud>(6)
    val tendrils = ArrayList<PreparedTendril>(2)
    val twigPaths = ArrayList<Pair<Path, Stroke>>(4)
    val twigColor = if (isDark) Color(0xE02DD4BF) else Color(0xD90D9488)

    fun addCornerSprig(anchorS: Float, dirSign: Float, scale: Float, phaseOff: Float, hero: Boolean) {
        val pt0 = sampleRoundedRectPerimeter(anchorS, w, h, r)
        val pt1 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.032f * scale, w, h, r)
        val pt2 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.070f * scale, w, h, r)

        val lift1 = 4.6f * scale * dp
        val lift2 = 9.0f * scale * dp
        val x1 = pt1.x + pt1.nx * lift1
        val y1 = pt1.y + pt1.ny * lift1
        val x2 = pt2.x + pt2.nx * lift2
        val y2 = pt2.y + pt2.ny * lift2

        val twigPath = Path().apply {
            moveTo(pt0.x, pt0.y)
            quadraticTo(x1, y1, x2, y2)
        }
        twigPaths.add(twigPath to Stroke(width = (if (hero) 1.95f else 1.45f) * dp, cap = StrokeCap.Round))

        val baseAng = atan2(y2 - pt0.y, x2 - pt0.x)
        val midX = (pt0.x + 2f * x1 + x2) * 0.25f
        val midY = (pt0.y + 2f * y1 + y2) * 0.25f
        val axilX = pt0.x + (midX - pt0.x) * 0.45f + pt0.nx * (1.8f * scale * dp)
        val axilY = pt0.y + (midY - pt0.y) * 0.45f + pt0.ny * (1.8f * scale * dp)
        val sprigSwayPhase = anchorS * LIULI_TAU * 2f

        leaves.add(
            prepareLeaf(
                ox = axilX,
                oy = axilY,
                angleRad = baseAng - dirSign * 0.68f,
                lenPx = 11.6f * scale * dp,
                widthPx = 3.5f * scale * dp,
                curve = -0.34f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.JADE,
                swayPhase = sprigSwayPhase,
                swayAmpDeg = 3.0f,
            ),
        )
        leaves.add(
            prepareLeaf(
                ox = midX,
                oy = midY,
                angleRad = baseAng + dirSign * 0.58f,
                lenPx = 10.6f * scale * dp,
                widthPx = 3.3f * scale * dp,
                curve = 0.32f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.ROSE,
                swayPhase = sprigSwayPhase,
                swayAmpDeg = 3.0f,
            ),
        )
        leaves.add(
            prepareLeaf(
                ox = midX,
                oy = midY,
                angleRad = baseAng - dirSign * 0.50f,
                lenPx = 9.6f * scale * dp,
                widthPx = 3.0f * scale * dp,
                curve = -0.28f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.GOLD,
                swayPhase = sprigSwayPhase,
                swayAmpDeg = 3.0f,
            ),
        )
        if (hero) {
            val b3x = midX + (x2 - midX) * 0.55f
            val b3y = midY + (y2 - midY) * 0.55f
            leaves.add(
                prepareLeaf(
                    ox = b3x,
                    oy = b3y,
                    angleRad = baseAng + dirSign * 0.44f,
                    lenPx = 9.2f * scale * dp,
                    widthPx = 2.9f * scale * dp,
                    curve = 0.28f * dirSign,
                    isDark = isDark,
                    tone = LiuliLeafTone.JADE,
                    swayPhase = sprigSwayPhase,
                    swayAmpDeg = 3.0f,
                ),
            )
            tendrils.add(
                prepareTendril(
                    ox = b3x,
                    oy = b3y,
                    angleRad = baseAng - dirSign * 0.30f,
                    lenPx = 10.0f * scale * dp,
                    curlDir = dirSign,
                    swayPhase = sprigSwayPhase,
                ),
            )
        }

        // Primary bud fanning gracefully outward off twig crown ("含苞待放")
        buds.add(
            prepareBud(
                ox = x2,
                oy = y2,
                angleRad = baseAng + dirSign * 0.14f,
                sizePx = (if (hero) 12.8f else 10.4f) * scale * dp,
                phaseOff = phaseOff,
                swaySeed = sprigSwayPhase,
                isDark = isDark,
            ),
        )
        if (hero) {
            // Side forked bud branching asymmetrically away from edge
            val forkEndX = midX + pt1.nx * (4.2f * scale * dp)
            val forkEndY = midY + pt1.ny * (4.2f * scale * dp)
            val forkPath = Path().apply {
                moveTo(midX, midY)
                lineTo(forkEndX, forkEndY)
            }
            twigPaths.add(forkPath to Stroke(width = 1.35f * dp, cap = StrokeCap.Round))
            buds.add(
                prepareBud(
                    ox = forkEndX,
                    oy = forkEndY,
                    angleRad = baseAng - dirSign * 0.72f,
                    sizePx = 9.6f * scale * dp,
                    phaseOff = phaseOff + 1.8f,
                    swaySeed = sprigSwayPhase,
                    isDark = isDark,
                ),
            )
        }
    }

    addCornerSprig(0.355f, 1f, 1.0f, 0.0f, true)
    addCornerSprig(0.855f, 1f, 1.0f, 3.1f, true)
    addCornerSprig(0.945f, 1f, 0.88f, 1.6f, false)
    addCornerSprig(0.500f, -1f, 0.88f, 4.7f, false)

    // Asymmetric staggered leaves & tiny blooming side shoots along upper and lower rails
    data class RailLeafSpec(
        val s: Float,
        val side: Float,
        val len: Float,
        val wid: Float,
        val stemLift: Float,
        val nBlend: Float,
        val tone: LiuliLeafTone,
    )
    val railSpecs = listOf(
        RailLeafSpec(0.06f, 1f, 9.4f, 2.9f, 1.8f, 0.56f, LiuliLeafTone.JADE),
        RailLeafSpec(0.13f, -1f, 7.6f, 2.4f, 0.0f, -0.18f, LiuliLeafTone.ROSE),
        RailLeafSpec(0.21f, 1f, 9.2f, 2.8f, 2.1f, 0.62f, LiuliLeafTone.GOLD),
        RailLeafSpec(0.28f, -1f, 7.8f, 2.4f, 0.0f, -0.18f, LiuliLeafTone.JADE),
        RailLeafSpec(0.59f, 1f, 9.2f, 2.8f, 1.9f, 0.58f, LiuliLeafTone.JADE),
        RailLeafSpec(0.66f, -1f, 7.6f, 2.4f, 0.0f, -0.18f, LiuliLeafTone.GOLD),
        RailLeafSpec(0.73f, 1f, 9.5f, 2.9f, 2.2f, 0.64f, LiuliLeafTone.ROSE),
        RailLeafSpec(0.80f, -1f, 7.8f, 2.4f, 0.0f, -0.18f, LiuliLeafTone.JADE),
    )
    for (spec in railSpecs) {
        val pt = sampleRoundedRectPerimeter(spec.s, w, h, r)
        val ox = pt.x + pt.nx * (spec.stemLift * dp)
        val oy = pt.y + pt.ny * (spec.stemLift * dp)
        if (spec.stemLift > 0.1f) {
            val petiole = Path().apply {
                moveTo(pt.x, pt.y)
                lineTo(ox, oy)
            }
            twigPaths.add(petiole to Stroke(width = 1.15f * dp, cap = StrokeCap.Round))
        }
        val ang = atan2(pt.ty + pt.ny * spec.nBlend, pt.tx + pt.nx * spec.nBlend)
        leaves.add(
            prepareLeaf(
                ox = ox,
                oy = oy,
                angleRad = ang,
                lenPx = spec.len * dp,
                widthPx = spec.wid * dp,
                curve = -0.26f * spec.side,
                isDark = isDark,
                tone = spec.tone,
                swayPhase = spec.s * LIULI_TAU * 3f,
                swayAmpDeg = 3.5f,
            ),
        )
    }
    // Two mid-rail staggered accent buds reaching gently upward/downward off short stems
    for ((railS, railOff) in listOf(0.165f to 2.4f, 0.695f to 4.2f)) {
        val pt = sampleRoundedRectPerimeter(railS, w, h, r)
        val stemTipX = pt.x + pt.nx * (2.6f * dp) + pt.tx * (2.2f * dp)
        val stemTipY = pt.y + pt.ny * (2.6f * dp) + pt.ty * (2.2f * dp)
        val stemPath = Path().apply {
            moveTo(pt.x, pt.y)
            lineTo(stemTipX, stemTipY)
        }
        twigPaths.add(stemPath to Stroke(width = 1.25f * dp, cap = StrokeCap.Round))
        val budAng = atan2(pt.ty + pt.ny * 0.78f, pt.tx + pt.nx * 0.78f)
        buds.add(
            prepareBud(
                ox = stemTipX,
                oy = stemTipY,
                angleRad = budAng,
                sizePx = 8.4f * dp,
                phaseOff = railOff,
                swaySeed = railS * LIULI_TAU * 2f,
                isDark = isDark,
            ),
        )
    }

    val leafRimColor = if (isDark) Color(0x6BFFFFFF) else Color(0xADFFFFFF)
    val leafVeinColor = if (isDark) Color(0x8CFFF8EB) else Color(0xC7FFFFFF)
    val leafRimStroke = Stroke(width = 0.70f * dp)
    val leafVeinStroke = Stroke(width = 0.65f * dp, cap = StrokeCap.Round)
    val budRimColor = if (isDark) Color(0x7AFFFFFF) else Color(0xBFFFFFFF)
    val budRimStroke = Stroke(width = 0.65f * dp)
    val sepalColor = if (isDark) Color(0xF22DD4BF) else Color(0xEB0D9488)
    val tendrilColor = if (isDark) Color(0xB85EEAD4) else Color(0xB30D9488)
    val tendrilStroke = Stroke(width = 1.05f * dp, cap = StrokeCap.Round)

    // Headless uniform-width smooth long-tail pulse renderer (no segment dots or giant head flare)
    val trailRenderer = UniformTrailRenderer(vineRing, w * 0.5f, h * 0.5f)
    val u1dHaloColors = if (isDark) {
        intArrayOf(
            0x00FB7185.toInt(), 0x10FB7185.toInt(), 0x26FDE047.toInt(),
            0x4EFDE047.toInt(), 0x62FEF08A.toInt(), 0x5CFEFACD.toInt(), 0x42FDE047.toInt(),
        )
    } else {
        intArrayOf(
            0x00E15F2A.toInt(), 0x12E15F2A.toInt(), 0x2AE11D48.toInt(),
            0x4CF59E0B.toInt(), 0x5CF59E0B.toInt(), 0x58FFFCE0.toInt(), 0x42F59E0B.toInt(),
        )
    }
    val u1dCoreColors = if (isDark) {
        intArrayOf(
            0x00FB7185.toInt(), 0x2CFDE047.toInt(), 0x7AFDE047.toInt(),
            0xCEFEF08A.toInt(), 0xEDFFFCE8.toInt(), 0xE8FFFCE8.toInt(), 0xCCFEF08A.toInt(),
        )
    } else {
        intArrayOf(
            0x00E15F2A.toInt(), 0x2CE15F2A.toInt(), 0x7CE11D48.toInt(),
            0xCCF59E0B.toInt(), 0xEBFFFCE0.toInt(), 0xE6FFFCE0.toInt(), 0xC8F59E0B.toInt(),
        )
    }

    onDrawWithContent {
        drawContent()

        val rawPhase = phaseState?.value ?: 0.18f
        val phase = fractPositive(rawPhase + phaseOffset)
        val tRad = phase * LIULI_TAU

        // Soft botanical perimeter aura + braided double vines
        drawPath(path = auraPath, color = auraColor, style = auraStroke)
        drawPath(path = primaryVinePath, brush = stemBrush, style = primaryVineStroke)
        drawPath(path = secondaryVinePath, color = secondaryVineColor, style = secondaryVineStroke)

        // Arched twig stems
        for (i in twigPaths.indices) {
            val pair = twigPaths[i]
            drawPath(path = pair.first, color = twigColor, style = pair.second)
        }

        // Uniform-width continuous long-tail dual streaks along primary vine (faster urgent sweep)
        val pulsePhase = fractPositive(rawPhase * 2f + phaseOffset)
        trailRenderer.draw(
            scope = this,
            headFrac = pulsePhase,
            trailSpan = 0.28f,
            coreHalfW = 1.35f * dp,
            haloHalfW = 2.90f * dp,
            haloColors = u1dHaloColors,
            coreColors = u1dCoreColors,
        )
        trailRenderer.draw(
            scope = this,
            headFrac = fractPositive(pulsePhase + 0.5f),
            trailSpan = 0.28f,
            coreHalfW = 1.35f * dp,
            haloHalfW = 2.90f * dp,
            haloColors = u1dHaloColors,
            coreColors = u1dCoreColors,
        )

        // Translucent glazed foliage + curling tendrils
        drawPreparedLeaves(leaves, tRad, leafRimColor, leafVeinColor, leafRimStroke, leafVeinStroke)
        for (i in tendrils.indices) {
            val td = tendrils[i]
            val swayDeg = sin(tRad + td.swayPhase) * 2.86f
            withTransform({
                translate(left = td.ox, top = td.oy)
                rotate(degrees = td.baseAngleDeg + swayDeg, pivot = Offset.Zero)
            }) {
                drawPath(path = td.path, color = tendrilColor, style = tendrilStroke)
            }
        }

        // Swelling "含苞待放" breathing flower buds
        for (i in buds.indices) {
            val bd = buds[i]
            val bloom01 = 0.5f + 0.5f * sin(tRad + bd.phaseOff)
            val breathScale = 0.94f + 0.10f * bloom01
            val spreadDeg = (0.08f + 0.14f * bloom01) * LIULI_RAD_TO_DEG
            val swayDeg = sin(tRad + bd.swaySeed) * 2.86f
            withTransform({
                translate(left = bd.ox, top = bd.oy)
                rotate(degrees = bd.baseAngleDeg + swayDeg, pivot = Offset.Zero)
                scale(scaleX = breathScale, scaleY = breathScale, pivot = Offset.Zero)
            }) {
                drawCircle(
                    brush = if (bloom01 > 0.5f) bd.haloBloomBrush else bd.haloIdleBrush,
                    radius = bd.haloRadiusPx,
                    center = bd.haloCenterOffset,
                    alpha = 0.72f + 0.28f * bloom01,
                )
                drawPath(path = bd.corePath, brush = bd.coreBrush)
                withTransform({ rotate(degrees = -spreadDeg, pivot = Offset.Zero) }) {
                    drawPath(path = bd.petalUpperPath, brush = bd.petalUpperBrush)
                    drawPath(path = bd.petalUpperPath, color = budRimColor, style = budRimStroke)
                }
                withTransform({ rotate(degrees = spreadDeg, pivot = Offset.Zero) }) {
                    drawPath(path = bd.petalLowerPath, brush = bd.petalLowerBrush)
                    drawPath(path = bd.petalLowerPath, color = budRimColor, style = budRimStroke)
                }
                drawPath(path = bd.sepalUpperPath, color = sepalColor)
                drawPath(path = bd.sepalLowerPath, color = sepalColor)
            }
        }
    }
}

/**
 * Tier 2 Bespoke Border (≤ 3 Days): 「金秋银杏 · 玉果锦簇」 — equal craft, distinct golden fan silhouette.
 */
private fun Modifier.liuliWithin3dBotanicalBorder(
    cornerRadius: Dp,
    isDark: Boolean,
    phaseState: State<Float>?,
    phaseOffset: Float,
): Modifier = drawWithCache {
    val dp = density
    val w = size.width
    val h = size.height
    val r = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)

    val auraPath = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                0f, 0f, w, h, CornerRadius(r, r), CornerRadius(r, r), CornerRadius(r, r), CornerRadius(r, r),
            ),
        )
    }
    val auraColor = if (isDark) Color(0x36FBBF24) else Color(0x26D97706)
    val auraStroke = Stroke(width = 4.0f * dp)

    val vineRing = buildBotanicalVineRing(
        w = w, h = h, r = r, dp = dp,
        primaryAmp1 = 1.00f, primaryFreq1 = 8f, primaryAmp2 = 0.35f, primaryFreq2 = 14f,
        secondaryAmp1 = 1.10f, secondaryFreq1 = 8f, secondaryAmp2 = 0.38f, secondaryFreq2 = 12f,
    )
    val stemBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFF38BDF8), Color(0xFFFBBF24), Color(0xFF34D399), Color(0xFFFDE047))
        } else {
            listOf(Color(0xFFB45309), Color(0xFFF59E0B), Color(0xFF059669), Color(0xFFD97706))
        },
        start = Offset.Zero,
        end = Offset(w, h),
    )
    val primaryStroke = Stroke(width = 1.9f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val secondaryColor = if (isDark) Color(0x995EEAD4) else Color(0x94059669)
    val secondaryStroke = Stroke(width = 1.05f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)

    val twigPaths = ArrayList<Pair<Path, Stroke>>(6)
    val twigColor = if (isDark) Color(0xDBFBBF24) else Color(0xD1B45309)
    val fans = ArrayList<PreparedGinkgoFan>(18)
    val berries = ArrayList<PreparedBerryCluster>(4)

    fun addGinkgoCorner(anchorS: Float, dirSign: Float, scale: Float, phaseOff: Float, hero: Boolean) {
        val pt0 = sampleRoundedRectPerimeter(anchorS, w, h, r)
        val pt1 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.030f * scale, w, h, r)
        val pt2 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.068f * scale, w, h, r)
        val x1 = pt1.x + pt1.nx * (4.4f * scale * dp)
        val y1 = pt1.y + pt1.ny * (4.4f * scale * dp)
        val x2 = pt2.x + pt2.nx * (8.6f * scale * dp)
        val y2 = pt2.y + pt2.ny * (8.6f * scale * dp)
        twigPaths.add(
            Path().apply { moveTo(pt0.x, pt0.y); quadraticTo(x1, y1, x2, y2) } to
                Stroke(width = (if (hero) 1.85f else 1.35f) * dp, cap = StrokeCap.Round),
        )
        val baseAng = atan2(y2 - pt0.y, x2 - pt0.x)
        val midX = (pt0.x + 2f * x1 + x2) * 0.25f
        val midY = (pt0.y + 2f * y1 + y2) * 0.25f
        val sPhase = anchorS * LIULI_TAU * 2f

        fans.add(prepareGinkgoFan(midX, midY, baseAng - dirSign * 0.65f, 11.2f * scale * dp, 1.35f, true, isDark, sPhase))
        fans.add(prepareGinkgoFan(midX, midY, baseAng + dirSign * 0.55f, 10.6f * scale * dp, 1.30f, false, isDark, sPhase + 0.8f))
        fans.add(prepareGinkgoFan(x2, y2, baseAng + dirSign * 0.10f, 12.2f * scale * dp, 1.45f, false, isDark, sPhase + 1.4f))

        if (hero) {
            val fx = midX + pt1.nx * (4.0f * scale * dp)
            val fy = midY + pt1.ny * (4.0f * scale * dp)
            twigPaths.add(
                Path().apply { moveTo(midX, midY); lineTo(fx, fy) } to
                    Stroke(width = 1.25f * dp, cap = StrokeCap.Round),
            )
            berries.add(prepareBerryCluster(fx, fy, baseAng - dirSign * 0.5f, scale * 0.9f * dp, phaseOff, isDark))
        }
    }

    addGinkgoCorner(0.355f, 1f, 1.0f, 0.0f, true)
    addGinkgoCorner(0.855f, 1f, 1.0f, 2.8f, true)
    addGinkgoCorner(0.945f, 1f, 0.86f, 1.5f, false)
    addGinkgoCorner(0.500f, -1f, 0.86f, 4.4f, false)

    for ((spec, emerald) in listOf(
        Triple(0.07f, 1f, 9.2f) to false,
        Triple(0.16f, -1f, 8.2f) to true,
        Triple(0.24f, 1f, 9.0f) to false,
        Triple(0.58f, 1f, 9.2f) to true,
        Triple(0.68f, -1f, 8.4f) to false,
        Triple(0.77f, 1f, 9.0f) to false,
    )) {
        val (s, side, len) = spec
        val pt = sampleRoundedRectPerimeter(s, w, h, r)
        val ang = atan2(pt.ty + pt.ny * (0.52f * side), pt.tx + pt.nx * (0.52f * side))
        fans.add(prepareGinkgoFan(pt.x, pt.y, ang, len * dp, 1.22f, emerald, isDark, s * LIULI_TAU * 3f))
    }
    for ((rs, pOff) in listOf(0.19f to 1.2f, 0.72f to 3.6f)) {
        val pt = sampleRoundedRectPerimeter(rs, w, h, r)
        berries.add(
            prepareBerryCluster(
                pt.x + pt.nx * (2.5f * dp),
                pt.y + pt.ny * (2.5f * dp),
                atan2(pt.ny, pt.nx),
                0.85f * dp,
                pOff,
                isDark,
            ),
        )
    }

    val leafRimColor = if (isDark) Color(0x70FFFFFF) else Color(0xC2FFFFFF)
    val leafVeinColor = if (isDark) Color(0x94FFF8EB) else Color(0xD1FFFFFF)
    val leafRimStroke = Stroke(width = 0.72f * dp)
    val leafVeinStroke = Stroke(width = 0.58f * dp, cap = StrokeCap.Round)

    val trailRenderer = UniformTrailRenderer(vineRing, w * 0.5f, h * 0.5f)
    val haloColors = if (isDark) {
        intArrayOf(
            0x0038BDF8.toInt(), 0x0A38BDF8.toInt(), 0x1DFBBF24.toInt(),
            0x3AFBBF24.toInt(), 0x4AFEF08A.toInt(), 0x46FFFDF0.toInt(), 0x35FBBF24.toInt(),
        )
    } else {
        intArrayOf(
            0x000284C7.toInt(), 0x0B0284C7.toInt(), 0x1ED97706.toInt(),
            0x3BF59E0B.toInt(), 0x48F59E0B.toInt(), 0x44FFFBEB.toInt(), 0x35F59E0B.toInt(),
        )
    }
    val coreColors = if (isDark) {
        intArrayOf(
            0x0038BDF8.toInt(), 0x2238BDF8.toInt(), 0x5EFBBF24.toInt(),
            0x9EFEF08A.toInt(), 0xB8FFFDF0.toInt(), 0xB4FFFDF0.toInt(), 0x9EFEF08A.toInt(),
        )
    } else {
        intArrayOf(
            0x000284C7.toInt(), 0x220284C7.toInt(), 0x5ED97706.toInt(),
            0x9EF59E0B.toInt(), 0xB8FFFBEB.toInt(), 0xB4FFFBEB.toInt(), 0x9EF59E0B.toInt(),
        )
    }

    onDrawWithContent {
        drawContent()
        val raw = phaseState?.value ?: 0.25f
        val phase = fractPositive(raw + phaseOffset)
        val tRad = phase * LIULI_TAU

        drawPath(path = auraPath, color = auraColor, style = auraStroke)
        drawPath(path = vineRing.primaryPath, brush = stemBrush, style = primaryStroke)
        drawPath(path = vineRing.secondaryPath, color = secondaryColor, style = secondaryStroke)
        for (i in twigPaths.indices) {
            val p = twigPaths[i]
            drawPath(path = p.first, color = twigColor, style = p.second)
        }

        trailRenderer.draw(
            scope = this,
            headFrac = fractPositive(phase + 0.25f),
            trailSpan = 0.20f,
            coreHalfW = 1.10f * dp,
            haloHalfW = 2.25f * dp,
            haloColors = haloColors,
            coreColors = coreColors,
        )

        for (i in fans.indices) {
            val fan = fans[i]
            val swayDeg = sin(tRad + fan.swayPhase) * 2.4f
            withTransform({
                translate(left = fan.ox, top = fan.oy)
                rotate(degrees = fan.baseAngleDeg + swayDeg, pivot = Offset.Zero)
            }) {
                drawPath(path = fan.path, brush = fan.fillBrush)
                drawPath(path = fan.path, color = leafRimColor, style = leafRimStroke)
                for (v in fan.veinPaths.indices) {
                    drawPath(path = fan.veinPaths[v], color = leafVeinColor, style = leafVeinStroke)
                }
            }
        }
        for (i in berries.indices) {
            val cluster = berries[i]
            val pulse = 0.88f + 0.12f * sin(tRad + cluster.phaseOff)
            withTransform({
                translate(left = cluster.ox, top = cluster.oy)
                rotate(degrees = cluster.baseAngleDeg, pivot = Offset.Zero)
            }) {
                for (b in cluster.offsets.indices) {
                    val c = cluster.offsets[b]
                    val rad = cluster.radii[b]
                    drawCircle(brush = cluster.haloBrushes[b], radius = rad * 2.2f, center = c, alpha = pulse)
                    drawCircle(brush = cluster.beadBrushes[b], radius = rad, center = c)
                }
            }
        }
    }
}

/**
 * Tier 3 Bespoke Border (≤ 1 Week): 「翠竹风铃 · 碧波垂露」 — full artisan craft, sky-jade identity.
 */
private fun Modifier.liuliWithin1wBotanicalBorder(
    cornerRadius: Dp,
    isDark: Boolean,
    phaseState: State<Float>?,
    phaseOffset: Float,
): Modifier = drawWithCache {
    val dp = density
    val w = size.width
    val h = size.height
    val r = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)

    val auraPath = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                0f, 0f, w, h, CornerRadius(r, r), CornerRadius(r, r), CornerRadius(r, r), CornerRadius(r, r),
            ),
        )
    }
    val auraColor = if (isDark) Color(0x2E38BDF8) else Color(0x240284C7)
    val auraStroke = Stroke(width = 3.8f * dp)

    val vineRing = buildBotanicalVineRing(
        w = w, h = h, r = r, dp = dp,
        primaryAmp1 = 0.90f, primaryFreq1 = 7f, primaryAmp2 = 0.30f, primaryFreq2 = 12f,
        secondaryAmp1 = 0.95f, secondaryFreq1 = 7f, secondaryAmp2 = 0.32f, secondaryFreq2 = 10f,
    )
    val stemBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFF2DD4BF), Color(0xFF38BDF8), Color(0xFF22D3EE), Color(0xFF34D399))
        } else {
            listOf(Color(0xFF0D9488), Color(0xFF0284C7), Color(0xFF06B6D4), Color(0xFF059669))
        },
        start = Offset.Zero,
        end = Offset(w, h),
    )
    val primaryStroke = Stroke(width = 1.85f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val secondaryColor = if (isDark) Color(0x8A67E8F9) else Color(0x8538BDF8)
    val secondaryStroke = Stroke(width = 1.0f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)

    val bambooJoints = floatArrayOf(0.08f, 0.22f, 0.42f, 0.58f, 0.72f, 0.92f).map { js ->
        val idx = (js * VINE_RING_STEPS).roundToInt().coerceIn(0, VINE_RING_STEPS)
        val px = vineRing.ringX[idx]
        val py = vineRing.ringY[idx]
        val nx = vineRing.ringNx[idx] * 2.2f * dp
        val ny = vineRing.ringNy[idx] * 2.2f * dp
        Offset(px - nx, py - ny) to Offset(px + nx, py + ny)
    }
    val jointColor = if (isDark) Color(0xFF99F6E4) else Color(0xFF0F766E)
    val jointStroke = StrokeCap.Round

    val leaves = ArrayList<PreparedLeaf>(16)
    val bells = ArrayList<PreparedBellflower>(8)
    val dewCenters = ArrayList<Pair<Offset, Brush>>(4)
    val twigPaths = ArrayList<Pair<Path, Stroke>>(4)
    val stemColor = if (isDark) Color(0xE62DD4BF) else Color(0xE00D9488)

    fun addBellSpray(anchorS: Float, dirSign: Float, scale: Float) {
        val pt = sampleRoundedRectPerimeter(anchorS, w, h, r)
        val stemLen = 13.0f * scale * dp
        val cpX = pt.x + pt.nx * stemLen * 0.92f
        val cpY = pt.y + pt.ny * stemLen * 0.92f
        val archX = pt.x + pt.nx * stemLen * 0.72f + pt.tx * stemLen * 0.78f * dirSign
        val archY = pt.y + pt.ny * stemLen * 0.72f + pt.ty * stemLen * 0.78f * dirSign
        twigPaths.add(
            Path().apply { moveTo(pt.x, pt.y); quadraticTo(cpX, cpY, archX, archY) } to
                Stroke(width = 1.45f * scale * dp, cap = StrokeCap.Round),
        )
        val baseAng = atan2(archY - pt.y, archX - pt.x)
        val sPhase = anchorS * LIULI_TAU * 2f

        leaves.add(
            prepareLeaf(
                ox = pt.x + pt.nx * (2.0f * scale * dp),
                oy = pt.y + pt.ny * (2.0f * scale * dp),
                angleRad = baseAng - dirSign * 0.62f,
                lenPx = 11.8f * scale * dp,
                widthPx = 2.5f * scale * dp,
                curve = -0.22f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.BAMBOO,
                swayPhase = sPhase,
                swayAmpDeg = 2.0f,
            ),
        )
        leaves.add(
            prepareLeaf(
                ox = pt.x + (archX - pt.x) * 0.42f,
                oy = pt.y + (archY - pt.y) * 0.42f,
                angleRad = baseAng + dirSign * 0.54f,
                lenPx = 9.6f * scale * dp,
                widthPx = 2.2f * scale * dp,
                curve = 0.20f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.BAMBOO,
                swayPhase = sPhase + 0.5f,
                swayAmpDeg = 2.0f,
            ),
        )
        for ((k, bellScale) in listOf(0.64f to 6.8f, 0.96f to 5.6f)) {
            val oneMinusK = 1f - k
            val bx = oneMinusK * oneMinusK * pt.x + 2f * oneMinusK * k * cpX + k * k * archX
            val by = oneMinusK * oneMinusK * pt.y + 2f * oneMinusK * k * cpY + k * k * archY
            val bellAng = atan2(pt.ny, pt.nx) * 0.35f + baseAng * 0.65f + dirSign * 0.25f
            bells.add(prepareBellflower(bx, by, bellAng, bellScale * scale * dp, sPhase, isDark))
        }
        val dx = archX + pt.tx * (3.0f * scale * dp) * dirSign
        val dy = archY + pt.ty * (3.0f * scale * dp) * dirSign
        val dRadius = 2.1f * scale * dp
        dewCenters.add(
            Offset(dx, dy) to Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.White,
                    0.5f to if (isDark) Color(0xFF67E8F9) else Color(0xFF38BDF8),
                    1f to if (isDark) Color(0xB806B6D4) else Color(0xA60284C7),
                ),
                center = Offset(dx - 0.5f * dp, dy - 0.5f * dp),
                radius = dRadius * 1.15f,
            ),
        )
    }

    addBellSpray(0.355f, 1f, 1.0f)
    addBellSpray(0.855f, 1f, 1.0f)
    addBellSpray(0.945f, 1f, 0.85f)
    addBellSpray(0.500f, -1f, 0.85f)

    for ((spec, wid) in listOf(
        Triple(0.05f, 1f, 9.6f) to 2.3f,
        Triple(0.13f, -1f, 8.0f) to 2.0f,
        Triple(0.21f, 1f, 9.2f) to 2.2f,
        Triple(0.29f, -1f, 8.2f) to 2.0f,
        Triple(0.59f, 1f, 9.4f) to 2.3f,
        Triple(0.67f, -1f, 8.0f) to 2.0f,
        Triple(0.75f, 1f, 9.2f) to 2.2f,
        Triple(0.81f, -1f, 8.2f) to 2.0f,
    )) {
        val (s, side, len) = spec
        val pt = sampleRoundedRectPerimeter(s, w, h, r)
        val ang = atan2(pt.ty + pt.ny * (0.48f * side), pt.tx + pt.nx * (0.48f * side))
        leaves.add(
            prepareLeaf(
                ox = pt.x,
                oy = pt.y,
                angleRad = ang,
                lenPx = len * dp,
                widthPx = wid * dp,
                curve = -0.22f * side,
                isDark = isDark,
                tone = LiuliLeafTone.BAMBOO,
                swayPhase = s * LIULI_TAU * 3f,
                swayAmpDeg = 2.2f,
            ),
        )
    }

    val leafRimColor = if (isDark) Color(0x6BFFFFFF) else Color(0xB8FFFFFF)
    val leafVeinColor = if (isDark) Color(0x8CFFF8EB) else Color(0xC7FFFFFF)
    val leafRimStroke = Stroke(width = 0.65f * dp)
    val leafVeinStroke = Stroke(width = 0.60f * dp, cap = StrokeCap.Round)
    val stamenColor = if (isDark) Color(0xFFA5F3FC) else Color.White
    val dewRadiusPx = 2.05f * dp

    onDrawWithContent {
        drawContent()
        val raw = phaseState?.value ?: 0.30f
        val phase = fractPositive(raw + phaseOffset)
        val tRad = phase * LIULI_TAU

        drawPath(path = auraPath, color = auraColor, style = auraStroke)
        drawPath(path = vineRing.primaryPath, brush = stemBrush, style = primaryStroke)
        drawPath(path = vineRing.secondaryPath, color = secondaryColor, style = secondaryStroke)
        for (i in bambooJoints.indices) {
            val j = bambooJoints[i]
            drawLine(color = jointColor, start = j.first, end = j.second, strokeWidth = 1.6f * dp, cap = jointStroke)
        }
        for (i in twigPaths.indices) {
            val p = twigPaths[i]
            drawPath(path = p.first, color = stemColor, style = p.second)
        }

        drawPreparedLeaves(leaves, tRad, leafRimColor, leafVeinColor, leafRimStroke, leafVeinStroke)

        for (i in bells.indices) {
            val b = bells[i]
            val swayDeg = sin(tRad + b.swayPhase) * 2.5f
            withTransform({
                translate(left = b.bx, top = b.by)
                rotate(degrees = b.baseAngleDeg + swayDeg, pivot = Offset.Zero)
            }) {
                drawPath(path = b.path, brush = b.fillBrush)
                drawPath(path = b.path, color = leafRimColor, style = leafRimStroke)
                drawCircle(color = stamenColor, radius = b.stamenRadius, center = b.stamenCenter)
            }
        }
        for (i in dewCenters.indices) {
            val d = dewCenters[i]
            drawCircle(brush = d.second, radius = dewRadiusPx, center = d.first)
        }
    }
}

/**
 * Tier 4 Bespoke Border (≤ 2 Weeks): 「月夜紫藤 · 银蔓星穗」 — full artisan craft, twilight wisteria racemes.
 */
private fun Modifier.liuliWithin2wBotanicalBorder(
    cornerRadius: Dp,
    isDark: Boolean,
    phaseState: State<Float>?,
    phaseOffset: Float,
): Modifier = drawWithCache {
    val dp = density
    val w = size.width
    val h = size.height
    val r = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)

    val auraPath = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                0f, 0f, w, h, CornerRadius(r, r), CornerRadius(r, r), CornerRadius(r, r), CornerRadius(r, r),
            ),
        )
    }
    val auraColor = if (isDark) Color(0x33A78BFA) else Color(0x247C3AED)
    val auraStroke = Stroke(width = 3.8f * dp)

    val vineRing = buildBotanicalVineRing(
        w = w, h = h, r = r, dp = dp,
        primaryAmp1 = 0.95f, primaryFreq1 = 8f, primaryAmp2 = 0.30f, primaryFreq2 = 13f,
        secondaryAmp1 = 1.00f, secondaryFreq1 = 8f, secondaryAmp2 = 0.34f, secondaryFreq2 = 11f,
    )
    val stemBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFF818CF8), Color(0xFFC4B5FD), Color(0xFFE879F9), Color(0xFF7DD3FC))
        } else {
            listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFA855F7), Color(0xFF0EA5E9))
        },
        start = Offset.Zero,
        end = Offset(w, h),
    )
    val primaryStroke = Stroke(width = 1.85f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val secondaryColor = if (isDark) Color(0x8FE9D5FF) else Color(0x85A855F7)
    val secondaryStroke = Stroke(width = 1.0f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)

    val leaves = ArrayList<PreparedLeaf>(16)
    val racemes = ArrayList<PreparedWisteriaRaceme>(22)
    val twigPaths = ArrayList<Pair<Path, Stroke>>(4)
    val stemColor = if (isDark) Color(0xD9C4B5FD) else Color(0xC77C3AED)

    fun addWisteriaCorner(anchorS: Float, dirSign: Float, scale: Float) {
        val pt = sampleRoundedRectPerimeter(anchorS, w, h, r)
        val stemLen = 13.5f * scale * dp
        val cpX = pt.x + pt.nx * stemLen * 0.88f - pt.tx * stemLen * 0.10f * dirSign
        val cpY = pt.y + pt.ny * stemLen * 0.88f - pt.ty * stemLen * 0.10f * dirSign
        val tipX = pt.x + pt.nx * stemLen * 0.62f + pt.tx * stemLen * 0.85f * dirSign
        val tipY = pt.y + pt.ny * stemLen * 0.62f + pt.ty * stemLen * 0.85f * dirSign
        twigPaths.add(
            Path().apply { moveTo(pt.x, pt.y); quadraticTo(cpX, cpY, tipX, tipY) } to
                Stroke(width = 1.45f * scale * dp, cap = StrokeCap.Round),
        )
        val baseAng = atan2(tipY - pt.y, tipX - pt.x)
        val sPhase = anchorS * LIULI_TAU * 2f

        leaves.add(
            prepareLeaf(
                ox = pt.x + pt.nx * (1.8f * scale * dp),
                oy = pt.y + pt.ny * (1.8f * scale * dp),
                angleRad = baseAng - dirSign * 0.68f,
                lenPx = 10.8f * scale * dp,
                widthPx = 3.0f * scale * dp,
                curve = -0.26f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.WISTERIA,
                swayPhase = sPhase,
                swayAmpDeg = 1.8f,
            ),
        )
        leaves.add(
            prepareLeaf(
                ox = pt.x + (tipX - pt.x) * 0.38f,
                oy = pt.y + (tipY - pt.y) * 0.38f,
                angleRad = baseAng + dirSign * 0.56f,
                lenPx = 9.2f * scale * dp,
                widthPx = 2.6f * scale * dp,
                curve = 0.22f * dirSign,
                isDark = isDark,
                tone = LiuliLeafTone.WISTERIA,
                swayPhase = sPhase + 0.8f,
                swayAmpDeg = 1.8f,
            ),
        )

        val floretSpecs = listOf(
            Triple(0.45f, 2.2f, 2.9f) to if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
            Triple(0.55f, -2.0f, 2.7f) to if (isDark) Color(0xFFC4B5FD) else Color(0xFF8B5CF6),
            Triple(0.72f, 1.8f, 2.4f) to if (isDark) Color(0xFFDDD6FE) else Color(0xFFA78BFA),
            Triple(0.84f, -1.4f, 2.1f) to if (isDark) Color(0xFFE9D5FF) else Color(0xFFC084FC),
            Triple(1.00f, 0.0f, 1.8f) to if (isDark) Color(0xFFFAF5FF) else Color(0xFFDDD6FE),
        )
        for ((spec, midCol) in floretSpecs) {
            val k = spec.first
            val oneMinusK = 1f - k
            val px = oneMinusK * oneMinusK * pt.x + 2f * oneMinusK * k * cpX + k * k * tipX + pt.nx * (spec.second * scale * dp)
            val py = oneMinusK * oneMinusK * pt.y + 2f * oneMinusK * k * cpY + k * k * tipY + pt.ny * (spec.second * scale * dp)
            val rad = spec.third * scale * dp
            val brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.White,
                    0.52f to midCol,
                    1f to if (isDark) Color(0xFF6D28D9) else Color(0xFF5B21B6),
                ),
                center = Offset(px - rad * 0.25f, py - rad * 0.25f),
                radius = rad,
            )
            racemes.add(PreparedWisteriaRaceme(px, py, sPhase, k * 0.85f * scale * dp, rad, brush))
        }
    }

    addWisteriaCorner(0.355f, 1f, 1.0f)
    addWisteriaCorner(0.855f, 1f, 1.0f)
    addWisteriaCorner(0.945f, 1f, 0.85f)
    addWisteriaCorner(0.500f, -1f, 0.85f)

    for ((spec, wid) in listOf(
        Triple(0.06f, 1f, 9.2f) to 2.6f,
        Triple(0.14f, -1f, 7.8f) to 2.3f,
        Triple(0.22f, 1f, 9.0f) to 2.5f,
        Triple(0.29f, -1f, 7.8f) to 2.2f,
        Triple(0.59f, 1f, 9.2f) to 2.6f,
        Triple(0.67f, -1f, 7.8f) to 2.3f,
        Triple(0.75f, 1f, 9.0f) to 2.5f,
        Triple(0.81f, -1f, 7.8f) to 2.2f,
    )) {
        val (s, side, len) = spec
        val pt = sampleRoundedRectPerimeter(s, w, h, r)
        val ang = atan2(pt.ty + pt.ny * (0.50f * side), pt.tx + pt.nx * (0.50f * side))
        leaves.add(
            prepareLeaf(
                ox = pt.x,
                oy = pt.y,
                angleRad = ang,
                lenPx = len * dp,
                widthPx = wid * dp,
                curve = -0.24f * side,
                isDark = isDark,
                tone = LiuliLeafTone.WISTERIA,
                swayPhase = s * LIULI_TAU * 3f,
                swayAmpDeg = 2.0f,
            ),
        )
    }

    val pearlAccents = listOf(0.18f, 0.71f).flatMap { rs ->
        val pt = sampleRoundedRectPerimeter(rs, w, h, r)
        val c1 = Offset(pt.x + pt.nx * (3.0f * dp), pt.y + pt.ny * (3.0f * dp))
        val c2 = Offset(c1.x + pt.tx * (2.5f * dp), c1.y + pt.ty * (2.5f * dp))
        listOf(
            Triple(c1, 2.1f * dp, if (isDark) Color(0xFFE9D5FF) else Color(0xFF8B5CF6)),
            Triple(c2, 1.4f * dp, if (isDark) Color(0xFFC4B5FD) else Color(0xFFA78BFA)),
        )
    }

    val leafRimColor = if (isDark) Color(0x6BFFFFFF) else Color(0xB8FFFFFF)
    val leafVeinColor = if (isDark) Color(0x8CFFF8EB) else Color(0xC7FFFFFF)
    val leafRimStroke = Stroke(width = 0.65f * dp)
    val leafVeinStroke = Stroke(width = 0.60f * dp, cap = StrokeCap.Round)
    val floretRimColor = if (isDark) Color(0x73FFFFFF) else Color(0xBFFFFFFF)
    val floretRimStroke = Stroke(width = 0.55f * dp)

    onDrawWithContent {
        drawContent()
        val raw = phaseState?.value ?: 0.35f
        val phase = fractPositive(raw + phaseOffset)
        val tRad = phase * LIULI_TAU

        drawPath(path = auraPath, color = auraColor, style = auraStroke)
        drawPath(path = vineRing.primaryPath, brush = stemBrush, style = primaryStroke)
        drawPath(path = vineRing.secondaryPath, color = secondaryColor, style = secondaryStroke)
        for (i in twigPaths.indices) {
            val p = twigPaths[i]
            drawPath(path = p.first, color = stemColor, style = p.second)
        }

        drawPreparedLeaves(leaves, tRad, leafRimColor, leafVeinColor, leafRimStroke, leafVeinStroke)

        for (i in racemes.indices) {
            val fl = racemes[i]
            val swayX = sin(tRad + fl.swayPhase) * fl.kWeight
            withTransform({ translate(left = swayX, top = 0f) }) {
                drawCircle(brush = fl.brush, radius = fl.radius, center = Offset(fl.cx, fl.cy))
                drawCircle(color = floretRimColor, radius = fl.radius, center = Offset(fl.cx, fl.cy), style = floretRimStroke)
            }
        }
        for (i in pearlAccents.indices) {
            val p = pearlAccents[i]
            drawCircle(color = p.third, radius = p.second, center = p.first)
        }
    }
}

internal fun auroraRimCycleDurationMs(tier: UrgencyTier?): Int = when (tier) {
    UrgencyTier.OVERDUE -> 7200
    UrgencyTier.CRITICAL -> 8000
    UrgencyTier.SOON -> 9200
    UrgencyTier.UPCOMING -> 10400
    UrgencyTier.UNSCHEDULED, null -> 11600
}

internal fun auroraRimPhaseOffset(taskId: Long): Float {
    val positive = if (taskId == Long.MIN_VALUE) 0L else kotlin.math.abs(taskId)
    return ((positive * 0.618034f) % 1f)
}

@Composable
private fun rememberLoopPhaseState(
    enabled: Boolean,
    durationMs: Int,
    label: String,
): State<Float>? {
    if (!enabled) return null
    val infinite = rememberInfiniteTransition(label = label)
    return infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "${label}_phase",
    )
}

@Composable
private fun rememberGlowPhaseState(
    enabled: Boolean,
    tier: UrgencyTier?,
): State<Float>? {
    if (!enabled || (tier != UrgencyTier.OVERDUE && tier != UrgencyTier.CRITICAL && tier != UrgencyTier.SOON)) {
        return null
    }
    val durationMs = when (tier) {
        UrgencyTier.OVERDUE -> 1900
        UrgencyTier.CRITICAL -> 2700
        else -> 4200
    }
    val infinite = rememberInfiniteTransition(label = "card_glow_${tier.name}")
    return infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_phase",
    )
}

@Composable
private fun rememberAuroraRimPhaseState(
    enabled: Boolean,
    tier: UrgencyTier?,
): State<Float>? {
    if (!enabled) return null
    val durationMs = auroraRimCycleDurationMs(tier)
    val infinite = rememberInfiniteTransition(label = "aurora_rim_${tier?.name ?: "DEFAULT"}")
    return infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aurora_rim_phase",
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    opaqueFrost: Boolean = false,
    accentBorder: Brush? = null,
    urgencyTier: UrgencyTier? = null,
    timeBucket: TaskTimeBucket? = null,
    enableDynamicGlow: Boolean = false,
    auroraRimFlow: Boolean = false,
    auroraRimPhaseOffset: Float = 0f,
    tintColors: List<Color>? = null,
    onClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalASentenceColors.current
    val motionEnabled = rememberMotionEnabled()
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val resolvedGradient = tintColors
        ?: timeBucket?.let { bucketGradientColors(it, colors) }
        ?: urgencyTier?.let { urgencyGradientColors(it, colors) }

    val isUnder1dBucket = timeBucket == TaskTimeBucket.UNDER_1_DAY
    val isWithin3dBucket = timeBucket == TaskTimeBucket.WITHIN_3_DAYS
    val isWithin1wBucket = timeBucket == TaskTimeBucket.WITHIN_1_WEEK
    val isWithin2wBucket = timeBucket == TaskTimeBucket.WITHIN_2_WEEKS
    val isCalmBucket = timeBucket != null &&
        timeBucket != TaskTimeBucket.OVERDUE &&
        !isUnder1dBucket &&
        !isWithin3dBucket &&
        !isWithin1wBucket &&
        !isWithin2wBucket

    val activeUnder1dFx = isUnder1dBucket && auroraRimFlow && accentBorder == null && resolvedGradient != null
    val activeWithin3dFx = isWithin3dBucket && auroraRimFlow && accentBorder == null && resolvedGradient != null
    val activeWithin1wFx = isWithin1wBucket && auroraRimFlow && accentBorder == null && resolvedGradient != null
    val activeWithin2wFx = isWithin2wBucket && auroraRimFlow && accentBorder == null && resolvedGradient != null
    val activeBotanicalFx = activeUnder1dFx || activeWithin3dFx || activeWithin1wFx || activeWithin2wFx
    val activeAuroraRim = !isCalmBucket &&
        !activeBotanicalFx &&
        auroraRimFlow &&
        accentBorder == null &&
        resolvedGradient != null

    // Held as State<Float> without delegating via `by`, so Composition never subscribes at 60-120Hz.
    val glowPhaseState = rememberGlowPhaseState(
        enabled = enableDynamicGlow && motionEnabled && !isCalmBucket && !activeBotanicalFx,
        tier = if (isWithin3dBucket) UrgencyTier.SOON else urgencyTier,
    )
    val rimPhaseState = rememberAuroraRimPhaseState(
        enabled = activeAuroraRim && motionEnabled,
        tier = urgencyTier,
    )
    val under1dPhaseState = rememberLoopPhaseState(
        enabled = activeUnder1dFx && motionEnabled,
        durationMs = 8800,
        label = "under1d_liuli",
    )
    val within3dPhaseState = rememberLoopPhaseState(
        enabled = activeWithin3dFx && motionEnabled,
        durationMs = 12500,
        label = "within3d_liuli",
    )
    val within1wPhaseState = rememberLoopPhaseState(
        enabled = activeWithin1wFx && motionEnabled,
        durationMs = 14500,
        label = "within1w_liuli",
    )
    val within2wPhaseState = rememberLoopPhaseState(
        enabled = activeWithin2wFx && motionEnabled,
        durationMs = 18500,
        label = "within2w_liuli",
    )

    val rimShader = remember(activeAuroraRim) {
        if (activeAuroraRim) RuntimeShader(AURORA_RIM_AGSL) else null
    }
    val rimBrush = remember(rimShader) { rimShader?.let(::ShaderBrush) }

    val under1dInteriorShader = remember(activeUnder1dFx) {
        if (activeUnder1dFx) RuntimeShader(UNDER1D_LIULI_MIST_AGSL) else null
    }
    val under1dInteriorBrush = remember(under1dInteriorShader) { under1dInteriorShader?.let(::ShaderBrush) }

    val within3dInteriorShader = remember(activeWithin3dFx) {
        if (activeWithin3dFx) RuntimeShader(WITHIN3D_LIULI_MIST_AGSL) else null
    }
    val within3dInteriorBrush = remember(within3dInteriorShader) { within3dInteriorShader?.let(::ShaderBrush) }

    val within1wInteriorShader = remember(activeWithin1wFx) {
        if (activeWithin1wFx) RuntimeShader(WITHIN1W_LIULI_MIST_AGSL) else null
    }
    val within1wInteriorBrush = remember(within1wInteriorShader) { within1wInteriorShader?.let(::ShaderBrush) }

    val within2wInteriorShader = remember(activeWithin2wFx) {
        if (activeWithin2wFx) RuntimeShader(WITHIN2W_LIULI_MIST_AGSL) else null
    }
    val within2wInteriorBrush = remember(within2wInteriorShader) { within2wInteriorShader?.let(::ShaderBrush) }

    val isDarkFlag = if (colors.isDark) 1f else 0f
    if (resolvedGradient != null && rimShader != null) {
        val c0 = resolvedGradient[0]
        val c1 = resolvedGradient.getOrElse(1) { c0 }
        val c2 = resolvedGradient.getOrElse(2) { c1 }
        remember(rimShader, c0, c1, c2, isDarkFlag) {
            rimShader.setFloatUniform("uIsDark", isDarkFlag)
            rimShader.setFloatUniform("uColorA", c0.red, c0.green, c0.blue, c0.alpha)
            rimShader.setFloatUniform("uColorB", c1.red, c1.green, c1.blue, c1.alpha)
            rimShader.setFloatUniform("uColorC", c2.red, c2.green, c2.blue, c2.alpha)
            true
        }
    }
    val cardSeedFactor = fractPositive(auroraRimPhaseOffset * 7.91f + 0.13f)
    val varX = floor(auroraRimPhaseOffset * 4f) + cardSeedFactor * 1.15f
    val varY = fractPositive(auroraRimPhaseOffset * 3.73f) * 1.35f
    val varDir = if (fractPositive(auroraRimPhaseOffset * 11.17f) >= 0.5f) 1f else -1f
    val varSeedDelta = cardSeedFactor * 19.7f

    for (interiorShader in listOfNotNull(
        under1dInteriorShader,
        within3dInteriorShader,
        within1wInteriorShader,
        within2wInteriorShader,
    )) {
        remember(interiorShader, isDarkFlag, varX, varY, varDir, varSeedDelta) {
            interiorShader.setFloatUniform("uIsDark", isDarkFlag)
            interiorShader.setFloatUniform("uCardVariance", varX, varY, varDir, varSeedDelta)
            true
        }
    }

    val interactionSource = if (onClick != null || onDoubleClick != null) remember { MutableInteractionSource() } else null
    val shadowElevation = when {
        colors.isDark -> 0.dp
        elevated -> 8.dp
        isUnder1dBucket -> 6.dp
        else -> 3.dp
    }

    val cardModifier = modifier
        .let {
            if (interactionSource != null) it.pressSpringScale(interactionSource) else it
        }
        .let {
            if (shadowElevation > 0.dp) {
                it.shadow(
                    elevation = shadowElevation,
                    shape = shape,
                    clip = false,
                    ambientColor = (resolvedGradient?.firstOrNull() ?: Color(0xFF0F172A)).copy(alpha = if (isUnder1dBucket) 0.24f else 0.14f),
                    spotColor = (resolvedGradient?.lastOrNull() ?: Color(0xFF0F172A)).copy(alpha = if (isUnder1dBucket) 0.28f else 0.18f),
                )
            } else {
                it
            }
        }
        .let { base ->
            when {
                activeUnder1dFx -> {
                    base.liuliUnder1dBotanicalBorder(
                        cornerRadius = cornerRadius,
                        isDark = colors.isDark,
                        phaseState = under1dPhaseState,
                        phaseOffset = auroraRimPhaseOffset,
                    )
                }
                activeWithin3dFx -> {
                    base.liuliWithin3dBotanicalBorder(
                        cornerRadius = cornerRadius,
                        isDark = colors.isDark,
                        phaseState = within3dPhaseState,
                        phaseOffset = auroraRimPhaseOffset,
                    )
                }
                activeWithin1wFx -> {
                    base.liuliWithin1wBotanicalBorder(
                        cornerRadius = cornerRadius,
                        isDark = colors.isDark,
                        phaseState = within1wPhaseState,
                        phaseOffset = auroraRimPhaseOffset,
                    )
                }
                activeWithin2wFx -> {
                    base.liuliWithin2wBotanicalBorder(
                        cornerRadius = cornerRadius,
                        isDark = colors.isDark,
                        phaseState = within2wPhaseState,
                        phaseOffset = auroraRimPhaseOffset,
                    )
                }
                rimShader != null && rimBrush != null -> {
                    base.drawWithCache {
                        val haloSigmaPx = 2.1.dp.toPx().coerceAtLeast(1f)
                        val rimSigmaPx = 0.92.dp.toPx().coerceAtLeast(0.6f)
                        val specSigmaPx = 0.42.dp.toPx().coerceAtLeast(0.35f)
                        val maxDistPx = 4.8.dp.toPx()
                        val padPx = maxDistPx
                        val drawTopLeft = Offset(-padPx, -padPx)
                        val drawSize = Size(size.width + padPx * 2f, size.height + padPx * 2f)

                        rimShader.setFloatUniform("uSize", size.width, size.height)
                        rimShader.setFloatUniform("uRadius", cornerRadius.toPx())
                        rimShader.setFloatUniform("uSpan", 0.30f)
                        rimShader.setFloatUniform("uHaloSigma", haloSigmaPx)
                        rimShader.setFloatUniform("uRimSigma", rimSigmaPx)
                        rimShader.setFloatUniform("uSpecSigma", specSigmaPx)
                        rimShader.setFloatUniform("uMaxDist", maxDistPx)

                        onDrawWithContent {
                            drawContent()
                            val raw = rimPhaseState?.value ?: 0f
                            val wrapped = ((raw + auroraRimPhaseOffset) % 1f + 1f) % 1f
                            rimShader.setFloatUniform("uPhase", wrapped)
                            drawRect(
                                brush = rimBrush,
                                topLeft = drawTopLeft,
                                size = drawSize,
                            )
                        }
                    }
                }
                else -> base
            }
        }
        .clip(shape)
        .drawWithCache {
            val useFullMistSurface = !opaqueFrost &&
                ((under1dInteriorShader != null && under1dInteriorBrush != null) ||
                    (within3dInteriorShader != null && within3dInteriorBrush != null) ||
                    (within1wInteriorShader != null && within1wInteriorBrush != null) ||
                    (within2wInteriorShader != null && within2wInteriorBrush != null))
            val surfaceColors = when {
                opaqueFrost && colors.isDark -> listOf(Color(0xEE081024), Color(0xEC101937), Color(0xEE1B1339))
                opaqueFrost -> listOf(Color(0xF6ECF4FF), Color(0xF5F7ECF7), Color(0xF6E6ECFE))
                elevated -> listOf(colors.glassSurfaceElevated, colors.glassSurface)
                else -> listOf(colors.glassSurface, colors.glassSurface.copy(alpha = colors.glassSurface.alpha * 0.88f))
            }
            val surfaceBrush = Brush.linearGradient(colors = surfaceColors)
            val frostAuroraSpotA = if (opaqueFrost) {
                Brush.radialGradient(
                    colors = listOf(
                        colors.auroraA.copy(alpha = if (colors.isDark) 0.16f else 0.18f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.12f, size.height * 0.10f),
                    radius = maxOf(size.width, size.height) * 0.78f,
                )
            } else {
                null
            }
            val frostAuroraSpotB = if (opaqueFrost) {
                Brush.radialGradient(
                    colors = listOf(
                        colors.auroraB.copy(alpha = if (colors.isDark) 0.14f else 0.14f),
                        colors.auroraD.copy(alpha = if (colors.isDark) 0.08f else 0.09f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.88f),
                    radius = maxOf(size.width, size.height) * 0.75f,
                )
            } else {
                null
            }
            val frostSpecularSheen = if (opaqueFrost) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (colors.isDark) 0.10f else 0.42f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = (size.height * 0.24f).coerceAtLeast(18f),
                )
            } else {
                null
            }

            under1dInteriorShader?.setFloatUniform("uSize", size.width, size.height)
            within3dInteriorShader?.setFloatUniform("uSize", size.width, size.height)
            within1wInteriorShader?.setFloatUniform("uSize", size.width, size.height)
            within2wInteriorShader?.setFloatUniform("uSize", size.width, size.height)

            val tintBrushA = resolvedGradient?.let {
                Brush.linearGradient(
                    colors = it.map { c -> c.copy(alpha = 1f) },
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            }
            val tintBrushB = if (resolvedGradient != null && resolvedGradient.size >= 3) {
                Brush.linearGradient(
                    colors = listOf(
                        resolvedGradient[1].copy(alpha = 1f),
                        resolvedGradient[2].copy(alpha = 1f),
                        resolvedGradient[0].copy(alpha = 1f),
                    ),
                    start = Offset(size.width * 0.25f, 0f),
                    end = Offset(size.width * 0.85f, size.height),
                )
            } else {
                null
            }

            val strokeDp = when {
                urgencyTier == UrgencyTier.OVERDUE -> 1.4.dp
                urgencyTier == UrgencyTier.CRITICAL -> 1.25.dp
                else -> 1.dp
            }
            val strokePx = strokeDp.toPx()
            val halfStroke = strokePx * 0.5f
            val borderCornerRadius = (cornerRadius.toPx() - halfStroke).coerceAtLeast(0f)
            val borderCorner = CornerRadius(borderCornerRadius, borderCornerRadius)
            val borderStroke = Stroke(width = strokePx)
            val borderTopLeft = Offset(halfStroke, halfStroke)
            val borderSize = Size(
                width = (size.width - strokePx).coerceAtLeast(0f),
                height = (size.height - strokePx).coerceAtLeast(0f),
            )

            val borderBrushA = when {
                accentBorder != null -> accentBorder
                resolvedGradient != null -> Brush.linearGradient(
                    colors = listOf(resolvedGradient.first(), resolvedGradient.last().copy(alpha = 0.72f)),
                )
                else -> Brush.linearGradient(colors = listOf(colors.glassBorderStart, colors.glassBorderEnd))
            }
            val borderBrushB = if (accentBorder == null && resolvedGradient != null && resolvedGradient.size >= 3) {
                Brush.linearGradient(
                    colors = listOf(
                        resolvedGradient[1],
                        resolvedGradient[2].copy(alpha = 0.85f),
                        resolvedGradient[0].copy(alpha = 0.75f),
                    ),
                )
            } else {
                null
            }

            onDrawWithContent {
                val phase = glowPhaseState?.value ?: 0.45f
                if (!useFullMistSurface) {
                    drawRect(brush = surfaceBrush)
                    frostAuroraSpotA?.let { drawRect(brush = it) }
                    frostAuroraSpotB?.let { drawRect(brush = it) }
                    if (tintBrushA != null) {
                        val baseTintAlpha = when {
                            isCalmBucket -> if (colors.isDark) 0.05f else 0.035f
                            urgencyTier == UrgencyTier.OVERDUE -> if (colors.isDark) 0.22f + phase * 0.14f else 0.12f + phase * 0.08f
                            urgencyTier == UrgencyTier.CRITICAL -> if (colors.isDark) 0.16f + phase * 0.09f else 0.10f + phase * 0.06f
                            urgencyTier == UrgencyTier.SOON -> if (colors.isDark) 0.11f + phase * 0.05f else 0.07f + phase * 0.04f
                            urgencyTier == UrgencyTier.UPCOMING -> if (colors.isDark) 0.07f else 0.04f
                            urgencyTier == UrgencyTier.UNSCHEDULED -> if (colors.isDark) 0.05f else 0.03f
                            else -> if (colors.isDark) 0.12f else 0.07f
                        }
                        if (tintBrushB != null && glowPhaseState != null) {
                            drawRect(brush = tintBrushA, alpha = baseTintAlpha * (1f - phase * 0.55f))
                            drawRect(brush = tintBrushB, alpha = baseTintAlpha * (phase * 0.75f))
                        } else {
                            drawRect(brush = tintBrushA, alpha = baseTintAlpha)
                        }
                    }
                    frostSpecularSheen?.let { drawRect(brush = it) }
                }

                if (under1dInteriorShader != null && under1dInteriorBrush != null) {
                    val raw = under1dPhaseState?.value ?: 0.18f
                    val wrapped = ((raw + auroraRimPhaseOffset) % 1f + 1f) % 1f
                    under1dInteriorShader.setFloatUniform("uPhase", wrapped)
                    drawRect(brush = under1dInteriorBrush)
                } else if (within3dInteriorShader != null && within3dInteriorBrush != null) {
                    val raw = within3dPhaseState?.value ?: 0.25f
                    val wrapped = ((raw + auroraRimPhaseOffset) % 1f + 1f) % 1f
                    within3dInteriorShader.setFloatUniform("uPhase", wrapped)
                    drawRect(brush = within3dInteriorBrush)
                } else if (within1wInteriorShader != null && within1wInteriorBrush != null) {
                    val raw = within1wPhaseState?.value ?: 0.30f
                    val wrapped = ((raw + auroraRimPhaseOffset) % 1f + 1f) % 1f
                    within1wInteriorShader.setFloatUniform("uPhase", wrapped)
                    drawRect(brush = within1wInteriorBrush)
                } else if (within2wInteriorShader != null && within2wInteriorBrush != null) {
                    val raw = within2wPhaseState?.value ?: 0.35f
                    val wrapped = ((raw + auroraRimPhaseOffset) % 1f + 1f) % 1f
                    within2wInteriorShader.setFloatUniform("uPhase", wrapped)
                    drawRect(brush = within2wInteriorBrush)
                }

                drawContent()

                if (!activeBotanicalFx) {
                    val borderAlpha = when {
                        accentBorder != null -> 1f
                        resolvedGradient == null -> 1f
                        activeAuroraRim -> if (colors.isDark) 0.34f else 0.42f
                        isCalmBucket -> if (colors.isDark) 0.30f else 0.34f
                        urgencyTier == UrgencyTier.OVERDUE -> 0.72f + phase * 0.26f
                        urgencyTier == UrgencyTier.CRITICAL -> 0.58f + phase * 0.24f
                        urgencyTier == UrgencyTier.SOON -> 0.42f + phase * 0.18f
                        else -> 0.30f
                    }
                    if (borderBrushB != null && glowPhaseState != null) {
                        drawRoundRect(
                            brush = borderBrushA,
                            topLeft = borderTopLeft,
                            size = borderSize,
                            cornerRadius = borderCorner,
                            style = borderStroke,
                            alpha = borderAlpha * (1f - phase * 0.65f),
                        )
                        drawRoundRect(
                            brush = borderBrushB,
                            topLeft = borderTopLeft,
                            size = borderSize,
                            cornerRadius = borderCorner,
                            style = borderStroke,
                            alpha = borderAlpha * (phase * 0.85f),
                        )
                    } else {
                        drawRoundRect(
                            brush = borderBrushA,
                            topLeft = borderTopLeft,
                            size = borderSize,
                            cornerRadius = borderCorner,
                            style = borderStroke,
                            alpha = borderAlpha,
                        )
                    }
                }
            }
        }
        .let { base ->
            if (onClick != null && interactionSource != null) {
                base.instantTapDoubleTap(
                    interactionSource = interactionSource,
                    onClick = onClick,
                    onDoubleClick = onDoubleClick,
                )
            } else {
                base
            }
        }

    Box(modifier = cardModifier, content = content)
}

@Composable
fun GradientPillButton(
    text: String,
    gradient: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    val shape = remember { RoundedCornerShape(999.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.pressSpringScale(interactionSource, pressedScale = 0.95f),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier
                .background(brush = gradient, shape = shape)
                .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Shared dynamic frosted glass option pill with multi-color gradient border & spring press feedback.
 */
@Composable
fun GlassOptionPill(
    text: String,
    selected: Boolean,
    gradientColors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalASentenceColors.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val primary = gradientColors.firstOrNull() ?: colors.accentPrimary
    Box(
        modifier = modifier
            .pressSpringScale(interaction, pressedScale = 0.94f)
            .clip(shape)
            .background(
                if (selected) {
                    Brush.linearGradient(
                        gradientColors.map { it.copy(alpha = if (colors.isDark) 0.24f else 0.15f) },
                    )
                } else {
                    Brush.linearGradient(
                        listOf(colors.glassSurface.copy(alpha = 0.72f), colors.glassSurface.copy(alpha = 0.58f)),
                    )
                },
            )
            .border(
                BorderStroke(
                    width = 1.dp,
                    brush = if (selected) {
                        Brush.linearGradient(gradientColors.map { it.copy(alpha = 0.85f) })
                    } else {
                        Brush.linearGradient(listOf(colors.glassBorderEnd, colors.glassBorderEnd))
                    },
                ),
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) primary else colors.textSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
