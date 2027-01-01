/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Bottom Navigation spring highlight, press scale, label folding, and scroll-minimize
 * behavior adapted from Animate UI (`@animate-ui/react/primitives/bottom-navigation`).
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darkxvenom.itune.R
import com.darkxvenom.itune.ui.artist.components.backdrop.Backdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.drawBackdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.effects.colorControls
import com.darkxvenom.itune.ui.artist.components.backdrop.highlight.Highlight
import com.darkxvenom.itune.ui.artist.components.backdrop.isRuntimeShaderSupported
import com.darkxvenom.itune.ui.artist.components.backdrop.shadow.Shadow
import com.darkxvenom.itune.ui.artist.haptics.Haptic
import com.darkxvenom.itune.ui.artist.haptics.rememberHaptics
import com.darkxvenom.itune.ui.theme.AppleMusicRed
import kotlin.math.roundToInt

// Exact Animate UI spring parameters:
// Highlight slide: stiffness 300, damping 30  -> dampingRatio = 30 / (2 * sqrt(300)) ≈ 0.866f
private val HighlightSpring = spring<Float>(dampingRatio = 0.866f, stiffness = 300f)

// Scroll minimize / restore: critically damped stiffness 300, damping 35 -> dampingRatio = 1.0f
private val MinimizeSpringFloat = spring<Float>(dampingRatio = 1f, stiffness = 300f)
private val MinimizeSpringDp = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 1f, stiffness = 300f)

private val AdaptiveDockTint = Color(0xDF16161A)
private val AdaptiveMutedPill = Color(0x28FFFFFF)
private val AdaptiveBorder = Color(0x1EFFFFFF)

/**
 * **Adaptive** navigation bar — faithful Jetpack Compose port of Animate UI's
 * `BottomNavigation` (`scrollBehavior="minimize"`):
 * - Single full-opacity highlight pill sliding between tabs (`stiffness 300, damping 30`).
 * - Items scale to `0.97f` while pressed.
 * - While scrolling down (`minimized = true`), dock shrinks from `62.dp` to `48.dp`, narrows
 *   horizontally, folds labels cleanly away (`0.1s` fade-out into subtle `4.dp` blur on API 31+;
 *   `0.2s` fade-in on expand), and the paired Search accessory shrinks in lockstep (`62.dp → 48.dp`).
 * - Tapping a tab while minimized grows the bar and moves the selection in one move.
 * - Pressing Search leaves the bar minimized.
 */
