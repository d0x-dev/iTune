/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * RubberSegment physics and clip-reveal architecture adapted from React Bits'
 * RubberSegment component.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt

private val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private const val DILATE_MS = 190f
private const val HANDOFF_MS = 105f
private const val FLICK_VELOCITY_DP_S = 110f
private const val MAX_VELOCITY_PX_S = 6000f
private const val DEADZONE_DP = 4f
private const val SLOP_DP = 10f
private const val RUBBER_FACTOR = 0.55f

private fun clampF(v: Float, lo: Float, hi: Float): Float = v.coerceIn(lo, hi)

private fun rubberOver(over: Float, dim: Float): Float =
    (over * dim * RUBBER_FACTOR) / (dim + RUBBER_FACTOR * abs(over))

private fun projectVelocity(vPxPerSec: Float, glide: Float): Float {
    val d = (1f - 0.1f * 0.05.pow((glide / 100f).toDouble())).toFloat()
    return ((vPxPerSec / 1000f) * d) / (1f - d).coerceAtLeast(0.001f)
}

private fun velocityFromHistory(history: List<Pair<Long, Float>>, nowMs: Long): Float {
    val recent = history.filter { (t, _) -> nowMs - t <= 100L }
    if (recent.size < 2) return 0f
    val (t0, x0) = recent.first()
    val (t1, x1) = recent.last()
    val dt = t1 - t0
    return if (dt >= 8L) ((x1 - x0) / dt) * 1000f else 0f
}

