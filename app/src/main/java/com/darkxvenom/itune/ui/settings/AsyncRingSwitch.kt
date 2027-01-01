/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * "Switch with loading and confirmation" (TgAsyncRing / uvr03-asy) design & timings
 * adapted from AIMRAN Library for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val AsyncTrackDark = Color(0xFF0C0C11)
private val AsyncThumbOff = Color(0xFF2B2B35)
private val AsyncThumbBaseOn = Color(0xFF15151B)
private val AsyncPrimaryDefault = Color(0xFFA3E635)   // #a3e635
private val AsyncSecondaryDefault = Color(0xFF22D3EE) // #22d3ee

private val EaseSlide = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val EaseStandard = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val EasePress = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/**
 * Jetpack Compose port of AIMRAN Library's "Switch with loading and confirmation" (`TgAsyncRing`):
 * - Track: `3.9em × 2.2em` dark capsule (`#0c0c11`) with inner border and delayed lime-to-cyan glow.
 * - Thumb: `1.6em` knob sliding `1.7em` (`450ms / speed`, `cubic-bezier(.22,1,.36,1)`), pressing to `0.90x`.
 * - Confirmation: spinning `900°` sweep ring (`1100ms / speed` linear) followed at `1000ms / speed`
 *   by the lime-cyan gradient fill and at `1050ms / speed` by the animated `#0c0c11` check mark stroke.
 * - Starts settled when initially `checked = true` so lists of switches don't spin on mount.
 * - Fully API 24+ (Android 9) safe — uses pure Compose `Canvas` and `PathMeasure`.
 */
