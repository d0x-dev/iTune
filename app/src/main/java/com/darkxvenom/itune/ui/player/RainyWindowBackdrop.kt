/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * "Rainy window with drops" (LgRainWindow / uvq11-rain) bokeh palette, droplet physics,
 * and inverted-lens optics adapted from AIMRAN Library for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private val RainNightTop = Color(0xFF0A0F24)
private val RainNightMid = Color(0xFF1B1238)
private val RainNightBottom = Color(0xFF2A1530)

private val RainWarmAmber = Color(0xFFFFB347)
private val RainWarmCream = Color(0xFFFFF1C1)
private val RainSoftPink = Color(0xFFFF8FAB)
private val RainSoftBlue = Color(0xFF9AD0FF)

private data class BokehOrb(
    val xFrac: Float,
    val yFrac: Float,
    val rxFrac: Float,
    val ryFrac: Float,
    val colorSlot: Int, // 0=primary, 1=secondary, 2=amber, 3=cream, 4=pink, 5=blue
    val alpha: Float,
)

// Exact 18 bokeh lights from LgRainWindow's --sc CSS radial-gradient stack
private val CityBokehOrbs = listOf(
    BokehOrb(0.55f, 0.46f, 0.030f, 0.043f, 0, 0.70f),
    BokehOrb(0.91f, 0.37f, 0.057f, 0.081f, 1, 0.68f),
    BokehOrb(0.24f, 0.43f, 0.054f, 0.077f, 2, 0.56f),
    BokehOrb(0.93f, 0.49f, 0.061f, 0.087f, 3, 0.67f),
    BokehOrb(0.21f, 0.43f, 0.038f, 0.055f, 4, 0.87f),
    BokehOrb(0.54f, 0.81f, 0.049f, 0.070f, 5, 0.60f),
    BokehOrb(0.23f, 0.52f, 0.089f, 0.128f, 0, 0.81f),
    BokehOrb(0.93f, 0.59f, 0.046f, 0.066f, 1, 0.78f),
    BokehOrb(0.28f, 0.79f, 0.036f, 0.052f, 2, 0.89f),
    BokehOrb(0.42f, 0.71f, 0.036f, 0.051f, 3, 0.90f),
    BokehOrb(0.53f, 0.54f, 0.077f, 0.110f, 4, 0.69f),
    BokehOrb(0.96f, 0.22f, 0.071f, 0.102f, 5, 0.90f),
    BokehOrb(0.78f, 0.67f, 0.055f, 0.079f, 0, 0.91f),
    BokehOrb(0.42f, 0.67f, 0.059f, 0.085f, 1, 0.75f),
    BokehOrb(0.24f, 0.56f, 0.040f, 0.057f, 2, 0.80f),
    BokehOrb(0.62f, 0.84f, 0.060f, 0.086f, 3, 0.80f),
    BokehOrb(0.34f, 0.31f, 0.075f, 0.107f, 4, 0.73f),
    BokehOrb(0.99f, 0.54f, 0.071f, 0.102f, 5, 0.70f),
)

private fun bokehColor(slot: Int, primary: Color, secondary: Color): Color = when (slot) {
    0 -> primary
    1 -> secondary
    2 -> RainWarmAmber
    3 -> RainWarmCream
    4 -> RainSoftPink
    else -> RainSoftBlue
}

private data class RainDrop(
    var x: Float, // normalized 0..1 across width
    var y: Float, // normalized 0..1 across height
    var r: Float, // reference radius in logical units (1.2 .. 13.0)
    var v: Float = 0f,
    var go: Boolean = true,
)

private class RainWindowEngine {
    val drops = ArrayList<RainDrop>(96)
    private var accMs = 0f
    private var seeded = false
    private var totalMs = 0f

    fun ensureSeeded() {
        if (seeded) return
        seeded = true
        drops.clear()
        for (i in 0 until 34) {
            val u = Random.nextFloat()
            drops.add(
                RainDrop(
                    x = Random.nextFloat(),
                    y = Random.nextFloat(),
                    r = 1.5f + u * u * 8f,
                ),
            )
        }
    }

