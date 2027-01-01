/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Liquid metaball SDF shader and cubic-bezier droplet physics adapted from
 * React Bits' `<GooeyNav />` component for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.components

import android.graphics.Paint as FrameworkPaint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darkxvenom.itune.R
import com.darkxvenom.itune.ui.artist.components.backdrop.Backdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.RuntimeShader
import com.darkxvenom.itune.ui.artist.components.backdrop.asComposeShader
import com.darkxvenom.itune.ui.artist.components.backdrop.drawBackdrop
import com.darkxvenom.itune.ui.artist.components.backdrop.effects.colorControls
import com.darkxvenom.itune.ui.artist.components.backdrop.highlight.Highlight
import com.darkxvenom.itune.ui.artist.components.backdrop.isRuntimeShaderSupported
import com.darkxvenom.itune.ui.artist.components.backdrop.shadow.Shadow
import com.darkxvenom.itune.ui.artist.haptics.Haptic
import com.darkxvenom.itune.ui.artist.haptics.rememberHaptics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val MAX_PILLS = 4
private const val MAX_DROPS = 16
private const val GOOEY_PARTICLE_COUNT = 14
private const val GOOEY_ANIMATION_MS = 600f
private const val GOOEY_TIME_VARIANCE_MS = 260f
private const val GOOEY_GOOEYNESS = 0.55f
private const val GOOEY_WOBBLE = 0.52f
private const val EMERGE_TIME_SEC = 0.09f
private const val ABSORB_TIME_SEC = 0.12f

private val MercuryPillColor = Color(0xFFF4F4F5)
private val MercuryActiveInk = Color(0xFF18161D)
private val MercuryIdleInk = Color(0x9EF4F4F5)
private val MercuryFrameTint = Color(0xB826232E)

private const val GOOEY_AGSL = """
uniform float4 uPills[4];
uniform float4 uDrops[16];
uniform float2 uTails[16];
uniform int uCount;
uniform float uSmooth;
uniform float3 uPillColor;
uniform float uShadow;

float sdPill(float2 p, float4 box) {
    float2 ext = max(box.zw, float2(0.0));
    float r = min(ext.x, ext.y);
    float2 q = abs(p - box.xy) - ext + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float sdCapsule(float2 p, float2 a, float2 b, float r) {
    float2 pa = p - a;
    float2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 0.0001), 0.0, 1.0);
    return length(pa - ba * h) - r;
}

float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / max(k, 0.001), 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float field(float2 p) {
    float d = 10000.0;
    for (int i = 0; i < 4; i++) {
        float4 pill = uPills[i];
        if (pill.z > 0.0) {
            d = smin(d, sdPill(p, pill), uSmooth);
        }
    }
    for (int i = 0; i < 16; i++) {
        if (i < uCount && uDrops[i].z > 0.0) {
            float4 drop = uDrops[i];
            float cd = sdCapsule(p, drop.xy, drop.xy - uTails[i], drop.z);
            if (cd < d + uSmooth) {
                d = smin(d, cd, uSmooth);
            }
        }
    }
    return d;
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord;
    float d = field(p);
    float aa = 1.15;
    float body = clamp(0.5 - d / aa, 0.0, 1.0);

    float dx = field(p + float2(1.0, 0.0)) - field(p - float2(1.0, 0.0));
    float dy = field(p + float2(0.0, 1.0)) - field(p - float2(0.0, 1.0));
    float gl = sqrt(dx * dx + dy * dy);
    float2 n = gl > 0.0001 ? float2(dx, dy) / gl : float2(0.0, 1.0);

    float rim = (1.0 - smoothstep(0.0, 1.8, -d)) * max(0.0, -n.y) * 0.28;
    float3 fill = mix(uPillColor, float3(1.0), rim) * (1.0 - 0.07 * max(0.0, n.y) * (1.0 - smoothstep(0.0, 7.0, -d)));

    float lifted = field(p - float2(0.0, 3.0));
    float shadow = (1.0 - smoothstep(-3.0, 10.0, lifted)) * uShadow * (1.0 - body);

    half4 outCol = half4(0.0, 0.0, 0.0, half(shadow));
    half4 bodyCol = half4(half3(fill * body), half(body));
    return bodyCol + outCol * half(1.0 - body);
}
"""

