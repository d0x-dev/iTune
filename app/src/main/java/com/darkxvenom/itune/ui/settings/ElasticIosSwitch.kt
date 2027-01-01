/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * "Elastic iOS toggle" (TgIos / uv-ti) design & timings adapted from
 * AIMRAN Library for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val ElasticBlueDefault = Color(0xFF0071E3)      // #0071e3
private val ElasticHighlightDefault = Color(0xFF8EC5FF) // #8ec5ff
private val ElasticTrackOff = Color(0x33FFFFFF)         // ~18–20% fg in dark mode
private val EaseTrack = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val EaseElastic = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/**
 * Jetpack Compose port of AIMRAN Library's "Elastic iOS toggle" (`TgIos`):
 * - Track: `3.2em × 1.9em`, off = translucent grey, on = `#0071e3` (`300ms / speed`).
 * - Thumb: `1.6em × 1.6em` white pill (`0.15em` inset), stretching to `2.1em` while pressed
 *   (anchored left when OFF, anchored right when ON) and springing back with
 *   `cubic-bezier(0.34, 1.56, 0.64, 1)` over `350ms / speed`.
 * - Fully API 24+ (Android 9) safe — pure Compose `Canvas`, zero shader dependencies.
 */
@Composable
fun ElasticIosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    primaryColor: Color = ElasticBlueDefault,
    secondaryColor: Color = ElasticHighlightDefault,
    baseSize: Dp = if (compact) 12.5.dp else 16.dp,
    speed: Float = 1f,
) {
    val safeSpeed = speed.coerceIn(0.5f, 2f)
    fun dur(ms: Int): Int = (ms / safeSpeed).toInt().coerceAtLeast(1)

    val density = LocalDensity.current
    val emPx = with(density) { baseSize.toPx() }
    val trackW = baseSize * 3.2f
    val trackH = baseSize * 1.9f

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val stretched = isPressed && enabled

    val trackColor by animateColorAsState(
        targetValue = if (checked) primaryColor else ElasticTrackOff,
        animationSpec = tween(dur(300), easing = EaseTrack),
        label = "elasticIosTrack",
    )
    val thumbWidthEm by animateFloatAsState(
        targetValue = if (stretched) 2.1f else 1.6f,
        animationSpec = tween(dur(350), easing = EaseElastic),
        label = "elasticIosWidth",
    )
    // CSS: off = 0.15em, on = 3.2 - 1.75 = 1.45em, on+active = 3.2 - 2.25 = 0.95em
    val targetLeftEm = when {
        checked && stretched -> 3.2f - 2.25f
        checked -> 3.2f - 1.75f
        else -> 0.15f
    }
    val thumbLeftEm by animateFloatAsState(
        targetValue = targetLeftEm,
        animationSpec = tween(dur(350), easing = EaseElastic),
        label = "elasticIosLeft",
    )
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

            // Track background
            drawRoundRect(
                color = trackColor.copy(alpha = trackColor.alpha * alphaMult),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
            )

            // Subtle top highlight wash in secondary color (#8ec5ff) when ON
            if (checked) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to secondaryColor.copy(alpha = 0.30f * alphaMult),
                        0.45f to Color.Transparent,
                    ),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(trackR, trackR),
                )
            }

            // Soft inner border
            drawRoundRect(
                color = Color.White.copy(alpha = (if (checked) 0.18f else 0.14f) * alphaMult),
                size = Size(w, h),
                cornerRadius = CornerRadius(trackR, trackR),
                style = Stroke(width = 0.6.dp.toPx()),
            )

            // Thumb geometry
            val padPx = emPx * 0.15f
            val thumbHPx = emPx * 1.6f
            val thumbWPx = emPx * thumbWidthEm
            val thumbLeftPx = emPx * thumbLeftEm
            val thumbR = thumbHPx * 0.5f

            // Soft drop shadow (0 2px 6px rgba(0,0,0,0.25))
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.25f * alphaMult),
                topLeft = Offset(thumbLeftPx, padPx + 2.dp.toPx()),
                size = Size(thumbWPx, thumbHPx),
                cornerRadius = CornerRadius(thumbR, thumbR),
            )

            // White elastic capsule thumb
            drawRoundRect(
                color = Color.White.copy(alpha = alphaMult),
                topLeft = Offset(thumbLeftPx, padPx),
                size = Size(thumbWPx, thumbHPx),
                cornerRadius = CornerRadius(thumbR, thumbR),
            )
        }
    }
}