@Composable
fun AdaptiveNavBar(
    selectedTab: NavTab?,
    isSearchActive: Boolean = false,
    showLabels: Boolean = true,
    minimized: Boolean = false,
    onTabSelected: (NavTab) -> Unit,
    onSearchClick: () -> Unit,
    liquidGlassBackdrop: Backdrop? = null,
    includeNavigationBarPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val tabCount = 4
    val shaderOk = liquidGlassBackdrop != null && isRuntimeShaderSupported()
    // Exact Animate UI rule: pressing/focusing the Search accessory leaves the bar minimized
    val effectiveMinimized = minimized

    // Scroll-driven size & condensation springs (stiffness 300, damping 35 -> critically damped)
    val dockHeight by animateDpAsState(
        targetValue = if (effectiveMinimized) 48.dp else 62.dp,
        animationSpec = MinimizeSpringDp,
        label = "adaptiveDockHeight",
    )
    val accessorySize by animateDpAsState(
        targetValue = if (effectiveMinimized) 48.dp else 62.dp,
        animationSpec = MinimizeSpringDp,
        label = "adaptiveAccessorySize",
    )
    // Exact Animate UI item width: 78dp (4.875rem) expanded -> 48dp (size-12) minimized
    val dockMaxWidth by animateDpAsState(
        targetValue = if (effectiveMinimized) (48.dp * tabCount + 8.dp) else (78.dp * tabCount + 8.dp),
        animationSpec = MinimizeSpringDp,
        label = "adaptiveDockWidth",
    )
    val containerHeight by animateDpAsState(
        targetValue = if (effectiveMinimized) 56.dp else 70.dp,
        animationSpec = MinimizeSpringDp,
        label = "adaptiveContainerHeight",
    )
    val labelFold by animateFloatAsState(
        targetValue = if (!effectiveMinimized && showLabels) 1f else 0f,
        animationSpec = MinimizeSpringFloat,
        label = "adaptiveLabelFold",
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (!effectiveMinimized && showLabels) 1f else 0f,
        animationSpec = tween(durationMillis = if (effectiveMinimized) 100 else 200),
        label = "adaptiveLabelAlpha",
    )
    val highlightIndex by animateFloatAsState(
        targetValue = (selectedTab?.ordinal ?: 0).toFloat(),
        animationSpec = HighlightSpring,
        label = "adaptiveHighlightIndex",
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = if (isSearchActive || selectedTab == null) 0f else 1f,
        animationSpec = tween(160),
        label = "adaptiveHighlightAlpha",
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

    val searchIconTint by animateColorAsState(
        targetValue = if (isSearchActive) AppleMusicRed else Color.White.copy(alpha = 0.92f),
        animationSpec = tween(180),
        label = "adaptiveSearchTint",
    )
    val dockShape = RoundedCornerShape(percent = 50)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(bottom = 4.dp, start = 14.dp, end = 14.dp)
            .height(containerHeight),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Main pill dock with single sliding highlight surface
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .width(dockMaxWidth)
                    .height(dockHeight)
                .then(
                    if (shaderOk && liquidGlassBackdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = liquidGlassBackdrop,
                            shape = { dockShape },
                            effects = { colorControls(saturation = 1.32f, brightness = 0.02f) },
                            highlight = { Highlight.Default.copy(alpha = 0.65f) },
                            shadow = { Shadow(alpha = 0.42f) },
                            onDrawSurface = { drawRect(AdaptiveDockTint.copy(alpha = 0.72f)) },
                        )
                    } else {
                        Modifier
                            .shadow(
                                elevation = 14.dp,
                                shape = dockShape,
                                ambientColor = Color.Black.copy(alpha = 0.75f),
                                spotColor = Color.Black.copy(alpha = 0.85f),
                            )
                            .clip(dockShape)
                            .background(AdaptiveDockTint)
                    },
                )
                .border(0.85.dp, AdaptiveBorder, dockShape)
                .padding(4.dp),
        ) {
            val slotW = (maxWidth / tabCount).coerceAtLeast(1.dp)
            val slotWPx = with(androidx.compose.ui.platform.LocalDensity.current) { slotW.toPx() }

            // Single sliding highlight pill (BottomNavigationHighlight)
            if (highlightAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((highlightIndex * slotWPx).roundToInt(), 0) }
                        .width(slotW)
                        .fillMaxHeight()
                        .graphicsLayer { alpha = highlightAlpha }
                        .clip(dockShape)
                        .background(AdaptiveMutedPill),
                )
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabMeta.forEachIndexed { idx, (label, iconRes) ->
                    val isSelected = !isSearchActive && selectedTab?.ordinal == idx
                    AdaptiveTabItem(
                        label = label,
                        iconRes = iconRes,
                        selected = isSelected,
                        showLabels = showLabels,
                        labelFold = labelFold,
                        labelAlpha = labelAlpha,
                        onClick = {
                            haptics.play(Haptic.Tap)
                            onTabSelected(NavTab.entries[idx])
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }

        // Paired Search accessory (shrinks in lockstep; pressing leaves bar minimized)
        val searchInteraction = remember { MutableInteractionSource() }
        val searchPressed by searchInteraction.collectIsPressedAsState()
        val searchScale by animateFloatAsState(
            targetValue = if (searchPressed) 0.97f else 1f,
            animationSpec = HighlightSpring,
            label = "adaptiveSearchScale",
        )
        Box(
            modifier = Modifier
                .size(accessorySize)
                .graphicsLayer {
                    scaleX = searchScale
                    scaleY = searchScale
                }
                .then(
                    if (shaderOk && liquidGlassBackdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = liquidGlassBackdrop,
                            shape = { CircleShape },
                            effects = { colorControls(saturation = 1.32f, brightness = 0.02f) },
                            highlight = { Highlight.Default.copy(alpha = 0.65f) },
                            shadow = { Shadow(alpha = 0.42f) },
                            onDrawSurface = { drawRect(AdaptiveDockTint.copy(alpha = 0.72f)) },
                        )
                    } else {
                        Modifier
                            .shadow(
                                elevation = 14.dp,
                                shape = CircleShape,
                                ambientColor = Color.Black.copy(alpha = 0.75f),
                                spotColor = Color.Black.copy(alpha = 0.85f),
                            )
                            .clip(CircleShape)
                            .background(AdaptiveDockTint)
                    },
                )
                .border(
                    width = if (isSearchActive) 1.dp else 0.85.dp,
                    color = if (isSearchActive) AppleMusicRed.copy(alpha = 0.65f) else AdaptiveBorder,
                    shape = CircleShape,
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = searchInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptics.play(Haptic.Tap)
                        onSearchClick()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_nav_search),
                contentDescription = stringResource(R.string.ui_search),
                tint = searchIconTint,
                modifier = Modifier.size(if (effectiveMinimized) 20.dp else 22.dp),
            )
        }
        }
    }
}

@Composable
private fun AdaptiveTabItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    showLabels: Boolean,
    labelFold: Float,
    labelAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = HighlightSpring,
        label = "adaptiveItemScale",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.68f),
        animationSpec = tween(160),
        label = "adaptiveItemTint",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(percent = 50))
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
        if (showLabels && labelFold > 0.01f) {
            val blurDp = ((1f - labelAlpha) * 4f).dp
            Box(
                modifier = Modifier
                    .height(17.dp * labelFold)
                    .graphicsLayer { alpha = labelAlpha }
                    .then(
                        if (blurDp > 0.3.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(blurDp)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                @Suppress("DEPRECATION")
                Text(
                    text = label,
                    color = tint,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                )
            }
        }
    }
}