private data class GooeyPillState(
    var mass: Float = 0f,
    var scale: Float = 0f,
    var velocity: Float = 0f,
    var outgoing: Float = 0f,
)

private data class GooeyDrop(
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var mass: Float,
    val size: Float,
    var given: Float = 0f,
    val source: Int,
    var target: Int,
    val leaveSec: Float,
    var startSec: Float = 0f,
    var durationSec: Float = 0.5f,
    var x0: Float = 0f,
    var y0: Float = 0f,
    var x1: Float = 0f,
    var y1: Float = 0f,
    var x2: Float = 0f,
    var y2: Float = 0f,
    var x3: Float = 0f,
    var y3: Float = 0f,
    var emerged: Float = 0f,
    var absorbed: Float = 0f,
    var phase: Int = 0, // 0 = waiting, 1 = flying, 2 = absorbing
)

private data class PillShape(val cx: Float, val cy: Float, val hw: Float, val hh: Float)
private data class DropBlob(val x: Float, val y: Float, val r: Float, val tx: Float, val ty: Float)

private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

private fun travelEase(t: Float): Float {
    val x = clamp01(t)
    return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
}

private fun cubicBezier(a: Float, b: Float, c: Float, d: Float, t: Float): Float {
    val u = 1f - t
    return u * u * u * a + 3f * u * u * t * b + 3f * u * t * t * c + t * t * t * d
}

private class GooeyEngine(private val tabCount: Int) {
    val pills = mutableMapOf<Int, GooeyPillState>()
    val drops = mutableListOf<GooeyDrop>()
    val rects = Array(tabCount) { Rect.Zero }
    val pillData = FloatArray(MAX_PILLS * 4)
    val dropData = FloatArray(MAX_DROPS * 4)
    val tailData = FloatArray(MAX_DROPS * 2)
    val activeBoxes = mutableListOf<PillShape>()
    val activeBlobs = mutableListOf<DropBlob>()

    var target: Int = -1
    var spreadPx: Float = 96f
    var clockSec: Float = 0f
    var isAnimating: Boolean = false
    var activeDropCount: Int = 0
    var smoothPx: Float = 18f

    private fun pillOf(index: Int): GooeyPillState = pills.getOrPut(index) { GooeyPillState() }

    fun updateLayout(widthPx: Float, heightPx: Float, slotGapPx: Float) {
        if (widthPx <= 1f || heightPx <= 1f) return
        val totalGap = slotGapPx * (tabCount - 1)
        val slotW = ((widthPx - totalGap) / tabCount).coerceAtLeast(1f)
        for (i in 0 until tabCount) {
            val left = i * (slotW + slotGapPx)
            rects[i] = Rect(left, 0f, left + slotW, heightPx)
        }
        if (target >= 0 && drops.isEmpty()) {
            settle(target)
        } else {
            rebuildRenderBuffers()
        }
    }

    fun settle(index: Int) {
        pills.clear()
        drops.clear()
        target = index
        if (index in 0 until tabCount) {
            val p = pillOf(index)
            p.mass = 1f
            p.scale = 1f
            p.velocity = 0f
            p.outgoing = 0f
        }
        isAnimating = false
        rebuildRenderBuffers()
    }

    fun go(index: Int) {
        if (index == target) return
        if (index !in 0 until tabCount) {
            // Drain pills smoothly when Search becomes active
            val now = clockSec
            target = -1
            for (d in drops) {
                d.phase = 2
            }
            for ((from, state) in pills) {
                if (state.mass > 0.002f) {
                    emitDrain(from, now)
                }
            }
            isAnimating = true
            return
        }
        val rect = rects[index]
        if (rect.width <= 1f || target < 0 && pills.isEmpty()) {
            settle(index)
            return
        }
        val now = clockSec
        target = index
        pillOf(index)
        for (drop in drops) {
            drop.target = index
            if (drop.phase == 1) {
                plan(drop, index, now, fresh = false)
            } else if (drop.phase == 2) {
                drop.phase = 1
                drop.mass *= (1f - drop.absorbed)
                drop.absorbed = 0f
                plan(drop, index, now, fresh = false)
            }
        }
        val sources = pills.keys.toList()
        for (from in sources) {
            if (from != index) emit(from, index, now)
        }
        isAnimating = true
    }