@Composable
fun AsyncRingSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    primaryColor: Color = AsyncPrimaryDefault,
    secondaryColor: Color = AsyncSecondaryDefault,
    baseSize: Dp = if (compact) 11.dp else 13.5.dp,
    speed: Float = 1f,
) {
    val safeSpeed = speed.coerceIn(0.5f, 2f)
    fun dur(ms: Int): Int = (ms / safeSpeed).toInt().coerceAtLeast(1)

    val density = LocalDensity.current
    val emPx = with(density) { baseSize.toPx() }
    val trackW = baseSize * 3.9f
    val trackH = baseSize * 2.2f

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val slide = remember { Animatable(if (checked) 1f else 0f) }
    val trackGlow = remember { Animatable(if (checked) 1f else 0f) }
    val thumbFill = remember { Animatable(if (checked) 1f else 0f) }
    val ringProgress = remember { Animatable(0f) }
    val checkProgress = remember { Animatable(if (checked) 1f else 0f) }
    val pressScale = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }

    val fullCheckPath = remember { Path() }
    val drawnCheckPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    LaunchedEffect(isPressed, enabled) {
        pressScale.animateTo(
            targetValue = if (isPressed && enabled) 0.90f else 1f,
            animationSpec = tween(dur(250), easing = EasePress),
        )
    }

    LaunchedEffect(checked, safeSpeed) {
        if (!initialized) {
            initialized = true
            val v = if (checked) 1f else 0f
            slide.snapTo(v)
            trackGlow.snapTo(v)
            thumbFill.snapTo(v)
            checkProgress.snapTo(v)
            ringProgress.snapTo(0f)
            return@LaunchedEffect
        }
        if (checked) {
            launch { slide.animateTo(1f, tween(dur(450), easing = EaseSlide)) }
            launch {
                ringProgress.snapTo(0f)
                ringProgress.animateTo(1f, tween(dur(1100), easing = LinearEasing))
                ringProgress.snapTo(0f)
            }
            launch {
                delay(dur(1000).toLong())
                trackGlow.animateTo(1f, tween(dur(400), easing = EaseStandard))
            }
            launch {
                delay(dur(1000).toLong())
                thumbFill.animateTo(1f, tween(dur(300), easing = EaseStandard))
            }
            launch {
                delay(dur(1050).toLong())
                checkProgress.animateTo(1f, tween(dur(350), easing = EaseSlide))
            }
        } else {
            ringProgress.snapTo(0f)
            launch { slide.animateTo(0f, tween(dur(450), easing = EaseSlide)) }
            launch { checkProgress.animateTo(0f, tween(dur(120), easing = EaseStandard)) }
            launch { thumbFill.animateTo(0f, tween(dur(200), easing = EaseStandard)) }
            launch { trackGlow.animateTo(0f, tween(dur(300), easing = EaseStandard)) }
        }
    }

    val minTouch = if (compact) 36.dp else 44.dp

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = trackW, minHeight = minTouch)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier.size(width = trackW, height = trackH),
        ) {
            val w = size.width
            val h = size.height
            val trackR = h * 0.5f
            val alphaMult = if (enabled) 1f else 0.45f
            val glow = trackGlow.value
            val fill = thumbFill.value
            val s = slide.value

            // Outer ambient lime glow when confirmed
            if (glow > 0.01f) {
                for (i in 1..3) {
                    val spread = emPx * (0.14f * i)
                    drawRoundRect(
                        color = primaryColor.copy(alpha = (0.16f / i) * glow * alphaMult),
                        topLeft = Offset(-spread, -spread),
                        size = Size(w + spread * 2f, h + spread * 2f),
                        cornerRadius = CornerRadius(trackR + spread, trackR + spread),
                    )
                }
            }

            // Track base (#0c0c11)
            drawRoundRect(
                color = AsyncTrackDark.copy(alpha = alphaMult),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
            )

            // Delayed gradient wash overlay (opacity 0 -> 0.26)
            if (glow > 0.005f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(primaryColor, secondaryColor)),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(trackR, trackR),
                    alpha = 0.26f * glow * alphaMult,
                )
            }

            // Track inner rim (white 0.12 -> 0.20)
            drawRoundRect(
                color = Color.White.copy(alpha = (0.12f + 0.08f * glow) * alphaMult),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
                style = Stroke(width = 1.dp.toPx()),
            )

            // Thumb geometry (left 0.3em, top 0.3em, size 1.6em, travel 1.7em)
            val thumbBaseD = emPx * 1.6f
            val thumbR = (thumbBaseD * 0.5f) * pressScale.value
            val pad = emPx * 0.3f
            val travel = emPx * 1.7f
            val cx = pad + thumbBaseD * 0.5f + s * travel
            val cy = h * 0.5f
            val center = Offset(cx, cy)

            // Soft thumb drop shadow / confirmed neon halo
            if (glow > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryColor.copy(alpha = 0.50f * glow * alphaMult), Color.Transparent),
                        center = center,
                        radius = thumbR * 1.95f,
                    ),
                    radius = thumbR * 1.95f,
                    center = center,
                )
            } else {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f * alphaMult),
                    radius = thumbR,
                    center = Offset(cx, cy + emPx * 0.12f),
                )
            }

            // Spinning conic loading sweep ring (inset -0.12em, opacity 0->1->0, rotate 0->900deg)
            val rp = ringProgress.value
            if (rp > 0.001f && rp < 0.999f) {
                val ringAlpha = when {
                    rp < 0.15f -> rp / 0.15f
                    rp > 0.85f -> (1f - rp) / 0.15f
                    else -> 1f
                }
                val ringStroke = (emPx * 0.18f).coerceAtLeast(1.6.dp.toPx())
                val ringR = thumbR + emPx * 0.08f
                rotate(degrees = rp * 900f, pivot = center) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.20f to Color.Transparent,
                            0.62f to secondaryColor,
                            1.0f to primaryColor,
                            center = center,
                        ),
                        radius = ringR,
                        center = center,
                        alpha = ringAlpha * alphaMult,
                        style = Stroke(width = ringStroke, cap = StrokeCap.Round),
                    )
                }
            }

            // Thumb body (#2b2b35 off -> #15151b while sliding -> lime/cyan 135deg gradient on)
            val baseBody = if (checked) AsyncThumbBaseOn else AsyncThumbOff
            drawCircle(
                color = baseBody.copy(alpha = alphaMult),
                radius = thumbR,
                center = center,
            )

            // Confirmed diagonal gradient overlay
            if (fill > 0.005f) {
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(primaryColor, secondaryColor),
                        start = Offset(cx - thumbR, cy - thumbR),
                        end = Offset(cx + thumbR, cy + thumbR),
                    ),
                    radius = thumbR,
                    center = center,
                    alpha = fill * alphaMult,
                )
            }

            // Top specular highlight rim on knob
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.16f + 0.34f * fill) * alphaMult),
                        Color.Transparent,
                    ),
                    startY = cy - thumbR,
                    endY = cy,
                ),
                radius = thumbR - 0.5.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Animated SVG check mark (M6.5 12.5 L10.3 16.3 L17.7 8.0 in 24x24 viewBox)
            val cp = checkProgress.value
            if (cp > 0.005f) {
                val svgScale = (emPx * pressScale.value) / 24f
                val ox = cx - 12f * svgScale
                val oy = cy - 12f * svgScale
                fullCheckPath.reset()
                fullCheckPath.moveTo(ox + 6.5f * svgScale, oy + 12.5f * svgScale)
                fullCheckPath.lineTo(ox + 10.3f * svgScale, oy + 16.3f * svgScale)
                fullCheckPath.lineTo(ox + 17.7f * svgScale, oy + 8.0f * svgScale)
                pathMeasure.setPath(fullCheckPath, forceClosed = false)
                drawnCheckPath.reset()
                pathMeasure.getSegment(0f, pathMeasure.length * cp.coerceIn(0f, 1f), drawnCheckPath, true)
                drawPath(
                    path = drawnCheckPath,
                    color = AsyncTrackDark.copy(alpha = alphaMult),
                    style = Stroke(
                        width = (3.4f * svgScale).coerceAtLeast(1.4.dp.toPx()),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}
