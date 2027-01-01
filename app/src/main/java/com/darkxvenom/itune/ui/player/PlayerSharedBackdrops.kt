/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.darkxvenom.itune.ui.welcome.WelcomeMeshBackground
import com.darkxvenom.itune.ui.welcome.sampleWelcomeAmbientFrame
import kotlin.math.PI

/**
 * Shared Dynamic (blurred artwork crossfade) backdrop used by Primary, Secondary,
 * and Flagship player styles.
 */
@Composable
internal fun PlayerDynamicArtworkBackground(
    artUrl: String?,
    blurScale: Float = 1.34f,
    alpha: Float = 0.95f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ambientRadius = maxOf(size.width, size.height)
            drawRect(Color(0xFF29262E))
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF48435D), Color(0xFF29262E)),
                    center = Offset(size.width * 0.80f, size.height * 0.20f),
                    radius = ambientRadius * 0.95f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF7D494F), Color.Transparent),
                    center = Offset(size.width * 0.20f, size.height * 0.80f),
                    radius = ambientRadius * 0.70f,
                ),
            )
        }

        Crossfade(
            targetState = artUrl,
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            label = "ambientBlurCrossfade",
            modifier = Modifier.fillMaxSize(),
        ) { url ->
            if (!url.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(url)
                        .size(Size(128, 128))
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(24.dp)
                        .graphicsLayer {
                            scaleX = blurScale
                            scaleY = blurScale
                            this.alpha = alpha
                        },
                )
            }
        }
    }
}

/**
 * Shared Static (7-keyframe Welcome mesh cycle) backdrop used by Primary, Secondary,
 * and Flagship player styles. Animated at 60/120 FPS without hardware RenderEffect stalls.
 */
@Composable
internal fun PlayerStaticMeshBackground(
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "playerMeshLoop")
    val colorProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 35_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "playerAmbientCycle",
    )
    val orbitPhaseA by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "playerDriftA",
    )
    val orbitPhaseB by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 21_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "playerDriftB",
    )

    val ambient = sampleWelcomeAmbientFrame(colorProgress)

    WelcomeMeshBackground(
        ambient = ambient,
        orbitPhaseA = orbitPhaseA,
        orbitPhaseB = orbitPhaseB,
        modifier = modifier.fillMaxSize(),
    )
}
