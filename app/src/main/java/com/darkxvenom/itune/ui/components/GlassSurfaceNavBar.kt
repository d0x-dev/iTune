/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * GlassSurface / GlassLens optical rim, elastic press, and dragging-lens physics
 * adapted from React Bits' `<GlassSurface />` component for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.darkxvenom.itune.R
import com.darkxvenom.itune.ui.artist.components.backdrop.Backdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.backdrops.layerBackdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.backdrops.rememberCombinedBackdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.backdrops.rememberLayerBackdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.drawBackdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.effects.colorControls
import com.darkxvenom.itune.ui.artist.components.backdrop.effects.lens
import com.darkxvenom.itune.ui.artist.components.backdrop.highlight.Highlight
import com.darkxvenom.itune.ui.artist.components.backdrop.isRuntimeShaderSupported
import com.darkxvenom.itune.ui.artist.components.backdrop.shadow.Shadow
import com.darkxvenom.itune.ui.artist.haptics.Haptic
import com.darkxvenom.itune.ui.artist.haptics.rememberHaptics
import com.darkxvenom.itune.ui.theme.AppleMusicRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private const val GLASS_RUBBER = 0.55f

private fun glassRubber(over: Float, dim: Float): Float =
    (over * dim * GLASS_RUBBER) / (dim + GLASS_RUBBER * abs(over))

/**
 * Reusable `<GlassSurface />` container in Jetpack Compose:
 * - Optical refraction, color controls, rim gleam, and drop shadow on API 33+ when a [Backdrop]
 *   is supplied.
 * - Clean frosted dual-edge specular glass fallback on API 24–32 (Android 9 safe).
 */
@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    tint: Color = Color(0x9E18181C),
    shineAlpha: Float = 1f,
    pressProgress: Float = 0f,
    refractionHeightDp: Float = 14f,
    refractionAmountDp: Float = 24f,
    dispersion: Boolean = true,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val shaderOk = backdrop != null && isRuntimeShaderSupported()
    val refH = with(density) { refractionHeightDp.dp.toPx() }
    val refA = with(density) { refractionAmountDp.dp.toPx() }

    val rimBrush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = (0.42f + 0.20f * pressProgress) * shineAlpha),
        0.35f to Color.White.copy(alpha = 0.14f * shineAlpha),
        0.70f to Color.White.copy(alpha = 0.08f * shineAlpha),
        1f to Color.White.copy(alpha = (0.28f + 0.14f * pressProgress) * shineAlpha),
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                val swell = 1f + 0.018f * pressProgress
                scaleX = swell
                scaleY = 1f + 0.032f * pressProgress
            }
            .then(
                if (shaderOk && backdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            colorControls(saturation = 1.28f, brightness = 0.04f)
                            lens(
                                refractionHeight = refH,
                                refractionAmount = refA,
                                depthEffect = true,
                                chromaticAberration = dispersion,
                            )
                        },
                        highlight = { Highlight.Default.copy(alpha = 0.85f * shineAlpha) },
                        shadow = { Shadow(alpha = 0.45f) },
                        onDrawSurface = {
                            drawRect(tint.copy(alpha = (tint.alpha * 0.68f).coerceIn(0f, 1f)))
                            if (pressProgress > 0.01f) {
                                drawRect(Color.White.copy(alpha = 0.08f * pressProgress))
                            }
                        },
                    )
                } else {
                    Modifier
                        .shadow(
                            elevation = 16.dp,
                            shape = shape,
                            ambientColor = Color.Black.copy(alpha = 0.75f),
                            spotColor = Color.Black.copy(alpha = 0.85f),
                        )
                        .clip(shape)
                        .background(tint)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.16f * shineAlpha),
                                0.30f to Color.White.copy(alpha = 0.03f * shineAlpha),
                                0.75f to Color.Black.copy(alpha = 0.12f),
                                1f to Color.White.copy(alpha = 0.10f * shineAlpha),
                            ),
                        )
                },
            )
            .border(width = 0.85.dp, brush = rimBrush, shape = shape),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Optical `<GlassSurface />` + `<GlassLens />` floating navigation bar:
 * - Paired glass pill dock + circular glass search orb (like `<GlassGroup />`).
 * - Dual-layer masked `<GlassLens />` selection pill that glides elastically across tabs on tap
 *   and lifts into a clear magnifying glass lens when held or dragged, with rubber resistance at edges.
 */