    private fun emitDrain(from: Int, now: Float) {
        val source = pills[from] ?: return
        val rect = rects[from]
        val available = source.mass - source.outgoing
        if (available <= 0.002f) return
        source.outgoing += available
        val center = rect.center
        val count = min(MAX_DROPS - drops.size, 6).coerceAtLeast(1)
        val perMass = available / count
        for (i in 0 until count) {
            drops.add(
                GooeyDrop(
                    x = center.x + (Random.nextFloat() - 0.5f) * rect.width * 0.45f,
                    y = center.y + (Random.nextFloat() - 0.5f) * rect.height * 0.25f,
                    mass = perMass,
                    size = 0.72f + Random.nextFloat() * 0.35f,
                    source = from,
                    target = -1,
                    leaveSec = now + Random.nextFloat() * 0.06f,
                    emerged = 1f,
                    phase = 2,
                ),
            )
        }
    }

    private fun emit(from: Int, to: Int, now: Float) {
        val source = pills[from] ?: return
        val rect = rects[from]
        val available = source.mass - source.outgoing
        if (available <= 0.002f) return
        val room = MAX_DROPS - drops.size
        if (room <= 0) return
        val count = min(room, max(1, (GOOEY_PARTICLE_COUNT * available).roundToInt()))
        val windowSec = max(0.15f, GOOEY_ANIMATION_MS / 1000f) * 0.16f
        val massEach = available / count
        for (i in 0 until count) {
            source.outgoing += massEach
            drops.add(
                GooeyDrop(
                    x = rect.center.x + (Random.nextFloat() - 0.5f) * rect.width * 0.58f,
                    y = rect.center.y + (Random.nextFloat() - 0.5f) * rect.height * 0.28f,
                    mass = massEach,
                    size = 0.8f + Random.nextFloat() * 0.4f,
                    source = from,
                    target = to,
                    leaveSec = now + Random.nextFloat() * windowSec,
                ),
            )
        }
    }

    private fun plan(drop: GooeyDrop, index: Int, now: Float, fresh: Boolean) {
        if (index !in 0 until tabCount) return
        val rect = rects[index]
        val ex = rect.center.x + (Random.nextFloat() - 0.5f) * rect.width * 0.45f
        val ey = rect.center.y + (Random.nextFloat() - 0.5f) * rect.height * 0.2f
        val base = max(0.15f, GOOEY_ANIMATION_MS / 1000f)
        val variance = (Random.nextFloat() - 0.5f) * (GOOEY_TIME_VARIANCE_MS / 1000f)
        val duration = max(0.15f, base * (0.62f + Random.nextFloat() * 0.32f) + variance * 0.6f)
        val outAngle = Random.nextFloat() * (2f * PI.toFloat())
        val intoAngle = Random.nextFloat() * (2f * PI.toFloat())
        val burst = spreadPx * (0.68f + Random.nextFloat() * 0.55f)
        val swing = spreadPx * (0.50f + Random.nextFloat() * 0.50f)
        val carry = min(duration / 3f, 0.12f)
        drop.target = index
        drop.startSec = now
        drop.durationSec = duration
        drop.x0 = drop.x
        drop.y0 = drop.y
        drop.x1 = if (fresh) drop.x + cos(outAngle) * burst * 1.45f else drop.x + drop.vx * carry
        drop.y1 = if (fresh) drop.y + sin(outAngle) * burst * 0.95f else drop.y + drop.vy * carry
        drop.x2 = ex + cos(intoAngle) * swing * 1.35f
        drop.y2 = ey + sin(intoAngle) * swing * 0.85f
        drop.x3 = ex
        drop.y3 = ey
    }

