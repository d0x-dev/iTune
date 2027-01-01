/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * "LED strip toggle" (TgLedRow / uv-tld) design & staggered wave timings
 * adapted from AIMRAN Library for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LedTrackColor = Color(0xFF1D1F26)
private val LedOffColor = Color(0xFF3A3D47)
private val LedPrimaryDefault = Color(0xFF00B8FF)   // #00b8ff
private val LedSecondaryDefault = Color(0xFFA8ECFF) // #a8ecff
private val LedKnobEdge = Color(0xFFC9CCD6)

private val EaseLedSlide = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val EaseLedGlow = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private const val LED_COUNT = 5

/**
 * Jetpack Compose port of AIMRAN Library's "LED strip toggle" (`TgLedRow`):
 * - Track: `4.6em × 2.0em` dark housing (`#1d1f26`) with subtle border and recessed shade.
 * - 5 staggered LEDs (`0.38em` each): light up left→right (`70ms` stagger) as the knob slides ON,
 *   and extinguish right→left (`50ms` stagger) when turning OFF.
 * - Knob: `1.64em` metallic sphere (`#ffffff → #c9ccd6` radial gradient at `35%, 30%`) sliding
 *   across over `450ms / speed` (`cubic-bezier(0.22, 1, 0.36, 1)`).
 * - Fully API 24+ (Android 9) safe — pure Compose `Canvas`.
 */
@Composable
fun LedStripSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    primaryColor: Color = LedPrimaryDefault,
    secondaryColor: Color = LedSecondaryDefault,
    baseSize: Dp = if (compact) 10.dp else 13.5.dp,
    speed: Float = 1f,
) {
    val safeSpeed = speed.coerceIn(0.5f, 2f)
    fun dur(ms: Int): Int = (ms / safeSpeed).toInt().coerceAtLeast(1)

    val density = LocalDensity.current
    val emPx = with(density) { baseSize.toPx() }
    val trackW = baseSize * 4.6f
    val trackH = baseSize * 2.0f

    val knobProgress = remember { Animatable(if (checked) 1f else 0f) }
    val leds = remember { List(LED_COUNT) { Animatable(if (checked) 1f else 0f) } }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(checked, safeSpeed) {
        val target = if (checked) 1f else 0f
        if (!initialized) {
            initialized = true
            knobProgress.snapTo(target)
            leds.forEach { it.snapTo(target) }
            return@LaunchedEffect
        }
        launch {
            knobProgress.animateTo(target, tween(dur(450), easing = EaseLedSlide))
        }
        leds.forEachIndexed { i, anim ->
            val delayMs = if (checked) i * 70 else (LED_COUNT - 1 - i) * 50
            launch {
                if (delayMs > 0) delay(dur(delayMs).toLong())
                anim.animateTo(target, tween(dur(150), easing = EaseLedGlow))
            }
        }
    }

    val minTouch = if (compact) 36.dp else 44.dp

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = trackW, minHeight = minTouch)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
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

            // Dark track housing (#1d1f26)
            drawRoundRect(
                color = LedTrackColor.copy(alpha = alphaMult),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
            )
            // Subtle recessed top inner shadow
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.52f * alphaMult),
                    0.45f to Color.Transparent,
                ),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
            )
            // Outer rim highlight (rgba(255,255,255,0.06))
            drawRoundRect(
                color = Color.White.copy(alpha = 0.08f * alphaMult),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
                style = Stroke(width = 1.dp.toPx()),
            )

            // 5 staggered LEDs across inset 0.55em .. (w - 0.55em)
            val ledInset = emPx * 0.55f
            val ledR = emPx * 0.19f
            val span = (w - ledInset * 2f - ledR * 2f).coerceAtLeast(1f)
            val cy = h * 0.5f
            for (i in 0 until LED_COUNT) {
                val frac = i.toFloat() / (LED_COUNT - 1).toFloat()
                val lx = ledInset + ledR + span * frac
                val lc = Offset(lx, cy)
                val lit = leds[i].value
                if (lit > 0.01f) {
                    // Outer neon blue glow (0 0 .7em c1)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.58f * lit * alphaMult),
                                primaryColor.copy(alpha = 0.16f * lit * alphaMult),
                                Color.Transparent,
                            ),
                            center = lc,
                            radius = emPx * 0.72f,
                        ),
                        radius = emPx * 0.72f,
                        center = lc,
                    )
                    // Tight core halo (0 0 .3em c1)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(primaryColor.copy(alpha = 0.90f * lit * alphaMult), Color.Transparent),
                            center = lc,
                            radius = emPx * 0.36f,
                        ),
                        radius = emPx * 0.36f,
                        center = lc,
                    )
                }
                drawCircle(
                    color = lerp(LedOffColor, secondaryColor, lit).copy(alpha = alphaMult),
                    radius = ledR,
                    center = lc,
                )
            }

            // Sliding metallic sphere knob (1.64em, left 0.18em -> 100% - 1.82em)
            val knobD = emPx * 1.64f
            val knobR = knobD * 0.5f
            val pad = emPx * 0.18f
            val travel = (w - knobD - pad * 2f).coerceAtLeast(0f)
            val kx = pad + knobR + knobProgress.value * travel
            val kc = Offset(kx, cy)

            // Soft drop shadow under knob
            drawCircle(
                color = Color.Black.copy(alpha = 0.55f * alphaMult),
                radius = knobR,
                center = Offset(kx, cy + emPx * 0.10f),
            )
            // Metallic radial gradient (#ffffff at 35%, 30% -> #c9ccd6)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = alphaMult),
                        LedKnobEdge.copy(alpha = alphaMult),
                    ),
                    center = Offset(kx - knobR * 0.30f, cy - knobR * 0.40f),
                    radius = knobR * 1.45f,
                ),
                radius = knobR,
                center = kc,
            )
        }
    }
}