    fun step(rawDtMs: Float, speed: Float, heightPx: Float, unitScale: Float, rainEnabled: Boolean) {
        ensureSeeded()
        val dt = min(40f, rawDtMs) * speed.coerceIn(0.5f, 2f)
        totalMs += dt
        val invH = 1f / max(heightPx, 1f)

        if (rainEnabled) {
            accMs += dt
            if (accMs > 90f) {
                accMs = 0f
                if (drops.size < 90) {
                    drops.add(
                        RainDrop(
                            x = Random.nextFloat(),
                            y = Random.nextFloat(),
                            r = 1.2f + Random.nextFloat() * 3.2f,
                        ),
                    )
                }
            }
        }

        var k = drops.lastIndex
        while (k >= 0) {
            if (k >= drops.size) {
                k = drops.lastIndex
                continue
            }
            val d = drops[k]
            if (d.r < 5.5f) {
                k--
                continue
            }
            if (Random.nextFloat() < 0.03f) d.go = !d.go
            d.v = if (d.go) min(d.v + dt * 0.0004f * d.r, 0.012f * d.r * d.r) else d.v * 0.7f

            val py = d.y
            d.y += d.v * dt * 0.05f * unitScale * invH
            d.x += sin((totalMs + d.r * 99f) * 0.003f) * 0.00042f

            // Trailing micro-droplets left behind heavy sliding drops
            if (d.v > 0.15f && Random.nextFloat() < 0.06f && drops.size < 94) {
                val trailY = py - (d.r * 1.45f * unitScale) * invH
                drops.add(RainDrop(x = d.x, y = trailY, r = max(1.2f, d.r * 0.28f)))
                d.r *= 0.97f
            }

            if ((d.y * heightPx) - d.r * 1.2f * unitScale > heightPx) {
                drops.removeAt(k)
                k--
                continue
            }

            // Merge colliding drops
            val dXpx = d.x
            val dYpx = d.y
            var j = drops.lastIndex
            while (j >= 0) {
                val o = drops[j]
                if (o !== d) {
                    val dx = (o.x - dXpx) * 320f
                    val dy = (o.y - dYpx) * 480f
                    val sumR = o.r + d.r
                    if (abs(dx) < sumR && abs(dy) < sumR && hypot(dx, dy) < sumR * 0.80f) {
                        d.r = min(13f, hypot(d.r, o.r))
                        drops.removeAt(j)
                        if (j < k) k--
                    }
                }
                j--
            }
            k--
        }
    }
}

/**
 * Fullscreen **"Rainy window with drops"** backdrop adapted from AIMRAN Library (`LgRainWindow`).
 * Shared across Primary, Secondary, and Flagship players as well as their **Lyrics** and **Queue**
 * screens. Runs purely on Compose `Canvas` (API 24+ / Android 9 safe — no `RenderEffect` or shaders).
 */
@Composable
internal fun RainyWindowBackground(
    modifier: Modifier = Modifier,
    primaryColor: Color = Color(0xFFFF4F7B),   // #ff4f7b
    secondaryColor: Color = Color(0xFF2DD4BF), // #2dd4bf
    speed: Float = 1f,
    rainEnabled: Boolean = true,
    running: Boolean = true,
) {
    val density = LocalDensity.current
    val unitScale = with(density) { 1.35.dp.toPx() }
    val engine = remember { RainWindowEngine() }
    val dropPath = remember { Path() }
    var tick by remember { mutableLongStateOf(0L) }
    val lastHeightPx = remember { floatArrayOf(1200f) }

    LaunchedEffect(speed, rainEnabled, running) {
        engine.ensureSeeded()
        if (!running) {
            tick++
            return@LaunchedEffect
        }
        var prevNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val dtMs = (nowNanos - prevNanos) / 1_000_000f
            prevNanos = nowNanos
            engine.step(dtMs, speed, lastHeightPx[0], unitScale, rainEnabled)
            tick++
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION")
        tick
        val w = size.width
        val h = size.height
        lastHeightPx[0] = h.coerceAtLeast(1f)

        // 1. Night sky base (#0a0f24 -> #1b1238 -> #2a1530)
        drawRect(
            brush = Brush.verticalGradient(
                0f to RainNightTop,
                0.60f to RainNightMid,
                1f to RainNightBottom,
            ),
        )

        // 2. Soft blurred bokeh city lights (18 orbs matching --sc)
        for (orb in CityBokehOrbs) {
            val col = bokehColor(orb.colorSlot, primaryColor, secondaryColor)
            val radius = max(orb.rxFrac * w, orb.ryFrac * h) * 1.45f
            val center = Offset(orb.xFrac * w, orb.yFrac * h)
            drawCircle(
                brush = Brush.radialGradient(
                    0f to col.copy(alpha = orb.alpha * 0.62f),
                    0.50f to col.copy(alpha = orb.alpha * 0.28f),
                    1f to Color.Transparent,
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }

        // Subtle ambient neon sign glow in upper-left matching the original neon haze
        val signCenter = Offset(w * 0.24f, h * 0.22f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to primaryColor.copy(alpha = 0.22f),
                0.45f to primaryColor.copy(alpha = 0.08f),
                1f to Color.Transparent,
                center = signCenter,
                radius = w * 0.42f,
            ),
            radius = w * 0.42f,
            center = signCenter,
        )

        // 3. Glass surface sheen + cool blue inner vignette
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.07f),
                0.45f to Color.Transparent,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                0f to Color.Transparent,
                0.68f to Color.Transparent,
                1f to Color(0x2E96B4FF),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = hypot(w, h) * 0.58f,
            ),
        )

        // 4. Raindrops with inverted-city tiny-lens optics, meniscus rim & specular glint
        for (i in engine.drops.indices) {
            val d = engine.drops[i]
            drawRainDropLens(
                drop = d,
                w = w,
                h = h,
                unitScale = unitScale,
                primary = primaryColor,
                secondary = secondaryColor,
                dropPath = dropPath,
            )
        }
    }
}