    fun step(dtSec: Float): Boolean {
        val dt = dtSec.coerceIn(0f, 0.05f)
        clockSec += dt
        val now = clockSec

        for (i in drops.lastIndex downTo 0) {
            val drop = drops[i]
            if (drop.phase == 0) {
                if (now < drop.leaveSec) continue
                drop.phase = 1
                plan(drop, drop.target, now, fresh = true)
            }
            if (drop.phase == 1) {
                drop.emerged = min(1f, drop.emerged + dt / EMERGE_TIME_SEC)
                val source = pills[drop.source]
                if (source != null && drop.given < drop.mass) {
                    val step = min(drop.mass * (dt / EMERGE_TIME_SEC), drop.mass - drop.given)
                    source.mass = max(0f, source.mass - step)
                    source.outgoing = max(0f, source.outgoing - step)
                    drop.given += step
                }
                val t = clamp01((now - drop.startSec) / drop.durationSec)
                val eased = travelEase(t)
                val nx = cubicBezier(drop.x0, drop.x1, drop.x2, drop.x3, eased)
                val ny = cubicBezier(drop.y0, drop.y1, drop.y2, drop.y3, eased)
                if (dt > 0.0001f) {
                    drop.vx = (nx - drop.x) / dt
                    drop.vy = (ny - drop.y) / dt
                }
                drop.x = nx
                drop.y = ny
                if (t >= 1f) drop.phase = 2
            }
            if (drop.phase == 2) {
                val step = min(1f - drop.absorbed, dt / ABSORB_TIME_SEC)
                drop.absorbed += step
                drop.vx *= 0.8f
                drop.vy *= 0.8f
                if (drop.target in 0 until tabCount) {
                    val host = pillOf(drop.target)
                    host.mass = min(1f, host.mass + drop.mass * step)
                } else {
                    val src = pills[drop.source]
                    if (src != null) {
                        src.mass = max(0f, src.mass - drop.mass * step)
                        src.outgoing = max(0f, src.outgoing - drop.mass * step)
                    }
                }
                if (drop.absorbed >= 1f) drops.removeAt(i)
            }
        }

        val zeta = 1f - 0.72f * GOOEY_WOBBLE
        val omega = 26f
        val subSteps = max(1, ceil(dt / (1f / 240f)).toInt())
        val h = dt / subSteps
        val removeKeys = mutableListOf<Int>()
        for ((index, state) in pills) {
            for (n in 0 until subSteps) {
                state.velocity += (omega * omega * (state.mass - state.scale) - 2f * zeta * omega * state.velocity) * h
                state.scale += state.velocity * h
            }
            if (index != target && state.mass <= 0.002f && state.outgoing <= 0.002f && abs(state.scale) < 0.004f) {
                removeKeys.add(index)
            }
        }
        removeKeys.forEach { pills.remove(it) }

        rebuildRenderBuffers()

        val host = if (target >= 0) pills[target] else null
        val resting = if (target < 0) {
            drops.isEmpty() && pills.isEmpty()
        } else {
            drops.isEmpty() &&
                pills.size == 1 &&
                host != null &&
                abs(host.mass - host.scale) < 0.0008f &&
                abs(host.velocity) < 0.004f
        }
        if (resting && host != null) {
            host.mass = 1f
            host.scale = 1f
            host.velocity = 0f
            rebuildRenderBuffers()
        }
        isAnimating = !resting
        return isAnimating
    }

    private fun shapeFor(index: Int, amount: Float): PillShape? {
        if (index !in 0 until tabCount || amount <= 0.002f) return null
        val rect = rects[index]
        if (rect.width <= 1f || rect.height <= 1f) return null
        val h = rect.height * min(1.08f, 0.42f + 0.58f * sqrt(max(0f, amount)))
        val w = max(h, rect.width * max(0f, amount).pow(0.75f))
        return PillShape(rect.center.x, rect.center.y, w * 0.5f, h * 0.5f)
    }

