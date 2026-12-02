package com.asentence.todo.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.core.graphics.createBitmap
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.ui.components.LIULI_RAD_TO_DEG
import com.asentence.todo.ui.components.LIULI_TAU
import com.asentence.todo.ui.components.VINE_RING_STEPS
import com.asentence.todo.ui.components.fractPositive
import com.asentence.todo.ui.components.sampleRoundedRectPerimeter
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders 1:1 full botanical borders matching [com.asentence.todo.ui.components.GlassCard] into an
 * offscreen widget card bitmap with reserved outer margins so protruding branches, buds, ginkgo fans,
 * bellflowers, and wisteria racemes render cleanly without clipping.
 */
internal object WidgetBotanicalFrameRenderer {

    private enum class LeafTone { JADE, ROSE, GOLD, BAMBOO, WISTERIA }

    private class VineRingNative(
        val ringX: FloatArray,
        val ringY: FloatArray,
        val ringNx: FloatArray,
        val ringNy: FloatArray,
        val primaryPath: Path,
        val secondaryPath: Path,
    )

    fun supportsBotanicalFrame(bucket: TaskTimeBucket): Boolean = when (bucket) {
        TaskTimeBucket.UNDER_1_DAY,
        TaskTimeBucket.WITHIN_3_DAYS,
        TaskTimeBucket.WITHIN_1_WEEK,
        TaskTimeBucket.WITHIN_2_WEEKS,
        -> true
        else -> false
    }

    fun renderCardFrame(
        bucket: TaskTimeBucket,
        slotWidthDp: Float,
        slotHeightDp: Float,
        padXDp: Float,
        padYDp: Float,
        cornerRadiusDp: Float,
        branchScale: Float,
        renderDensity: Float,
        isDark: Boolean,
    ): Bitmap {
        val pxW = (slotWidthDp * renderDensity).roundToInt().coerceAtLeast(32)
        val pxH = (slotHeightDp * renderDensity).roundToInt().coerceAtLeast(32)
        val bitmap = createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val ox = padXDp * renderDensity
        val oy = padYDp * renderDensity
        val w = (slotWidthDp - padXDp * 2f).coerceAtLeast(24f) * renderDensity
        val h = (slotHeightDp - padYDp * 2f).coerceAtLeast(20f) * renderDensity
        val r = (cornerRadiusDp * renderDensity).coerceAtMost(minOf(w, h) * 0.5f)
        val dp = renderDensity * branchScale

        // 1. Draw translucent frosted glass interior box within narrowed bounds (no coarse box border)
        drawGlassInterior(canvas, ox, oy, w, h, r, renderDensity, bucket, isDark)

        // 2. Translate to card box origin and draw exact 1:1 GlassCards.kt botanical border
        canvas.save()
        canvas.translate(ox, oy)
        when (bucket) {
            TaskTimeBucket.UNDER_1_DAY -> drawUnder1dBotanical(canvas, w, h, r, dp, isDark)
            TaskTimeBucket.WITHIN_3_DAYS -> drawWithin3dBotanical(canvas, w, h, r, dp, isDark)
            TaskTimeBucket.WITHIN_1_WEEK -> drawWithin1wBotanical(canvas, w, h, r, dp, isDark)
            TaskTimeBucket.WITHIN_2_WEEKS -> drawWithin2wBotanical(canvas, w, h, r, dp, isDark)
            else -> Unit
        }
        canvas.restore()
        return bitmap
    }

    private fun drawGlassInterior(
        canvas: Canvas,
        ox: Float,
        oy: Float,
        w: Float,
        h: Float,
        r: Float,
        density: Float,
        bucket: TaskTimeBucket,
        isDark: Boolean,
    ) {
        val rect = RectF(ox, oy, ox + w, oy + h)
        val bgColors = when (bucket) {
            TaskTimeBucket.UNDER_1_DAY -> if (isDark) {
                intArrayOf(0xEB221226.toInt(), 0xE618162A.toInt())
            } else {
                intArrayOf(0xF6FFF4F6.toInt(), 0xF2FFFAF0.toInt())
            }
            TaskTimeBucket.WITHIN_3_DAYS -> if (isDark) {
                intArrayOf(0xEB101C32.toInt(), 0xE6201A16.toInt())
            } else {
                intArrayOf(0xF6FFFBEB.toInt(), 0xF2F0F9FF.toInt())
            }
            TaskTimeBucket.WITHIN_1_WEEK -> if (isDark) {
                intArrayOf(0xE80E202E.toInt(), 0xE610242A.toInt())
            } else {
                intArrayOf(0xF5F0FDFA.toInt(), 0xF2EFF6FF.toInt())
            }
            TaskTimeBucket.WITHIN_2_WEEKS -> if (isDark) {
                intArrayOf(0xE8181430.toInt(), 0xE6101C32.toInt())
            } else {
                intArrayOf(0xF5F5F3FF.toInt(), 0xF2F0F9FF.toInt())
            }
            else -> if (isDark) {
                intArrayOf(0xE610182E.toInt(), 0xE610182E.toInt())
            } else {
                intArrayOf(0xF2FFFFFF.toInt(), 0xF2FFFFFF.toInt())
            }
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(ox, oy, ox + w, oy + h, bgColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // Subtle inner top-edge glass specular sheen
        val inset = 0.8f * density
        val innerRect = RectF(ox + inset, oy + inset, ox + w - inset, oy + h - inset)
        val innerR = (r - inset).coerceAtLeast(0f)
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.9f * density
            shader = LinearGradient(
                ox,
                oy,
                ox,
                oy + h,
                intArrayOf(
                    if (isDark) 0x38FFFFFF else 0xCCFFFFFF.toInt(),
                    if (isDark) 0x08FFFFFF else 0x33FFFFFF,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(innerRect, innerR, innerR, sheenPaint)
    }

    private fun buildVineRingNative(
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
    ): VineRingNative {
        val ringX = FloatArray(VINE_RING_STEPS + 1)
        val ringY = FloatArray(VINE_RING_STEPS + 1)
        val ringNx = FloatArray(VINE_RING_STEPS + 1)
        val ringNy = FloatArray(VINE_RING_STEPS + 1)
        val primary = Path()
        val secondary = Path()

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
                primary.moveTo(px1, py1)
                secondary.moveTo(px2, py2)
            } else {
                primary.lineTo(px1, py1)
                secondary.lineTo(px2, py2)
            }
        }
        primary.close()
        secondary.close()

        for (i in 0..VINE_RING_STEPS) {
            val prev = (i - 1 + VINE_RING_STEPS) % VINE_RING_STEPS
            val next = (i + 1) % VINE_RING_STEPS
            val dx = ringX[next] - ringX[prev]
            val dy = ringY[next] - ringY[prev]
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            ringNx[i] = dy / len
            ringNy[i] = -dx / len
        }
        return VineRingNative(ringX, ringY, ringNx, ringNy, primary, secondary)
    }

    private fun drawAura(canvas: Canvas, w: Float, h: Float, r: Float, strokePx: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            this.color = color
        }
        canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, paint)
    }