private fun DrawScope.drawRainDropLens(
    drop: RainDrop,
    w: Float,
    h: Float,
    unitScale: Float,
    primary: Color,
    secondary: Color,
    dropPath: Path,
) {
    val rx = drop.r * unitScale
    val ry = drop.r * 1.1f * unitScale
    val cx = drop.x * w
    val cy = drop.y * h
    if (cy + ry < 0f || cy - ry > h || cx + rx < 0f || cx - rx > w) return

    val rect = Rect(cx - rx, cy - ry, cx + rx, cy + ry)

    // Drop shadow underneath teardrop
    drawOval(
        color = Color.Black.copy(alpha = 0.44f),
        topLeft = Offset(rect.left, rect.top + ry * 0.09f),
        size = Size(rect.width, rect.height),
    )

    // Inverted city color sampled from (1 - x, 1 - y) simulating rotate(180deg) lens refraction
    val invX = 1f - drop.x
    val invY = 1f - drop.y
    var accR = 0.08f
    var accG = 0.09f
    var accB = 0.22f
    var weightSum = 0.35f
    for (orb in CityBokehOrbs) {
        val dx = orb.xFrac - invX
        val dy = orb.yFrac - invY
        val dist2 = dx * dx + dy * dy
        if (dist2 < 0.09f) {
            val wt = (1f - dist2 / 0.09f) * orb.alpha * 1.6f
            val c = bokehColor(orb.colorSlot, primary, secondary)
            accR += c.red * wt
            accG += c.green * wt
            accB += c.blue * wt
            weightSum += wt
        }
    }
    val refracted = Color(
        red = (accR / weightSum * 1.45f).coerceIn(0f, 1f),
        green = (accG / weightSum * 1.45f).coerceIn(0f, 1f),
        blue = (accB / weightSum * 1.45f).coerceIn(0f, 1f),
        alpha = 0.88f,
    )
    val refractedTop = lerp(refracted, Color(0xFFFFF0FA), 0.38f)
    val refractedBottom = lerp(refracted, Color.Black, 0.34f)

    dropPath.reset()
    dropPath.addOval(rect)
    clipPath(dropPath) {
        // Inverted brightened background lens body
        drawRect(
            brush = Brush.verticalGradient(
                0f to refractedBottom,
                0.55f to refracted,
                1f to refractedTop,
                startY = rect.top,
                endY = rect.bottom,
            ),
            topLeft = rect.topLeft,
            size = rect.size,
        )
        // Upper caustic glow inside drop
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0x73FFF0FA),
                1f to Color.Transparent,
                center = Offset(cx, cy - ry * 0.42f),
                radius = rx * 0.95f,
            ),
            radius = rx * 0.95f,
            center = Offset(cx, cy - ry * 0.42f),
        )
        // Meniscus dark top edge & bright bottom rim
        drawOval(
            brush = Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.56f),
                0.42f to Color.Transparent,
                0.70f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.52f),
                startY = rect.top,
                endY = rect.bottom,
            ),
            topLeft = rect.topLeft,
            size = rect.size,
            style = Stroke(width = (rx * 0.24f).coerceAtLeast(1.1f)),
        )
        // Crisp white specular glint at (left 22%, top 14%, width 30%, height 20%)
        drawOval(
            color = Color.White.copy(alpha = 0.92f),
            topLeft = Offset(rect.left + rect.width * 0.22f, rect.top + rect.height * 0.14f),
            size = Size(rect.width * 0.30f, rect.height * 0.20f),
        )
    }
}