    private fun rebuildRenderBuffers() {
        activeBoxes.clear()
        activeBlobs.clear()
        val refHeight = rects.getOrNull(target.coerceAtLeast(0))?.height?.takeIf { it > 1f } ?: 44f
        smoothPx = refHeight * (0.18f + 0.50f * GOOEY_GOOEYNESS)

        for ((index, state) in pills) {
            val box = shapeFor(index, state.scale) ?: continue
            activeBoxes.add(box)
        }
        for (drop in drops) {
            if (drop.phase == 0) continue
            val r = 0.26f * refHeight * drop.size * min(drop.emerged, 1f - drop.absorbed)
            if (r <= 0.2f) continue
            val spd = hypot(drop.vx, drop.vy)
            val tailLen = min(r * 1.1f, spd * 0.018f)
            val tx = if (spd > 0.01f) (drop.vx / spd) * tailLen else 0f
            val ty = if (spd > 0.01f) (drop.vy / spd) * tailLen else 0f
            activeBlobs.add(DropBlob(drop.x, drop.y, r, tx, ty))
        }

        var slot = 0
        for (box in activeBoxes) {
            if (slot >= MAX_PILLS) break
            pillData[slot * 4] = box.cx
            pillData[slot * 4 + 1] = box.cy
            pillData[slot * 4 + 2] = box.hw
            pillData[slot * 4 + 3] = box.hh
            slot++
        }
        while (slot < MAX_PILLS) {
            pillData[slot * 4] = 0f
            pillData[slot * 4 + 1] = 0f
            pillData[slot * 4 + 2] = 0f
            pillData[slot * 4 + 3] = 0f
            slot++
        }

        var count = 0
        for (blob in activeBlobs) {
            if (count >= MAX_DROPS) break
            dropData[count * 4] = blob.x
            dropData[count * 4 + 1] = blob.y
            dropData[count * 4 + 2] = blob.r
            dropData[count * 4 + 3] = 0f
            tailData[count * 2] = blob.tx
            tailData[count * 2 + 1] = blob.ty
            count++
        }
        activeDropCount = count
    }
}

/**
 * **Mercury** navigation bar (adapted from React Bits' `<GooeyNav />`):
 * - Framed frosted dark pill dock + paired circular Search orb.
 * - Active luminous white pill bursts into liquid cubic-bezier droplets that scatter outward
 *   and melt back together into the selected tab with spring wobble.
 * - Uses an AGSL metaball SDF shader on API 33+ via the repo's safe `RuntimeShader` wrapper,
 *   with smooth metaball Canvas bridges on API 24–32 (Android 9 safe).
 */