@Composable
fun GlassSurfaceNavBar(
    selectedTab: NavTab?,
    isSearchActive: Boolean = false,
    showLabels: Boolean = true,
    onTabSelected: (NavTab) -> Unit,
    onSearchClick: () -> Unit,
    liquidGlassBackdrop: Backdrop? = null,
    includeNavigationBarPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    val dockHeight = 62.dp
    val inset = 4.dp
    val pillRadius = dockHeight / 2
    val lensRadius = (pillRadius - inset).coerceAtLeast(16.dp)
    val lensRadiusPx = with(density) { lensRadius.toPx() }
    val tabCount = 4

    val tabsBackdrop = rememberLayerBackdrop()
    val lensBackdrop = rememberCombinedBackdrop(liquidGlassBackdrop ?: tabsBackdrop, tabsBackdrop)
    val shaderOk = liquidGlassBackdrop != null && isRuntimeShaderSupported()

    var dockInnerWidthPx by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }
    var isDockPressed by remember { mutableStateOf(false) }
    var isSearchPressed by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedTab?.ordinal ?: 0) }

    val lensL = remember { Animatable(0f) }
    val lensR = remember { Animatable(0f) }
    val lensPath = remember { Path() }

    val lift by animateFloatAsState(
        targetValue = if (isHolding) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "glassLensLift",
    )
    val dockPress by animateFloatAsState(
        targetValue = if (isDockPressed || isHolding) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f),
        label = "glassDockPress",
    )
    val searchPress by animateFloatAsState(
        targetValue = if (isSearchPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "glassSearchPress",
    )
    val lensAlpha by animateFloatAsState(
        targetValue = if (isSearchActive || (selectedTab == null && !isHolding)) 0f else 1f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 500f),
        label = "glassLensAlpha",
    )

    val homeLabel = stringResource(R.string.nav_home)
    val newLabel = stringResource(R.string.ui_new)
    val radioLabel = stringResource(R.string.ui_radio)
    val libraryLabel = stringResource(R.string.ui_library)
    val tabMeta = remember(homeLabel, newLabel, radioLabel, libraryLabel) {
        listOf(
            homeLabel to R.drawable.ic_nav_home,
            newLabel to R.drawable.ic_nav_new,
            radioLabel to R.drawable.ic_nav_radio,
            libraryLabel to R.drawable.ic_nav_library,
        )
    }

    LaunchedEffect(selectedTab, dockInnerWidthPx) {
        if (dockInnerWidthPx <= 0f || isHolding) return@LaunchedEffect
        val idx = (selectedTab?.ordinal ?: hoveredIndex).coerceIn(0, tabCount - 1)
        hoveredIndex = idx
        val slotW = dockInnerWidthPx / tabCount
        val targetL = slotW * idx
        val targetR = slotW * (idx + 1)
        if ((lensR.value - lensL.value) <= 1f) {
            lensL.snapTo(targetL)
            lensR.snapTo(targetR)
        } else {
            // Subtle rubber-stretch glide toward the newly selected tab
            val dir = if (targetL >= lensL.value) 1f else -1f
            val lead = if (dir > 0f) lensR else lensL
            val trail = if (dir > 0f) lensL else lensR
            val leadTo = if (dir > 0f) targetR else targetL
            val trailTo = if (dir > 0f) targetL else targetR
            launch { lead.animateTo(leadTo, spring(dampingRatio = 0.80f, stiffness = 560f)) }
            launch { trail.animateTo(trailTo, spring(dampingRatio = 0.90f, stiffness = 360f)) }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(bottom = 4.dp, start = 14.dp, end = 14.dp)
            .height(dockHeight + 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Primary GlassSurface tab dock
        Box(
            modifier = Modifier
                .weight(1f)
                .height(dockHeight),
        ) {
            GlassSurface(
                shape = RoundedCornerShape(percent = 50),
                backdrop = liquidGlassBackdrop,
                tint = Color(0xAD18181C),
                pressProgress = dockPress,
                refractionHeightDp = 14f,
                refractionAmountDp = 26f,
                modifier = Modifier.fillMaxSize(),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inset)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val innerW = size.width.toFloat().coerceAtLeast(1f)
                                val slotW = innerW / tabCount
                                val startSlot = (down.position.x / slotW).toInt().coerceIn(0, tabCount - 1)
                                hoveredIndex = startSlot
                                isDockPressed = true

                                var dragActive = false
                                val holdJob = scope.launch {
                                    delay(180L)
                                    isHolding = true
                                    val cL = (down.position.x - slotW * 0.5f).coerceIn(0f, (innerW - slotW).coerceAtLeast(0f))
                                    launch { lensL.animateTo(cL, spring(dampingRatio = 0.82f, stiffness = 620f)) }
                                    launch { lensR.animateTo(cL + slotW, spring(dampingRatio = 0.82f, stiffness = 620f)) }
                                }

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            holdJob.cancel()
                                            val finalSlot = (change.position.x / slotW).toInt().coerceIn(0, tabCount - 1)
                                            hoveredIndex = finalSlot
                                            isHolding = false
                                            isDockPressed = false
                                            val tL = slotW * finalSlot
                                            val tR = slotW * (finalSlot + 1)
                                            scope.launch {
                                                launch { lensL.animateTo(tL, spring(dampingRatio = 0.78f, stiffness = 460f)) }
                                                launch { lensR.animateTo(tR, spring(dampingRatio = 0.78f, stiffness = 460f)) }
                                            }
                                            if (dragActive) {
                                                haptics.play(Haptic.Select)
                                            } else {
                                                haptics.play(Haptic.Tap)
                                            }
                                            currentOnTabSelected(NavTab.entries[finalSlot])
                                            change.consume()
                                            break
                                        }

                                        val x = change.position.x
                                        if (!dragActive && abs(x - down.position.x) > 10f) {
                                            holdJob.cancel()
                                            dragActive = true
                                            isHolding = true
                                        }
                                        if (dragActive || isHolding) {
                                            val rawL = x - slotW * 0.5f
                                            val maxL = (innerW - slotW).coerceAtLeast(0f)
                                            val newL: Float
                                            val newR: Float
                                            when {
                                                rawL < 0f -> {
                                                    newL = 0f
                                                    newR = slotW - glassRubber(-rawL, slotW)
                                                }
                                                rawL > maxL -> {
                                                    newR = innerW
                                                    newL = maxL + glassRubber(rawL - maxL, slotW)
                                                }
                                                else -> {
                                                    newL = rawL
                                                    newR = rawL + slotW
                                                }
                                            }
                                            hoveredIndex = (x / slotW).toInt().coerceIn(0, tabCount - 1)
                                            scope.launch {
                                                lensL.snapTo(newL)
                                                lensR.snapTo(newR)
                                            }
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    holdJob.cancel()
                                    isHolding = false
                                    isDockPressed = false
                                }
                            }
                        },
                ) {
                    val innerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    LaunchedEffect(innerWidthPx) {
                        dockInnerWidthPx = innerWidthPx
                    }

                    // Layer 1: Idle tabs (captured into tabsBackdrop so the magnifying lens refracts them)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (shaderOk) Modifier.layerBackdrop(tabsBackdrop) else Modifier),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tabMeta.forEach { (label, iconRes) ->
                            GlassNavTabSlot(
                                label = label,
                                iconRes = iconRes,
                                active = false,
                                showLabel = showLabels,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Layer 2: Magnifying GlassLens backing when held/dragged (API 33+ refraction)
                    if (shaderOk && lift > 0.01f && lensAlpha > 0.01f && dockInnerWidthPx > 0f) {
                        val curW = (lensR.value - lensL.value).coerceAtLeast(1f)
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(lensL.value.roundToInt(), 0) }
                                .width(with(density) { curW.toDp() })
                                .fillMaxHeight()
                                .zIndex(1f)
                                .graphicsLayer {
                                    alpha = lift * lensAlpha
                                    scaleX = 1f + 0.06f * lift
                                    scaleY = 1f + 0.14f * lift
                                }
                                .drawBackdrop(
                                    backdrop = lensBackdrop,
                                    shape = { RoundedCornerShape(percent = 50) },
                                    effects = {
                                        colorControls(saturation = 1.40f, brightness = 0.08f)
                                        lens(
                                            refractionHeight = with(density) { 15.dp.toPx() },
                                            refractionAmount = with(density) { 32.dp.toPx() },
                                            depthEffect = true,
                                            chromaticAberration = true,
                                        )
                                    },
                                    highlight = { Highlight.Default.copy(alpha = lift) },
                                    shadow = { Shadow(alpha = 0.5f * lift) },
                                    onDrawSurface = { drawRect(Color.White.copy(alpha = 0.08f * lift)) },
                                ),
                        )
                    }

                    // Layer 3: Clipped active GlassLens pill revealing active tab copy inside [lensL..lensR]
                    if (lensAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(2f)
                                .graphicsLayer { alpha = lensAlpha }
                                .drawWithContent {
                                    val l = lensL.value.coerceIn(0f, size.width)
                                    val r = lensR.value.coerceIn(l, size.width)
                                    val w = r - l
                                    if (w > 0.5f) {
                                        val rad = min(lensRadiusPx, min(w, size.height) * 0.5f).coerceAtLeast(0f)
                                        lensPath.reset()
                                        lensPath.addRoundRect(RoundRect(l, 0f, r, size.height, CornerRadius(rad, rad)))
                                        clipPath(lensPath) {
                                            // Resting frosted glass pill fades toward clear optical lens as user drags
                                            val restAlpha = (1f - lift * 0.65f).coerceIn(0.25f, 1f)
                                            drawRect(Color.White.copy(alpha = 0.16f * restAlpha))
                                            drawRect(
                                                Brush.verticalGradient(
                                                    0f to Color.White.copy(alpha = 0.30f * restAlpha + 0.16f * lift),
                                                    0.45f to Color.Transparent,
                                                    1f to Color.White.copy(alpha = 0.14f * restAlpha + 0.10f * lift),
                                                ),
                                            )
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            tabMeta.forEach { (label, iconRes) ->
                                GlassNavTabSlot(
                                    label = label,
                                    iconRes = iconRes,
                                    active = true,
                                    showLabel = showLabels,
                                    isHeld = isHolding,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Paired circular GlassSurface Search orb
        GlassSurface(
            shape = CircleShape,
            backdrop = liquidGlassBackdrop,
            tint = if (isSearchActive) Color(0xCC242429) else Color(0xAD18181C),
            pressProgress = searchPress,
            refractionHeightDp = 12f,
            refractionAmountDp = 22f,
            modifier = Modifier
                .size(dockHeight)
                .then(
                    if (isSearchActive) {
                        Modifier.border(1.dp, AppleMusicRed.copy(alpha = 0.65f), CircleShape)
                    } else {
                        Modifier
                    },
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isSearchPressed = true
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                isSearchPressed = false
                                break
                            }
                        }
                        isSearchPressed = false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    haptics.play(Haptic.Tap)
                    onSearchClick()
                },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_nav_search),
                    contentDescription = stringResource(R.string.ui_search),
                    tint = if (isSearchActive) AppleMusicRed else Color.White.copy(alpha = 0.94f),
                    modifier = Modifier.size(if (isSearchActive) 20.dp else 23.dp),
                )
                if (isSearchActive) {
                    Spacer(Modifier.height(1.dp))
                    @Suppress("DEPRECATION")
                    Text(
                        text = stringResource(R.string.ui_search),
                        color = AppleMusicRed,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassNavTabSlot(
    label: String,
    iconRes: Int,
    active: Boolean,
    showLabel: Boolean,
    isHeld: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tint = when {
        active && isHeld -> Color.White
        active -> AppleMusicRed
        else -> Color.White.copy(alpha = 0.78f)
    }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(if (showLabel) 21.dp else 23.dp),
            )
            if (showLabel) {
                Spacer(Modifier.height(2.dp))
                @Suppress("DEPRECATION")
                Text(
                    text = label,
                    color = tint,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                )
            }
        }
    }
}