    private fun drawVinePaths(
        canvas: Canvas,
        ring: VineRingNative,
        w: Float,
        h: Float,
        primaryColors: IntArray,
        primaryStrokePx: Float,
        secondaryColor: Int,
        secondaryStrokePx: Float,
    ) {
        val pPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = primaryStrokePx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = LinearGradient(0f, 0f, w, h, primaryColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawPath(ring.primaryPath, pPaint)

        val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = secondaryStrokePx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = secondaryColor
        }
        canvas.drawPath(ring.secondaryPath, sPaint)
    }

    private fun drawHeadlessTrailNative(
        canvas: Canvas,
        ring: VineRingNative,
        cx: Float,
        cy: Float,
        headFrac: Float,
        trailSpan: Float,
        coreHalfW: Float,
        haloHalfW: Float,
        haloColors: IntArray,
        coreColors: IntArray,
    ) {
        val steps = 48
        val px = FloatArray(steps + 1)
        val py = FloatArray(steps + 1)
        val nx = FloatArray(steps + 1)
        val ny = FloatArray(steps + 1)
        val stopKeys = floatArrayOf(0f, 0.22f, 0.48f, 0.72f, 0.90f, 0.985f, 1.0f)
        val stopPos = FloatArray(7)

        val tail = headFrac - trailSpan
        for (i in 0..steps) {
            val s = fractPositive(tail + (i.toFloat() / steps) * trailSpan) * VINE_RING_STEPS
            val idx0 = floor(s).toInt().coerceIn(0, VINE_RING_STEPS - 1)
            val frac = s - idx0
            val idx1 = idx0 + 1
            px[i] = ring.ringX[idx0] + (ring.ringX[idx1] - ring.ringX[idx0]) * frac
            py[i] = ring.ringY[idx0] + (ring.ringY[idx1] - ring.ringY[idx0]) * frac
            val rx = ring.ringNx[idx0] + (ring.ringNx[idx1] - ring.ringNx[idx0]) * frac
            val ry = ring.ringNy[idx0] + (ring.ringNy[idx1] - ring.ringNy[idx0]) * frac
            val l = hypot(rx, ry).coerceAtLeast(0.001f)
            nx[i] = rx / l
            ny[i] = ry / l
        }

        val startAngleRad = atan2(py[0] - cy, px[0] - cx)
        val startAngleDeg = startAngleRad * LIULI_RAD_TO_DEG
        var prevAngle = startAngleRad
        for (j in stopKeys.indices) {
            val idx = (stopKeys[j] * steps).roundToInt().coerceIn(0, steps)
            var a = atan2(py[idx] - cy, px[idx] - cx)
            while (a < prevAngle) a += LIULI_TAU
            prevAngle = a
            val rawPos = ((a - startAngleRad) / LIULI_TAU).coerceIn(0f, 0.9995f)
            stopPos[j] = if (j > 0) max(rawPos, stopPos[j - 1] + 0.0004f).coerceAtMost(0.9999f) else rawPos
        }

        fun traceRibbon(halfW: Float): Path = Path().apply {
            for (i in 0..steps) {
                val f = i.toFloat() / steps
                val wMul = when {
                    f < 0.25f -> 0.25f + (f / 0.25f) * 0.75f
                    f > 0.965f -> 0.58f + ((1f - f) / 0.035f) * 0.42f
                    else -> 1.0f
                }
                val hw = halfW * wMul
                val ox = px[i] + nx[i] * hw
                val oy = py[i] + ny[i] * hw
                if (i == 0) moveTo(ox, oy) else lineTo(ox, oy)
            }
            for (i in steps downTo 0) {
                val f = i.toFloat() / steps
                val wMul = when {
                    f < 0.25f -> 0.25f + (f / 0.25f) * 0.75f
                    f > 0.965f -> 0.58f + ((1f - f) / 0.035f) * 0.42f
                    else -> 1.0f
                }
                val hw = halfW * wMul
                lineTo(px[i] - nx[i] * hw, py[i] - ny[i] * hw)
            }
            close()
        }

        val matrix = Matrix().apply { setRotate(startAngleDeg, cx, cy) }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = SweepGradient(cx, cy, haloColors, stopPos).apply { setLocalMatrix(matrix) }
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = SweepGradient(cx, cy, coreColors, stopPos).apply { setLocalMatrix(matrix) }
        }
        canvas.drawPath(traceRibbon(haloHalfW), haloPaint)
        canvas.drawPath(traceRibbon(coreHalfW), corePaint)
    }

    private fun drawLeaf(
        canvas: Canvas,
        ox: Float,
        oy: Float,
        angleRad: Float,
        lenPx: Float,
        widthPx: Float,
        curve: Float,
        isDark: Boolean,
        tone: LeafTone,
        rimColor: Int,
        veinColor: Int,
        rimStrokePx: Float,
        veinStrokePx: Float,
        swayDeg: Float,
    ) {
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
            quadTo(lenPx * 0.42f, tipY * 0.38f, lenPx * 0.78f, tipY * 0.78f)
        }
        val stops = when (tone) {
            LeafTone.ROSE -> if (isDark) intArrayOf(0xE02DD4BF.toInt(), 0xE6FB7185.toInt(), 0xF0FDE047.toInt())
            else intArrayOf(0xDB0D9488.toInt(), 0xE0E11D48.toInt(), 0xEBF59E0B.toInt())
            LeafTone.GOLD -> if (isDark) intArrayOf(0xE034D399.toInt(), 0xE6FBBF24.toInt(), 0xF0FEF08A.toInt())
            else intArrayOf(0xDB059669.toInt(), 0xE0D97706.toInt(), 0xEBFB923C.toInt())
            LeafTone.JADE -> if (isDark) intArrayOf(0xDB14B8A6.toInt(), 0xE05EEAD4.toInt(), 0xE6FBBF24.toInt())
            else intArrayOf(0xDB0F766E.toInt(), 0xDB10B981.toInt(), 0xE6D97706.toInt())
            LeafTone.BAMBOO -> if (isDark) intArrayOf(0xDB0D9488.toInt(), 0xE038BDF8.toInt(), 0xEC99F6E4.toInt())
            else intArrayOf(0xDB0F766E.toInt(), 0xE00284C7.toInt(), 0xEC2DD4BF.toInt())
            LeafTone.WISTERIA -> if (isDark) intArrayOf(0xD9818CF8.toInt(), 0xE0C4B5FD.toInt(), 0xECE9D5FF.toInt())
            else intArrayOf(0xDB6366F1.toInt(), 0xE08B5CF6.toInt(), 0xECC084FC.toInt())
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(0f, 0f, lenPx, 0f, stops, null, Shader.TileMode.CLAMP)
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = rimStrokePx
            color = rimColor
        }
        val veinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = veinStrokePx
            strokeCap = Paint.Cap.ROUND
            color = veinColor
        }
        canvas.save()
        canvas.translate(ox, oy)
        canvas.rotate(angleRad * LIULI_RAD_TO_DEG + swayDeg)
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, rimPaint)
        canvas.drawPath(veinPath, veinPaint)
        canvas.restore()
    }

    private fun drawBud(
        canvas: Canvas,
        ox: Float,
        oy: Float,
        angleRad: Float,
        sizePx: Float,
        phaseOff: Float,
        swaySeed: Float,
        tRad: Float,
        isDark: Boolean,
        budRimColor: Int,
        budRimStrokePx: Float,
        sepalColor: Int,
    ) {
        val bloom01 = 0.5f + 0.5f * sin(tRad + phaseOff)
        val breathScale = 0.94f + 0.10f * bloom01
        val spreadDeg = (0.08f + 0.14f * bloom01) * LIULI_RAD_TO_DEG
        val swayDeg = sin(tRad + swaySeed) * 2.86f

        val haloCx = sizePx * 0.58f
        val haloRad = sizePx * 1.45f
        val innerAlpha = if (bloom01 > 0.5f) {
            if (isDark) 0.66f else 0.44f
        } else {
            if (isDark) 0.42f else 0.26f
        }
        val midAlpha = if (bloom01 > 0.5f) {
            if (isDark) 0.30f else 0.20f
        } else {
            if (isDark) 0.18f else 0.12f
        }
        fun withAlpha(rgb: Int, a: Float): Int = ((a.coerceIn(0f, 1f) * 255f).roundToInt() shl 24) or (rgb and 0x00FFFFFF)
        val haloBase1 = if (isDark) 0xFB92AC else 0xF43F5E
        val haloBase2 = if (isDark) 0xFBBF24 else 0xF59E0B
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            alpha = ((0.72f + 0.28f * bloom01) * 255f).roundToInt().coerceIn(0, 255)
            shader = RadialGradient(
                haloCx,
                0f,
                haloRad,
                intArrayOf(withAlpha(haloBase1, innerAlpha), withAlpha(haloBase2, midAlpha), 0x00000000),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }

        val corePath = Path().apply {
            moveTo(sizePx * 0.15f, 0f)
            cubicTo(sizePx * 0.42f, -sizePx * 0.28f, sizePx * 0.85f, -sizePx * 0.20f, sizePx * 1.02f, 0f)
            cubicTo(sizePx * 0.85f, sizePx * 0.20f, sizePx * 0.42f, sizePx * 0.28f, sizePx * 0.15f, 0f)
            close()
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                sizePx * 0.12f,
                0f,
                sizePx * 1.05f,
                0f,
                intArrayOf(
                    if (isDark) 0xFFFB7185.toInt() else 0xFFE11D48.toInt(),
                    if (isDark) 0xFFFBBF24.toInt() else 0xFFF59E0B.toInt(),
                    0xFFFFF7ED.toInt(),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = budRimStrokePx
            color = budRimColor
        }
        val sepalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = sepalColor
        }

        canvas.save()
        canvas.translate(ox, oy)
        canvas.rotate(angleRad * LIULI_RAD_TO_DEG + swayDeg)
        canvas.scale(breathScale, breathScale)
        canvas.drawCircle(haloCx, 0f, haloRad, haloPaint)
        canvas.drawPath(corePath, corePaint)

        for (side in floatArrayOf(-1f, 1f)) {
            val petalPath = Path().apply {
                moveTo(sizePx * 0.08f, 0f)
                cubicTo(sizePx * 0.28f, side * sizePx * 0.48f, sizePx * 0.72f, side * sizePx * 0.38f, sizePx * 0.96f, side * sizePx * 0.03f)
                cubicTo(sizePx * 0.65f, side * sizePx * 0.08f, sizePx * 0.30f, side * sizePx * 0.12f, sizePx * 0.08f, 0f)
                close()
            }
            val sepalPath = Path().apply {
                moveTo(-sizePx * 0.04f, 0f)
                quadTo(sizePx * 0.16f, side * sizePx * 0.34f, sizePx * 0.36f, side * sizePx * 0.24f)
                quadTo(sizePx * 0.16f, side * sizePx * 0.12f, -sizePx * 0.04f, 0f)
                close()
            }
            val petalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    0f,
                    0f,
                    sizePx * 0.96f,
                    side * sizePx * 0.18f,
                    if (isDark) intArrayOf(0xF2F43F5E.toInt(), 0xEBFF92AC.toInt(), 0xF5FEF0F5.toInt())
                    else intArrayOf(0xF0BE123C.toInt(), 0xE0F43F5E.toInt(), 0xF2FFE4EC.toInt()),
                    null,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.save()
            canvas.rotate(side * spreadDeg)
            canvas.drawPath(petalPath, petalPaint)
            canvas.drawPath(petalPath, rimPaint)
            canvas.drawPath(sepalPath, sepalPaint)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun drawUnder1dBotanical(
        canvas: Canvas,
        w: Float,
        h: Float,
        r: Float,
        dp: Float,
        isDark: Boolean,
    ) {
        val phase = 0.18f
        val tRad = phase * LIULI_TAU
        drawAura(canvas, w, h, r, 4.5f * dp, if (isDark) 0x38FB7185 else 0x24E11D48)

        val ring = buildVineRingNative(
            w, h, r, dp,
            1.15f, 9f, 0.40f, 15f,
            1.25f, 9f, 0.45f, 13f,
        )
        drawVinePaths(
            canvas,
            ring,
            w,
            h,
            if (isDark) intArrayOf(0xFF2DD4BF.toInt(), 0xFFFB7185.toInt(), 0xFFFBBF24.toInt(), 0xFF34D399.toInt())
            else intArrayOf(0xFF0D9488.toInt(), 0xFFE11D48.toInt(), 0xFFD97706.toInt(), 0xFF059669.toInt()),
            2.0f * dp,
            if (isDark) 0xB8FDE047.toInt() else 0xADD97706.toInt(),
            1.15f * dp,
        )

        val twigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0xE02DD4BF.toInt() else 0xD90D9488.toInt()
        }
        val leafRimColor = if (isDark) 0x6BFFFFFF else 0xADFFFFFF.toInt()
        val leafVeinColor = if (isDark) 0x8CFFF8EB.toInt() else 0xC7FFFFFF.toInt()
        val budRimColor = if (isDark) 0x7AFFFFFF else 0xBFFFFFFF.toInt()
        val sepalColor = if (isDark) 0xF22DD4BF.toInt() else 0xEB0D9488.toInt()
        val tendrilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.05f * dp
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0xB85EEAD4.toInt() else 0xB30D9488.toInt()
        }

        // Collect layered elements so trails stay beneath foliage/buds just like GlassCards.kt
        val postDraws = ArrayList<() -> Unit>(32)

        fun addCornerSprig(anchorS: Float, dirSign: Float, scale: Float, phaseOff: Float, hero: Boolean) {
            val pt0 = sampleRoundedRectPerimeter(anchorS, w, h, r)
            val pt1 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.032f * scale, w, h, r)
            val pt2 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.070f * scale, w, h, r)
            val x1 = pt1.x + pt1.nx * (4.6f * scale * dp)
            val y1 = pt1.y + pt1.ny * (4.6f * scale * dp)
            val x2 = pt2.x + pt2.nx * (9.0f * scale * dp)
            val y2 = pt2.y + pt2.ny * (9.0f * scale * dp)

            twigPaint.strokeWidth = (if (hero) 1.95f else 1.45f) * dp
            canvas.drawPath(Path().apply { moveTo(pt0.x, pt0.y); quadTo(x1, y1, x2, y2) }, twigPaint)

            val baseAng = atan2(y2 - pt0.y, x2 - pt0.x)
            val midX = (pt0.x + 2f * x1 + x2) * 0.25f
            val midY = (pt0.y + 2f * y1 + y2) * 0.25f
            val axilX = pt0.x + (midX - pt0.x) * 0.45f + pt0.nx * (1.8f * scale * dp)
            val axilY = pt0.y + (midY - pt0.y) * 0.45f + pt0.ny * (1.8f * scale * dp)
            val sPhase = anchorS * LIULI_TAU * 2f
            val swayDeg = sin(tRad + sPhase) * 3.0f

            if (hero) {
                val forkEndX = midX + pt1.nx * (4.2f * scale * dp)
                val forkEndY = midY + pt1.ny * (4.2f * scale * dp)
                twigPaint.strokeWidth = 1.35f * dp
                canvas.drawLine(midX, midY, forkEndX, forkEndY, twigPaint)
                postDraws += {
                    drawBud(canvas, forkEndX, forkEndY, baseAng - dirSign * 0.72f, 9.6f * scale * dp, phaseOff + 1.8f, sPhase, tRad, isDark, budRimColor, 0.65f * dp, sepalColor)
                }
            }

            postDraws += {
                drawLeaf(canvas, axilX, axilY, baseAng - dirSign * 0.68f, 11.6f * scale * dp, 3.5f * scale * dp, -0.34f * dirSign, isDark, LeafTone.JADE, leafRimColor, leafVeinColor, 0.70f * dp, 0.65f * dp, swayDeg)
                drawLeaf(canvas, midX, midY, baseAng + dirSign * 0.58f, 10.6f * scale * dp, 3.3f * scale * dp, 0.32f * dirSign, isDark, LeafTone.ROSE, leafRimColor, leafVeinColor, 0.70f * dp, 0.65f * dp, swayDeg)
                drawLeaf(canvas, midX, midY, baseAng - dirSign * 0.50f, 9.6f * scale * dp, 3.0f * scale * dp, -0.28f * dirSign, isDark, LeafTone.GOLD, leafRimColor, leafVeinColor, 0.70f * dp, 0.65f * dp, swayDeg)
                if (hero) {
                    val b3x = midX + (x2 - midX) * 0.55f
                    val b3y = midY + (y2 - midY) * 0.55f
                    drawLeaf(canvas, b3x, b3y, baseAng + dirSign * 0.44f, 9.2f * scale * dp, 2.9f * scale * dp, 0.28f * dirSign, isDark, LeafTone.JADE, leafRimColor, leafVeinColor, 0.70f * dp, 0.65f * dp, swayDeg)
                    val tPath = Path().apply {
                        moveTo(0f, 0f)
                        val len = 10.0f * scale * dp
                        for (i in 1..14) {
                            val k = i / 14f
                            val arch = k * len - if (k > 0.7f) (k - 0.7f) * len * 0.4f else 0f
                            val spiral = dirSign * sin(k * PI.toFloat() * 1.35f) * len * 0.32f * k
                            lineTo(arch, spiral)
                        }
                    }
                    canvas.save()
                    canvas.translate(b3x, b3y)
                    canvas.rotate((baseAng - dirSign * 0.30f) * LIULI_RAD_TO_DEG + sin(tRad + sPhase) * 2.86f)
                    canvas.drawPath(tPath, tendrilPaint)
                    canvas.restore()
                }
                drawBud(canvas, x2, y2, baseAng + dirSign * 0.14f, (if (hero) 12.8f else 10.4f) * scale * dp, phaseOff, sPhase, tRad, isDark, budRimColor, 0.65f * dp, sepalColor)
            }
        }

        addCornerSprig(0.355f, 1f, 1.0f, 0.0f, true)
        addCornerSprig(0.855f, 1f, 1.0f, 3.1f, true)
        addCornerSprig(0.945f, 1f, 0.88f, 1.6f, false)
        addCornerSprig(0.500f, -1f, 0.88f, 4.7f, false)

        data class RailSpec(val s: Float, val side: Float, val len: Float, val wid: Float, val lift: Float, val nB: Float, val tone: LeafTone)
        val railSpecs = listOf(
            RailSpec(0.06f, 1f, 9.4f, 2.9f, 1.8f, 0.56f, LeafTone.JADE),
            RailSpec(0.13f, -1f, 7.6f, 2.4f, 0.0f, -0.18f, LeafTone.ROSE),
            RailSpec(0.21f, 1f, 9.2f, 2.8f, 2.1f, 0.62f, LeafTone.GOLD),
            RailSpec(0.28f, -1f, 7.8f, 2.4f, 0.0f, -0.18f, LeafTone.JADE),
            RailSpec(0.59f, 1f, 9.2f, 2.8f, 1.9f, 0.58f, LeafTone.JADE),
            RailSpec(0.66f, -1f, 7.6f, 2.4f, 0.0f, -0.18f, LeafTone.GOLD),
            RailSpec(0.73f, 1f, 9.5f, 2.9f, 2.2f, 0.64f, LeafTone.ROSE),
            RailSpec(0.80f, -1f, 7.8f, 2.4f, 0.0f, -0.18f, LeafTone.JADE),
        )
        for (spec in railSpecs) {
            val pt = sampleRoundedRectPerimeter(spec.s, w, h, r)
            val lox = pt.x + pt.nx * (spec.lift * dp)
            val loy = pt.y + pt.ny * (spec.lift * dp)
            if (spec.lift > 0.1f) {
                twigPaint.strokeWidth = 1.15f * dp
                canvas.drawLine(pt.x, pt.y, lox, loy, twigPaint)
            }
            val ang = atan2(pt.ty + pt.ny * spec.nB, pt.tx + pt.nx * spec.nB)
            val sway = sin(tRad + spec.s * LIULI_TAU * 3f) * 3.5f
            postDraws += {
                drawLeaf(canvas, lox, loy, ang, spec.len * dp, spec.wid * dp, -0.26f * spec.side, isDark, spec.tone, leafRimColor, leafVeinColor, 0.70f * dp, 0.65f * dp, sway)
            }
        }
        for ((railS, railOff) in listOf(0.165f to 2.4f, 0.695f to 4.2f)) {
            val pt = sampleRoundedRectPerimeter(railS, w, h, r)
            val tx = pt.x + pt.nx * (2.6f * dp) + pt.tx * (2.2f * dp)
            val ty = pt.y + pt.ny * (2.6f * dp) + pt.ty * (2.2f * dp)
            twigPaint.strokeWidth = 1.25f * dp
            canvas.drawLine(pt.x, pt.y, tx, ty, twigPaint)
            val budAng = atan2(pt.ty + pt.ny * 0.78f, pt.tx + pt.nx * 0.78f)
            postDraws += {
                drawBud(canvas, tx, ty, budAng, 8.4f * dp, railOff, railS * LIULI_TAU * 2f, tRad, isDark, budRimColor, 0.65f * dp, sepalColor)
            }
        }

        val haloColors = if (isDark) intArrayOf(0x00FB7185, 0x10FB7185, 0x26FDE047, 0x4EFDE047, 0x62FEF08A, 0x5CFEFACD, 0x42FDE047)
        else intArrayOf(0x00E15F2A, 0x12E15F2A, 0x2AE11D48, 0x4CF59E0B, 0x5CF59E0B, 0x58FFFCE0, 0x42F59E0B)
        val coreColors = if (isDark) intArrayOf(0x00FB7185, 0x2CFDE047, 0x7AFDE047, 0xCEFEF08A.toInt(), 0xEDFFFCE8.toInt(), 0xE8FFFCE8.toInt(), 0xCCFEF08A.toInt())
        else intArrayOf(0x00E15F2A, 0x2CE15F2A, 0x7CE11D48, 0xCCF59E0B.toInt(), 0xEBFFFCE0.toInt(), 0xE6FFFCE0.toInt(), 0xC8F59E0B.toInt())
        val pHead = fractPositive(phase * 2f)
        drawHeadlessTrailNative(canvas, ring, w * 0.5f, h * 0.5f, pHead, 0.28f, 1.35f * dp, 2.90f * dp, haloColors, coreColors)
        drawHeadlessTrailNative(canvas, ring, w * 0.5f, h * 0.5f, fractPositive(pHead + 0.5f), 0.28f, 1.35f * dp, 2.90f * dp, haloColors, coreColors)

        postDraws.forEach { it() }
    }

    private fun drawWithin3dBotanical(
        canvas: Canvas,
        w: Float,
        h: Float,
        r: Float,
        dp: Float,
        isDark: Boolean,
    ) {
        val phase = 0.25f
        val tRad = phase * LIULI_TAU
        drawAura(canvas, w, h, r, 4.0f * dp, if (isDark) 0x36FBBF24 else 0x26D97706)

        val ring = buildVineRingNative(w, h, r, dp, 1.00f, 8f, 0.35f, 14f, 1.10f, 8f, 0.38f, 12f)
        drawVinePaths(
            canvas,
            ring,
            w,
            h,
            if (isDark) intArrayOf(0xFF38BDF8.toInt(), 0xFFFBBF24.toInt(), 0xFF34D399.toInt(), 0xFFFDE047.toInt())
            else intArrayOf(0xFFB45309.toInt(), 0xFFF59E0B.toInt(), 0xFF059669.toInt(), 0xFFD97706.toInt()),
            1.9f * dp,
            if (isDark) 0x995EEAD4.toInt() else 0x94059669.toInt(),
            1.05f * dp,
        )

        val twigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0xDBFBBF24.toInt() else 0xD1B45309.toInt()
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.72f * dp
            color = if (isDark) 0x70FFFFFF else 0xC2FFFFFF.toInt()
        }
        val veinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.58f * dp
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0x94FFF8EB.toInt() else 0xD1FFFFFF.toInt()
        }

        fun drawGinkgo(ox: Float, oy: Float, angRad: Float, lenPx: Float, spanRad: Float, emerald: Boolean, swayPhase: Float) {
            val halfSpan = spanRad * 0.5f
            val notchR = lenPx * 0.72f
            val path = Path().apply {
                moveTo(0f, 0f)
                quadTo(lenPx * 0.42f * cos(-halfSpan * 0.65f), lenPx * 0.42f * sin(-halfSpan * 0.65f), lenPx * cos(-halfSpan), lenPx * sin(-halfSpan))
                quadTo(lenPx * 1.04f * cos(-halfSpan * 0.42f), lenPx * 1.04f * sin(-halfSpan * 0.42f), notchR, 0f)
                quadTo(lenPx * 1.04f * cos(halfSpan * 0.42f), lenPx * 1.04f * sin(halfSpan * 0.42f), lenPx * cos(halfSpan), lenPx * sin(halfSpan))
                quadTo(lenPx * 0.42f * cos(halfSpan * 0.65f), lenPx * 0.42f * sin(halfSpan * 0.65f), 0f, 0f)
                close()
            }
            val stops = when {
                emerald && isDark -> intArrayOf(0xE00D9488.toInt(), 0xECFBBF24.toInt(), 0xF5FEF08A.toInt())
                emerald -> intArrayOf(0xDB059669.toInt(), 0xE6F59E0B.toInt(), 0xF2FDE68A.toInt())
                isDark -> intArrayOf(0xE0D97706.toInt(), 0xECFBBF24.toInt(), 0xF5FFFBEB.toInt())
                else -> intArrayOf(0xDBB45309.toInt(), 0xE6F59E0B.toInt(), 0xF2FEF3C7.toInt())
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = RadialGradient(lenPx * 0.45f, 0f, lenPx * 1.05f, stops, floatArrayOf(0f, 0.56f, 1f), Shader.TileMode.CLAMP)
            }
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(angRad * LIULI_RAD_TO_DEG + sin(tRad + swayPhase) * 2.4f)
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, rimPaint)
            for (k in floatArrayOf(-0.52f, -0.22f, 0.22f, 0.52f)) {
                canvas.drawLine(lenPx * 0.12f, 0f, lenPx * 0.84f * cos(k * halfSpan), lenPx * 0.84f * sin(k * halfSpan), veinPaint)
            }
            canvas.restore()
        }

        fun drawBerries(ox: Float, oy: Float, angRad: Float, scalePx: Float, pOff: Float) {
            val centers = listOf(Pair(3.5f * scalePx, -2.2f * scalePx), Pair(5.8f * scalePx, 1.8f * scalePx), Pair(1.8f * scalePx, 2.8f * scalePx))
            val radii = floatArrayOf(2.3f * scalePx, 2.5f * scalePx, 1.9f * scalePx)
            val pulseAlpha = ((0.88f + 0.12f * sin(tRad + pOff)) * 255f).roundToInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(angRad * LIULI_RAD_TO_DEG)
            for (b in centers.indices) {
                val (cx, cy) = centers[b]
                val rad = radii[b]
                val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    alpha = pulseAlpha
                    shader = RadialGradient(cx, cy, rad * 2.2f, intArrayOf(if (isDark) 0x7AFDE047 else 0x52F59E0B, 0), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
                }
                val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    shader = RadialGradient(
                        cx - rad * 0.28f,
                        cy - rad * 0.28f,
                        rad * 1.3f,
                        intArrayOf(0xFFFFFBEB.toInt(), if (isDark) 0xFFFDE047.toInt() else 0xFFFBBF24.toInt(), if (isDark) 0xFFD97706.toInt() else 0xFFB45309.toInt()),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawCircle(cx, cy, rad * 2.2f, hPaint)
                canvas.drawCircle(cx, cy, rad, bPaint)
            }
            canvas.restore()
        }

        val postDraws = ArrayList<() -> Unit>(28)
        for ((spec, pOff, hero) in listOf(
            Triple(0.355f, 1f, 1.0f) to 0.0f to true,
            Triple(0.855f, 1f, 1.0f) to 2.8f to true,
            Triple(0.945f, 1f, 0.86f) to 1.5f to false,
            Triple(0.500f, -1f, 0.86f) to 4.4f to false,
        ).map { Triple(it.first.first, it.first.second, it.second) }) {
            val (anchorS, dirSign, scale) = spec
            val pt0 = sampleRoundedRectPerimeter(anchorS, w, h, r)
            val pt1 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.030f * scale, w, h, r)
            val pt2 = sampleRoundedRectPerimeter(anchorS + dirSign * 0.068f * scale, w, h, r)
            val x1 = pt1.x + pt1.nx * (4.4f * scale * dp)
            val y1 = pt1.y + pt1.ny * (4.4f * scale * dp)
            val x2 = pt2.x + pt2.nx * (8.6f * scale * dp)
            val y2 = pt2.y + pt2.ny * (8.6f * scale * dp)
            twigPaint.strokeWidth = (if (hero) 1.85f else 1.35f) * dp
            canvas.drawPath(Path().apply { moveTo(pt0.x, pt0.y); quadTo(x1, y1, x2, y2) }, twigPaint)
            val baseAng = atan2(y2 - pt0.y, x2 - pt0.x)
            val midX = (pt0.x + 2f * x1 + x2) * 0.25f
            val midY = (pt0.y + 2f * y1 + y2) * 0.25f
            val sPhase = anchorS * LIULI_TAU * 2f
            if (hero) {
                val fx = midX + pt1.nx * (4.0f * scale * dp)
                val fy = midY + pt1.ny * (4.0f * scale * dp)
                twigPaint.strokeWidth = 1.25f * dp
                canvas.drawLine(midX, midY, fx, fy, twigPaint)
                postDraws += { drawBerries(fx, fy, baseAng - dirSign * 0.5f, scale * 0.9f * dp, pOff) }
            }
            postDraws += {
                drawGinkgo(midX, midY, baseAng - dirSign * 0.65f, 11.2f * scale * dp, 1.35f, true, sPhase)
                drawGinkgo(midX, midY, baseAng + dirSign * 0.55f, 10.6f * scale * dp, 1.30f, false, sPhase + 0.8f)
                drawGinkgo(x2, y2, baseAng + dirSign * 0.10f, 12.2f * scale * dp, 1.45f, false, sPhase + 1.4f)
            }
        }
        for ((spec, emerald) in listOf(
            Triple(0.07f, 1f, 9.2f) to false, Triple(0.16f, -1f, 8.2f) to true, Triple(0.24f, 1f, 9.0f) to false,
            Triple(0.58f, 1f, 9.2f) to true, Triple(0.68f, -1f, 8.4f) to false, Triple(0.77f, 1f, 9.0f) to false,
        )) {
            val (s, side, len) = spec
            val pt = sampleRoundedRectPerimeter(s, w, h, r)
            val ang = atan2(pt.ty + pt.ny * (0.52f * side), pt.tx + pt.nx * (0.52f * side))
            postDraws += { drawGinkgo(pt.x, pt.y, ang, len * dp, 1.22f, emerald, s * LIULI_TAU * 3f) }
        }
        for ((rs, pOff) in listOf(0.19f to 1.2f, 0.72f to 3.6f)) {
            val pt = sampleRoundedRectPerimeter(rs, w, h, r)
            postDraws += { drawBerries(pt.x + pt.nx * (2.5f * dp), pt.y + pt.ny * (2.5f * dp), atan2(pt.ny, pt.nx), 0.85f * dp, pOff) }
        }

        val haloColors = if (isDark) intArrayOf(0x0038BDF8, 0x0A38BDF8, 0x1DFBBF24, 0x3AFBBF24, 0x4AFEF08A, 0x46FFFDF0, 0x35FBBF24)
        else intArrayOf(0x000284C7, 0x0B0284C7, 0x1ED97706, 0x3BF59E0B, 0x48F59E0B, 0x44FFFBEB, 0x35F59E0B)
        val coreColors = if (isDark) intArrayOf(0x0038BDF8, 0x2238BDF8, 0x5EFBBF24, 0x9EFEF08A.toInt(), 0xB8FFFDF0.toInt(), 0xB4FFFDF0.toInt(), 0x9EFEF08A.toInt())
        else intArrayOf(0x000284C7, 0x220284C7, 0x5ED97706, 0x9EF59E0B.toInt(), 0xB8FFFBEB.toInt(), 0xB4FFFBEB.toInt(), 0x9EF59E0B.toInt())
        drawHeadlessTrailNative(canvas, ring, w * 0.5f, h * 0.5f, fractPositive(phase + 0.25f), 0.20f, 1.10f * dp, 2.25f * dp, haloColors, coreColors)

        postDraws.forEach { it() }
    }

    private fun drawWithin1wBotanical(
        canvas: Canvas,
        w: Float,
        h: Float,
        r: Float,
        dp: Float,
        isDark: Boolean,
    ) {
        val tRad = 0.30f * LIULI_TAU
        drawAura(canvas, w, h, r, 3.8f * dp, if (isDark) 0x2E38BDF8 else 0x240284C7)

        val ring = buildVineRingNative(w, h, r, dp, 0.90f, 7f, 0.30f, 12f, 0.95f, 7f, 0.32f, 10f)
        drawVinePaths(
            canvas,
            ring,
            w,
            h,
            if (isDark) intArrayOf(0xFF2DD4BF.toInt(), 0xFF38BDF8.toInt(), 0xFF22D3EE.toInt(), 0xFF34D399.toInt())
            else intArrayOf(0xFF0D9488.toInt(), 0xFF0284C7.toInt(), 0xFF06B6D4.toInt(), 0xFF059669.toInt()),
            1.85f * dp,
            if (isDark) 0x8A67E8F9.toInt() else 0x8538BDF8.toInt(),
            1.0f * dp,
        )

        val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * dp
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0xFF99F6E4.toInt() else 0xFF0F766E.toInt()
        }
        for (js in floatArrayOf(0.08f, 0.22f, 0.42f, 0.58f, 0.72f, 0.92f)) {
            val idx = (js * VINE_RING_STEPS).roundToInt().coerceIn(0, VINE_RING_STEPS)
            val px = ring.ringX[idx]
            val py = ring.ringY[idx]
            val nx = ring.ringNx[idx] * 2.2f * dp
            val ny = ring.ringNy[idx] * 2.2f * dp
            canvas.drawLine(px - nx, py - ny, px + nx, py + ny, jointPaint)
        }

        val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0xE62DD4BF.toInt() else 0xE00D9488.toInt()
        }
        val leafRimColor = if (isDark) 0x6BFFFFFF else 0xB8FFFFFF.toInt()
        val leafVeinColor = if (isDark) 0x8CFFF8EB.toInt() else 0xC7FFFFFF.toInt()
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.65f * dp; color = leafRimColor }
        val stamenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = if (isDark) 0xFFA5F3FC.toInt() else 0xFFFFFFFF.toInt() }

        val bells = ArrayList<() -> Unit>(8)
        val dews = ArrayList<() -> Unit>(4)

        for ((anchorS, dirSign, scale) in listOf(
            Triple(0.355f, 1f, 1.0f), Triple(0.855f, 1f, 1.0f), Triple(0.945f, 1f, 0.85f), Triple(0.500f, -1f, 0.85f),
        )) {
            val pt = sampleRoundedRectPerimeter(anchorS, w, h, r)
            val stemLen = 13.0f * scale * dp
            val cpX = pt.x + pt.nx * stemLen * 0.92f
            val cpY = pt.y + pt.ny * stemLen * 0.92f
            val archX = pt.x + pt.nx * stemLen * 0.72f + pt.tx * stemLen * 0.78f * dirSign
            val archY = pt.y + pt.ny * stemLen * 0.72f + pt.ty * stemLen * 0.78f * dirSign
            stemPaint.strokeWidth = 1.45f * scale * dp
            canvas.drawPath(Path().apply { moveTo(pt.x, pt.y); quadTo(cpX, cpY, archX, archY) }, stemPaint)

            val baseAng = atan2(archY - pt.y, archX - pt.x)
            val sPhase = anchorS * LIULI_TAU * 2f
            drawLeaf(canvas, pt.x + pt.nx * (2.0f * scale * dp), pt.y + pt.ny * (2.0f * scale * dp), baseAng - dirSign * 0.62f, 11.8f * scale * dp, 2.5f * scale * dp, -0.22f * dirSign, isDark, LeafTone.BAMBOO, leafRimColor, leafVeinColor, 0.65f * dp, 0.60f * dp, sin(tRad + sPhase) * 2.0f)
            drawLeaf(canvas, pt.x + (archX - pt.x) * 0.42f, pt.y + (archY - pt.y) * 0.42f, baseAng + dirSign * 0.54f, 9.6f * scale * dp, 2.2f * scale * dp, 0.20f * dirSign, isDark, LeafTone.BAMBOO, leafRimColor, leafVeinColor, 0.65f * dp, 0.60f * dp, sin(tRad + sPhase + 0.5f) * 2.0f)

            for ((k, bellScale) in listOf(0.64f to 6.8f, 0.96f to 5.6f)) {
                val om = 1f - k
                val bx = om * om * pt.x + 2f * om * k * cpX + k * k * archX
                val by = om * om * pt.y + 2f * om * k * cpY + k * k * archY
                val bellAng = atan2(pt.ny, pt.nx) * 0.35f + baseAng * 0.65f + dirSign * 0.25f
                val bs = bellScale * scale * dp
                bells += {
                    val bPath = Path().apply {
                        moveTo(0f, 0f)
                        cubicTo(bs * 0.35f, -bs * 0.55f, bs * 0.78f, -bs * 0.48f, bs, -bs * 0.65f)
                        quadTo(bs * 0.85f, -bs * 0.15f, bs * 1.06f, 0f)
                        quadTo(bs * 0.85f, bs * 0.15f, bs, bs * 0.65f)
                        cubicTo(bs * 0.78f, bs * 0.48f, bs * 0.35f, bs * 0.55f, 0f, 0f)
                        close()
                    }
                    val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        shader = LinearGradient(
                            0f, 0f, bs * 1.05f, 0f,
                            intArrayOf(if (isDark) 0xEB0EA5E9.toInt() else 0xEB0284C7.toInt(), if (isDark) 0xE87DD3FC.toInt() else 0xE638BDF8.toInt(), 0xF5F0FDFA.toInt()),
                            null,
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.save()
                    canvas.translate(bx, by)
                    canvas.rotate(bellAng * LIULI_RAD_TO_DEG + sin(tRad + sPhase) * 2.5f)
                    canvas.drawPath(bPath, bPaint)
                    canvas.drawPath(bPath, rimPaint)
                    canvas.drawCircle(bs * 1.02f, 0f, bs * 0.21f, stamenPaint)
                    canvas.restore()
                }
            }
            val dx = archX + pt.tx * (3.0f * scale * dp) * dirSign
            val dy = archY + pt.ty * (3.0f * scale * dp) * dirSign
            val dRad = 2.05f * dp
            dews += {
                val dPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    shader = RadialGradient(
                        dx - 0.5f * dp,
                        dy - 0.5f * dp,
                        dRad * 1.15f * scale,
                        intArrayOf(0xFFFFFFFF.toInt(), if (isDark) 0xFF67E8F9.toInt() else 0xFF38BDF8.toInt(), if (isDark) 0xB806B6D4.toInt() else 0xA60284C7.toInt()),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawCircle(dx, dy, dRad, dPaint)
            }
        }

        for ((spec, wid) in listOf(
            Triple(0.05f, 1f, 9.6f) to 2.3f, Triple(0.13f, -1f, 8.0f) to 2.0f, Triple(0.21f, 1f, 9.2f) to 2.2f, Triple(0.29f, -1f, 8.2f) to 2.0f,
            Triple(0.59f, 1f, 9.4f) to 2.3f, Triple(0.67f, -1f, 8.0f) to 2.0f, Triple(0.75f, 1f, 9.2f) to 2.2f, Triple(0.81f, -1f, 8.2f) to 2.0f,
        )) {
            val (s, side, len) = spec
            val pt = sampleRoundedRectPerimeter(s, w, h, r)
            val ang = atan2(pt.ty + pt.ny * (0.48f * side), pt.tx + pt.nx * (0.48f * side))
            drawLeaf(canvas, pt.x, pt.y, ang, len * dp, wid * dp, -0.22f * side, isDark, LeafTone.BAMBOO, leafRimColor, leafVeinColor, 0.65f * dp, 0.60f * dp, sin(tRad + s * LIULI_TAU * 3f) * 2.2f)
        }
        bells.forEach { it() }
        dews.forEach { it() }
    }

    private fun drawWithin2wBotanical(
        canvas: Canvas,
        w: Float,
        h: Float,
        r: Float,
        dp: Float,
        isDark: Boolean,
    ) {
        val tRad = 0.35f * LIULI_TAU
        drawAura(canvas, w, h, r, 3.8f * dp, if (isDark) 0x33A78BFA else 0x247C3AED)

        val ring = buildVineRingNative(w, h, r, dp, 0.95f, 8f, 0.30f, 13f, 1.00f, 8f, 0.34f, 11f)
        drawVinePaths(
            canvas,
            ring,
            w,
            h,
            if (isDark) intArrayOf(0xFF818CF8.toInt(), 0xFFC4B5FD.toInt(), 0xFFE879F9.toInt(), 0xFF7DD3FC.toInt())
            else intArrayOf(0xFF6366F1.toInt(), 0xFF8B5CF6.toInt(), 0xFFA855F7.toInt(), 0xFF0EA5E9.toInt()),
            1.85f * dp,
            if (isDark) 0x8FE9D5FF.toInt() else 0x85A855F7.toInt(),
            1.0f * dp,
        )

        val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = if (isDark) 0xD9C4B5FD.toInt() else 0xC77C3AED.toInt()
        }
        val leafRimColor = if (isDark) 0x6BFFFFFF else 0xB8FFFFFF.toInt()
        val leafVeinColor = if (isDark) 0x8CFFF8EB.toInt() else 0xC7FFFFFF.toInt()
        val floretRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.55f * dp
            color = if (isDark) 0x73FFFFFF else 0xBFFFFFFF.toInt()
        }

        val racemes = ArrayList<() -> Unit>(22)
        for ((anchorS, dirSign, scale) in listOf(
            Triple(0.355f, 1f, 1.0f), Triple(0.855f, 1f, 1.0f), Triple(0.945f, 1f, 0.85f), Triple(0.500f, -1f, 0.85f),
        )) {
            val pt = sampleRoundedRectPerimeter(anchorS, w, h, r)
            val stemLen = 13.5f * scale * dp
            val cpX = pt.x + pt.nx * stemLen * 0.88f - pt.tx * stemLen * 0.10f * dirSign
            val cpY = pt.y + pt.ny * stemLen * 0.88f - pt.ty * stemLen * 0.10f * dirSign
            val tipX = pt.x + pt.nx * stemLen * 0.62f + pt.tx * stemLen * 0.85f * dirSign
            val tipY = pt.y + pt.ny * stemLen * 0.62f + pt.ty * stemLen * 0.85f * dirSign
            stemPaint.strokeWidth = 1.45f * scale * dp
            canvas.drawPath(Path().apply { moveTo(pt.x, pt.y); quadTo(cpX, cpY, tipX, tipY) }, stemPaint)

            val baseAng = atan2(tipY - pt.y, tipX - pt.x)
            val sPhase = anchorS * LIULI_TAU * 2f
            drawLeaf(canvas, pt.x + pt.nx * (1.8f * scale * dp), pt.y + pt.ny * (1.8f * scale * dp), baseAng - dirSign * 0.68f, 10.8f * scale * dp, 3.0f * scale * dp, -0.26f * dirSign, isDark, LeafTone.WISTERIA, leafRimColor, leafVeinColor, 0.65f * dp, 0.60f * dp, sin(tRad + sPhase) * 1.8f)
            drawLeaf(canvas, pt.x + (tipX - pt.x) * 0.38f, pt.y + (tipY - pt.y) * 0.38f, baseAng + dirSign * 0.56f, 9.2f * scale * dp, 2.6f * scale * dp, 0.22f * dirSign, isDark, LeafTone.WISTERIA, leafRimColor, leafVeinColor, 0.65f * dp, 0.60f * dp, sin(tRad + sPhase + 0.8f) * 1.8f)

            val floretSpecs = listOf(
                Triple(0.45f, 2.2f, 2.9f) to if (isDark) 0xFFA78BFA.toInt() else 0xFF7C3AED.toInt(),
                Triple(0.55f, -2.0f, 2.7f) to if (isDark) 0xFFC4B5FD.toInt() else 0xFF8B5CF6.toInt(),
                Triple(0.72f, 1.8f, 2.4f) to if (isDark) 0xFFDDD6FE.toInt() else 0xFFA78BFA.toInt(),
                Triple(0.84f, -1.4f, 2.1f) to if (isDark) 0xFFE9D5FF.toInt() else 0xFFC084FC.toInt(),
                Triple(1.00f, 0.0f, 1.8f) to if (isDark) 0xFFFAF5FF.toInt() else 0xFFDDD6FE.toInt(),
            )
            for ((spec, midCol) in floretSpecs) {
                val k = spec.first
                val om = 1f - k
                val px = om * om * pt.x + 2f * om * k * cpX + k * k * tipX + pt.nx * (spec.second * scale * dp)
                val py = om * om * pt.y + 2f * om * k * cpY + k * k * tipY + pt.ny * (spec.second * scale * dp)
                val rad = spec.third * scale * dp
                val swayX = sin(tRad + sPhase) * k * 0.85f * scale * dp
                racemes += {
                    val fPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        shader = RadialGradient(
                            px - rad * 0.25f,
                            py - rad * 0.25f,
                            rad,
                            intArrayOf(0xFFFFFFFF.toInt(), midCol, if (isDark) 0xFF6D28D9.toInt() else 0xFF5B21B6.toInt()),
                            floatArrayOf(0f, 0.52f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.save()
                    canvas.translate(swayX, 0f)
                    canvas.drawCircle(px, py, rad, fPaint)
                    canvas.drawCircle(px, py, rad, floretRimPaint)
                    canvas.restore()
                }
            }
        }

        for ((spec, wid) in listOf(
            Triple(0.06f, 1f, 9.2f) to 2.6f, Triple(0.14f, -1f, 7.8f) to 2.3f, Triple(0.22f, 1f, 9.0f) to 2.5f, Triple(0.29f, -1f, 7.8f) to 2.2f,
            Triple(0.59f, 1f, 9.2f) to 2.6f, Triple(0.67f, -1f, 7.8f) to 2.3f, Triple(0.75f, 1f, 9.0f) to 2.5f, Triple(0.81f, -1f, 7.8f) to 2.2f,
        )) {
            val (s, side, len) = spec
            val pt = sampleRoundedRectPerimeter(s, w, h, r)
            val ang = atan2(pt.ty + pt.ny * (0.50f * side), pt.tx + pt.nx * (0.50f * side))
            drawLeaf(canvas, pt.x, pt.y, ang, len * dp, wid * dp, -0.24f * side, isDark, LeafTone.WISTERIA, leafRimColor, leafVeinColor, 0.65f * dp, 0.60f * dp, sin(tRad + s * LIULI_TAU * 3f) * 2.0f)
        }

        val pearlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (rs in listOf(0.18f, 0.71f)) {
            val pt = sampleRoundedRectPerimeter(rs, w, h, r)
            val c1x = pt.x + pt.nx * (3.0f * dp)
            val c1y = pt.y + pt.ny * (3.0f * dp)
            val c2x = c1x + pt.tx * (2.5f * dp)
            val c2y = c1y + pt.ty * (2.5f * dp)
            pearlPaint.color = if (isDark) 0xFFE9D5FF.toInt() else 0xFF8B5CF6.toInt()
            canvas.drawCircle(c1x, c1y, 2.1f * dp, pearlPaint)
            pearlPaint.color = if (isDark) 0xFFC4B5FD.toInt() else 0xFFA78BFA.toInt()
            canvas.drawCircle(c2x, c2y, 1.4f * dp, pearlPaint)
        }
        racemes.forEach { it() }
    }
}