@Composable
fun GooeyNavBar(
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
    val haptics = rememberHaptics()
    val dockHeight = 58.dp
    val framePad = 5.dp
    val slotGap = 2.dp
    val marginPx = with(density) { 54.dp.toPx() }
    val slotGapPx = with(density) { slotGap.toPx() }
    val spreadPx = with(density) { 42.dp.toPx() }
    val frameShape = RoundedCornerShape(percent = 50)
    val tabCount = 4

    val engine = remember { GooeyEngine(tabCount) }
    engine.spreadPx = spreadPx
    var frameTick by remember { mutableLongStateOf(0L) }
    val clipPathObj = remember { Path() }
    val shaderObj = remember {
        if (isRuntimeShaderSupported()) {
            runCatching { RuntimeShader(GOOEY_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val frameworkPaint = remember {
        FrameworkPaint(FrameworkPaint.ANTI_ALIAS_FLAG)
    }

    val targetIndex = if (isSearchActive || selectedTab == null) -1 else selectedTab.ordinal
    LaunchedEffect(targetIndex) {
        if (engine.target == -1 && engine.pills.isEmpty() && targetIndex >= 0) {
            engine.settle(targetIndex)
            frameTick++
            return@LaunchedEffect
        }
        engine.go(targetIndex)
        frameTick++
        if (!engine.isAnimating) return@LaunchedEffect
        var prevNanos = withFrameNanos { it }
        while (engine.isAnimating) {
            val nowNanos = withFrameNanos { it }
            val dt = ((nowNanos - prevNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            prevNanos = nowNanos
            engine.step(dt)
            frameTick++
        }
    }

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

    val searchBg by animateColorAsState(
        targetValue = if (isSearchActive) MercuryPillColor else MercuryFrameTint,
        animationSpec = tween(220),
        label = "mercurySearchBg",
    )
    val searchTint by animateColorAsState(
        targetValue = if (isSearchActive) MercuryActiveInk else Color(0xF0F4F4F5),
        animationSpec = tween(220),
        label = "mercurySearchTint",
    )
    val shaderOk = liquidGlassBackdrop != null && isRuntimeShaderSupported()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(bottom = 4.dp, start = 14.dp, end = 14.dp)
            .height(dockHeight + 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Framed frosted pill dock (outer box stays unclipped so droplets scatter past the rim)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(dockHeight),
        ) {
            // Frosted frame surface behind the unclipped metaball stage
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (shaderOk && liquidGlassBackdrop != null) {
                            Modifier.drawBackdrop(
                                backdrop = liquidGlassBackdrop,
                                shape = { frameShape },
                                effects = {
                                    colorControls(saturation = 1.35f, brightness = -0.02f)
                                },
                                highlight = { Highlight.Default.copy(alpha = 0.5f) },
                                shadow = { Shadow(alpha = 0.48f) },
                                onDrawSurface = { drawRect(MercuryFrameTint.copy(alpha = 0.72f)) },
                            )
                        } else {
                            Modifier
                                .shadow(
                                    elevation = 16.dp,
                                    shape = frameShape,
                                    ambientColor = Color.Black.copy(alpha = 0.8f),
                                    spotColor = Color.Black.copy(alpha = 0.85f),
                                )
                                .clip(frameShape)
                                .background(MercuryFrameTint)
                        },
                    )
                    .border(
                        width = 0.85.dp,
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.14f),
                            0.5f to Color.White.copy(alpha = 0.06f),
                            1f to Color.White.copy(alpha = 0.10f),
                        ),
                        shape = frameShape,
                    ),
            )

            // Unclipped metaball stage
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(framePad)
                    .drawBehind {
                        @Suppress("UNUSED_EXPRESSION")
                        frameTick
                        if (engine.activeBoxes.isEmpty() && engine.activeBlobs.isEmpty()) return@drawBehind
                        if (shaderObj != null) {
                            drawIntoCanvas { canvas ->
                                shaderObj.setFloatUniform("uPills", engine.pillData)
                                shaderObj.setFloatUniform("uDrops", engine.dropData)
                                shaderObj.setFloatUniform("uTails", engine.tailData)
                                shaderObj.setIntUniform("uCount", engine.activeDropCount)
                                shaderObj.setFloatUniform("uSmooth", engine.smoothPx)
                                shaderObj.setFloatUniform("uPillColor", MercuryPillColor.red, MercuryPillColor.green, MercuryPillColor.blue)
                                shaderObj.setFloatUniform("uShadow", 0.40f)
                                frameworkPaint.shader = shaderObj.asComposeShader()
                                canvas.nativeCanvas.drawRect(
                                    -marginPx,
                                    -marginPx,
                                    size.width + marginPx,
                                    size.height + marginPx,
                                    frameworkPaint,
                                )
                                frameworkPaint.shader = null
                            }
                        } else {
                            drawGooeyFallback(engine)
                        }
                    },
            ) {
                val wPx = with(density) { maxWidth.toPx() }
                val hPx = with(density) { maxHeight.toPx() }
                LaunchedEffect(wPx, hPx, slotGapPx) {
                    engine.updateLayout(wPx, hPx, slotGapPx)
                    frameTick++
                }

                // Layer 1: Interactive muted tab items
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(slotGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabMeta.forEachIndexed { idx, (label, iconRes) ->
                        MercuryTabItem(
                            label = label,
                            iconRes = iconRes,
                            tint = MercuryIdleInk,
                            bold = false,
                            showLabel = showLabels,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(percent = 50))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptics.play(Haptic.Tap)
                                    onTabSelected(NavTab.entries[idx])
                                },
                        )
                    }
                }

                // Layer 2: Active dark ink copy clipped to the live liquid pill & droplet field
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            @Suppress("UNUSED_EXPRESSION")
                            frameTick
                            if (engine.activeBoxes.isEmpty() && engine.activeBlobs.isEmpty()) return@drawWithContent
                            clipPathObj.reset()
                            for (box in engine.activeBoxes) {
                                val rad = min(box.hw, box.hh)
                                clipPathObj.addRoundRect(
                                    RoundRect(
                                        left = box.cx - box.hw,
                                        top = box.cy - box.hh,
                                        right = box.cx + box.hw,
                                        bottom = box.cy + box.hh,
                                        cornerRadius = CornerRadius(rad, rad),
                                    ),
                                )
                            }
                            for (blob in engine.activeBlobs) {
                                clipPathObj.addOval(
                                    Rect(blob.x - blob.r, blob.y - blob.r, blob.x + blob.r, blob.y + blob.r),
                                )
                            }
                            clipPath(clipPathObj) {
                                this@drawWithContent.drawContent()
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(slotGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabMeta.forEach { (label, iconRes) ->
                        MercuryTabItem(
                            label = label,
                            iconRes = iconRes,
                            tint = MercuryActiveInk,
                            bold = true,
                            showLabel = showLabels,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Paired circular Search orb matching Mercury frame styling
        Box(
            modifier = Modifier
                .size(dockHeight)
                .shadow(
                    elevation = 16.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.8f),
                    spotColor = Color.Black.copy(alpha = 0.85f),
                )
                .clip(CircleShape)
                .background(searchBg)
                .border(
                    width = 0.85.dp,
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (isSearchActive) 0.45f else 0.14f),
                        1f to Color.White.copy(alpha = 0.08f),
                    ),
                    shape = CircleShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    haptics.play(Haptic.Tap)
                    onSearchClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_nav_search),
                    contentDescription = stringResource(R.string.ui_search),
                    tint = searchTint,
                    modifier = Modifier.size(if (isSearchActive) 20.dp else 22.dp),
                )
                if (isSearchActive) {
                    Spacer(Modifier.height(1.dp))
                    @Suppress("DEPRECATION")
                    Text(
                        text = stringResource(R.string.ui_search),
                        color = searchTint,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawGooeyFallback(engine: GooeyEngine) {
    val shadowCol = Color(0x52000000)
    // Soft lifted drop shadow under pills
    for (box in engine.activeBoxes) {
        val rad = min(box.hw, box.hh)
        drawRoundRect(
            color = shadowCol,
            topLeft = Offset(box.cx - box.hw, box.cy - box.hh + 3.dp.toPx()),
            size = Size(box.hw * 2f, box.hh * 2f),
            cornerRadius = CornerRadius(rad, rad),
        )
    }
    // Velocity-stretched liquid droplets
    for (blob in engine.activeBlobs) {
        val start = Offset(blob.x, blob.y)
        val end = Offset(blob.x - blob.tx, blob.y - blob.ty)
        drawLine(
            color = shadowCol,
            start = start.copy(y = start.y + 2.5.dp.toPx()),
            end = end.copy(y = end.y + 2.5.dp.toPx()),
            strokeWidth = blob.r * 2f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = MercuryPillColor,
            start = start,
            end = end,
            strokeWidth = blob.r * 2f,
            cap = StrokeCap.Round,
        )
    }
    // Solid pill bodies with subtle top rim sheen
    for (box in engine.activeBoxes) {
        val rad = min(box.hw, box.hh)
        val topLeft = Offset(box.cx - box.hw, box.cy - box.hh)
        val sz = Size(box.hw * 2f, box.hh * 2f)
        drawRoundRect(
            color = MercuryPillColor,
            topLeft = topLeft,
            size = sz,
            cornerRadius = CornerRadius(rad, rad),
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.25f),
                0.35f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.08f),
            ),
            topLeft = topLeft,
            size = sz,
            cornerRadius = CornerRadius(rad, rad),
        )
    }
}

@Composable
private fun MercuryTabItem(
    label: String,
    iconRes: Int,
    tint: Color,
    bold: Boolean,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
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
                modifier = Modifier.size(if (showLabel) 20.dp else 22.dp),
            )
            if (showLabel) {
                Spacer(Modifier.height(2.dp))
                @Suppress("DEPRECATION")
                Text(
                    text = label,
                    color = tint,
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                )
            }
        }
    }
}