private fun nearestSlotIndex(count: Int, slotW: Float, xCenter: Float): Int {
    if (count <= 1) return 0
    var best = 0
    var bestDist = Float.MAX_VALUE
    for (i in 0 until count) {
        val c = slotW * (i + 0.5f)
        val d = abs(c - xCenter)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

/**
 * Jetpack Compose port of React Bits' `<RubberSegment />`:
 * - Two-phase tap stretch: dilates across old and new slots (190ms EaseOut) then hands off
 *   at 105ms to a critically damped spring with subtle trailing-edge squash overshoot and relax.
 * - Dual-layer clip reveal: active labels sit inside the moving rubber thumb mask drawn via
 *   `drawWithContent` + reused `Path` so text wipes cleanly with zero per-frame recomposition.
 * - Grabbable, draggable, flickable thumb with rubber-band resistance at track edges.
 */
@Composable
fun RubberSegment(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trackColor: Color = Color(0xFF1C1C1E),
    thumbColor: Color = Color(0xFFFAFAFA),
    textColor: Color = Color(0xFFFAFAFA),
    activeTextColor: Color = Color(0xFF18181B),
    borderColor: Color? = null,
    borderWidth: Dp = 0.5.dp,
    height: Dp = 40.dp,
    radius: Dp = 13.dp,
    inset: Dp = 4.dp,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    activeFontWeight: FontWeight = FontWeight.SemiBold,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = (-0.15).sp,
    stretch: Float = 100f,
    squash: Dp = 3.dp,
    speed: Float = 1f,
    glide: Float = 75f,
    draggable: Boolean = true,
    enabled: Boolean = true,
) {
    RubberSegmentBase(
        count = items.size,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        trackColor = trackColor,
        thumbColor = thumbColor,
        borderColor = borderColor,
        borderWidth = borderWidth,
        height = height,
        radius = radius,
        inset = inset,
        stretch = stretch,
        squash = squash,
        speed = speed,
        glide = glide,
        draggable = draggable,
        enabled = enabled,
    ) { index, isActiveCopy ->
        Text(
            text = items[index],
            color = if (isActiveCopy) activeTextColor else textColor.copy(alpha = 0.70f),
            fontSize = fontSize,
            fontWeight = if (isActiveCopy) activeFontWeight else fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Custom-content variant of [RubberSegment] for callers that need icons or custom layout
 * revealed seamlessly inside the rubber thumb.
 */
@Composable
fun RubberSegmentBase(
    count: Int,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trackColor: Color = Color(0xFF1C1C1E),
    thumbColor: Color = Color(0xFFFAFAFA),
    borderColor: Color? = null,
    borderWidth: Dp = 0.5.dp,
    height: Dp = 40.dp,
    radius: Dp = 13.dp,
    inset: Dp = 4.dp,
    stretch: Float = 100f,
    squash: Dp = 3.dp,
    speed: Float = 1f,
    glide: Float = 75f,
    draggable: Boolean = true,
    enabled: Boolean = true,
    slotContent: @Composable (index: Int, isActiveCopy: Boolean) -> Unit,
) {
    if (count <= 0) return

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelected by rememberUpdatedState(selectedIndex)

    val safeSpeed = speed.coerceAtLeast(0.1f)
    val thumbRadius = (radius - inset).coerceAtLeast(0.dp)
    val thumbRadiusPx = with(density) { thumbRadius.toPx() }
    val squashPx = with(density) { squash.toPx() }
    val deadzonePx = with(density) { DEADZONE_DP.dp.toPx() }
    val slopPx = with(density) { SLOP_DP.dp.toPx() }
    val flickPxPerSec = with(density) { FLICK_VELOCITY_DP_S.dp.toPx() }

    val edgeL = remember { Animatable(0f) }
    val edgeR = remember { Animatable(0f) }
    val thumbPath = remember { Path() }
    var committed by remember { mutableIntStateOf(selectedIndex) }
    var pressedSlot by remember { mutableIntStateOf(-1) }
    var animJob by remember { mutableStateOf<Job?>(null) }
    val dragging = remember { booleanArrayOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(radius))
            .background(trackColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(borderWidth, borderColor, RoundedCornerShape(radius))
                } else {
                    Modifier
                },
            )
            .padding(inset),
    ) {
        val innerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val slotWidthPx = innerWidthPx / count.toFloat()

        fun slotLeft(i: Int) = slotWidthPx * i
        fun slotRight(i: Int) = slotWidthPx * (i + 1)

        fun launchLand(
            to: Int,
            releaseVelocity: Float?,
            flick: Boolean,
            withSquash: Boolean,
        ) {
            val targetL = slotLeft(to)
            val targetR = slotRight(to)
            val dir = sign(((targetL + targetR) * 0.5f) - ((edgeL.value + edgeR.value) * 0.5f)).let {
                if (it == 0f) 1f else it
            }
            val lead = if (dir > 0f) edgeR else edgeL
            val leadTo = if (dir > 0f) targetR else targetL
            val trail = if (dir > 0f) edgeL else edgeR
            val trailTo = if (dir > 0f) targetL else targetR

            val leadVel = clampF(releaseVelocity ?: lead.velocity, -MAX_VELOCITY_PX_S, MAX_VELOCITY_PX_S)
            val trailVel = clampF(releaseVelocity ?: trail.velocity, -MAX_VELOCITY_PX_S, MAX_VELOCITY_PX_S)

            val leadSpec = if (flick) {
                spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow * safeSpeed * safeSpeed)
            } else {
                spring<Float>(dampingRatio = 1.0f, stiffness = 420f * safeSpeed * safeSpeed)
            }
            val trailSpec = spring<Float>(dampingRatio = 1.0f, stiffness = 420f * safeSpeed * safeSpeed)
            val relaxSpec = spring<Float>(dampingRatio = 1.0f, stiffness = 780f * safeSpeed * safeSpeed)

            animJob?.cancel()
            animJob = scope.launch {
                launch {
                    lead.animateTo(leadTo, animationSpec = leadSpec, initialVelocity = leadVel)
                }
                if (!withSquash || squashPx <= 0f) {
                    trail.animateTo(trailTo, animationSpec = trailSpec, initialVelocity = trailVel)
                } else {
                    trail.animateTo(
                        targetValue = trailTo + dir * squashPx,
                        animationSpec = trailSpec,
                        initialVelocity = trailVel,
                    )
                    trail.animateTo(trailTo, animationSpec = relaxSpec)
                }
            }
        }

        fun launchTravel(from: Int, to: Int) {
            if (to !in 0 until count) return
            val targetL = slotLeft(to)
            val targetR = slotRight(to)
            if (from !in 0 until count) {
                animJob?.cancel()
                animJob = scope.launch {
                    edgeL.snapTo(targetL)
                    edgeR.snapTo(targetR)
                }
                return
            }
            val fromL = slotLeft(from)
            val fromR = slotRight(from)
            val u = stretch / (100f * sqrt(max(1, abs(to - from)).toFloat()))
            val dilateL = targetL + (min(fromL, targetL) - targetL) * u
            val dilateR = targetR + (max(fromR, targetR) - targetR) * u
            val dilateDuration = (DILATE_MS / safeSpeed).toInt().coerceAtLeast(16)
            val handoffDelay = (HANDOFF_MS / safeSpeed).toLong().coerceAtLeast(8L)

            animJob?.cancel()
            animJob = scope.launch {
                val tweenSpec = tween<Float>(durationMillis = dilateDuration, easing = EaseOut)
                val lJob = launch { edgeL.animateTo(dilateL, animationSpec = tweenSpec) }
                val rJob = launch { edgeR.animateTo(dilateR, animationSpec = tweenSpec) }
                delay(handoffDelay)
                lJob.cancel()
                rJob.cancel()
                launchLand(to, releaseVelocity = null, flick = false, withSquash = true)
            }
        }

        fun commitSlot(to: Int) {
            val from = committed
            committed = to
            if (to != currentSelected) {
                currentOnSelect(to)
            }
            if (from != to) {
                launchTravel(from, to)
            }
        }

        LaunchedEffect(selectedIndex, innerWidthPx, count) {
            if (dragging[0]) return@LaunchedEffect
            if (selectedIndex !in 0 until count) {
                animJob?.cancel()
                committed = -1
                edgeL.snapTo(0f)
                edgeR.snapTo(0f)
                return@LaunchedEffect
            }
            val targetL = slotLeft(selectedIndex)
            val targetR = slotRight(selectedIndex)
            if (committed !in 0 until count || (edgeR.value - edgeL.value) <= 0.5f) {
                committed = selectedIndex
                edgeL.snapTo(targetL)
                edgeR.snapTo(targetR)
            } else if (selectedIndex != committed) {
                val prev = committed
                committed = selectedIndex
                launchTravel(prev, selectedIndex)
            } else if (animJob?.isActive != true) {
                edgeL.snapTo(targetL)
                edgeR.snapTo(targetR)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count, innerWidthPx, draggable, enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        val startSlot = (startX / slotWidthPx).toInt().coerceIn(0, count - 1)
                        val onThumb = draggable && committed in 0 until count &&
                            startX >= edgeL.value && startX <= edgeR.value

                        val history = ArrayDeque<Pair<Long, Float>>(8)
                        history.addLast(down.uptimeMillis to startX)
                        var liveDrag = false
                        var grabOffset = 0f
                        var grabbedW = slotWidthPx

                        if (onThumb) {
                            animJob?.cancel()
                        } else {
                            pressedSlot = startSlot
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    val endX = change.position.x
                                    dragging[0] = false
                                    pressedSlot = -1
                                    if (!liveDrag) {
                                        if (abs(endX - startX) <= slopPx && startSlot != committed) {
                                            commitSlot(startSlot)
                                        } else if (onThumb && committed in 0 until count) {
                                            launchLand(committed, null, flick = false, withSquash = false)
                                        }
                                    } else {
                                        val v = velocityFromHistory(history.toList(), change.uptimeMillis)
                                        val flick = abs(v) > flickPxPerSec
                                        val projectedCenter = (edgeL.value + edgeR.value) * 0.5f + projectVelocity(v, glide)
                                        var to = nearestSlotIndex(count, slotWidthPx, projectedCenter)
                                        if (flick && to == committed) {
                                            to = (to + sign(v).toInt()).coerceIn(0, count - 1)
                                        }
                                        committed = to
                                        if (to != currentSelected) {
                                            currentOnSelect(to)
                                        }
                                        launchLand(to, v, flick = flick, withSquash = flick)
                                    }
                                    break
                                }

                                val x = change.position.x
                                history.addLast(change.uptimeMillis to x)
                                if (history.size > 8) history.removeFirst()

                                if (onThumb) {
                                    if (!liveDrag && abs(x - startX) >= deadzonePx) {
                                        liveDrag = true
                                        dragging[0] = true
                                        grabOffset = startX - edgeL.value
                                        grabbedW = (edgeR.value - edgeL.value).coerceAtLeast(slotWidthPx * 0.5f)
                                    }
                                    if (liveDrag) {
                                        change.consume()
                                        val desiredL = x - grabOffset
                                        val maxL = (innerWidthPx - grabbedW).coerceAtLeast(0f)
                                        val newL: Float
                                        val newR: Float
                                        when {
                                            desiredL < 0f -> {
                                                newL = 0f
                                                newR = grabbedW - rubberOver(-desiredL, grabbedW)
                                            }
                                            desiredL > maxL -> {
                                                newR = innerWidthPx
                                                newL = maxL + rubberOver(desiredL - maxL, grabbedW)
                                            }
                                            else -> {
                                                newL = desiredL
                                                newR = desiredL + grabbedW
                                            }
                                        }
                                        scope.launch {
                                            edgeL.snapTo(newL)
                                            edgeR.snapTo(newR)
                                        }
                                    }
                                } else if (abs(change.positionChange().x) > slopPx * 2f) {
                                    pressedSlot = -1
                                }
                            }
                        } finally {
                            dragging[0] = false
                            pressedSlot = -1
                        }
                    }
                },
        ) {
            // Layer 1: Idle labels behind the rubber thumb
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 0 until count) {
                    val isPressed = pressedSlot == i && i != selectedIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val s = if (isPressed) 0.96f else 1f
                                scaleX = s
                                scaleY = s
                            }
                            .semantics {
                                role = Role.RadioButton
                                selected = i == selectedIndex
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        slotContent(i, false)
                    }
                }
            }

            // Layer 2: Rubber thumb surface + active label copy masked by live [edgeL..edgeR] rounded clip
            if (selectedIndex in 0 until count) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            val l = edgeL.value.coerceIn(0f, size.width)
                            val r = edgeR.value.coerceIn(l, size.width)
                            val w = r - l
                            if (w > 0.5f) {
                                val rad = min(thumbRadiusPx, min(w, size.height) * 0.5f).coerceAtLeast(0f)
                                thumbPath.reset()
                                thumbPath.addRoundRect(RoundRect(l, 0f, r, size.height, CornerRadius(rad, rad)))
                                clipPath(thumbPath) {
                                    drawRect(thumbColor)
                                    this@drawWithContent.drawContent()
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (i in 0 until count) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            slotContent(i, true)
                        }
                    }
                }
            }
        }
    }
}
