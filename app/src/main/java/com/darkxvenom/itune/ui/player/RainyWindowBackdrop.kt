/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Photorealistic frosted-glass raindrop simulation, pinning friction, merging, trails,
 * and dome lens refraction adapted from Aceternity UI's `RaindropShader`.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.player

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

private const val MAX_GPU_DROPS = 28
private const val MAX_GPU_TRAILS = 28

private data class RealRainDrop(
    var x: Float,      // 0..1 across width
    var y: Float,      // 0..1 across height
    var r: Float,      // normalized to height (rMax = dropSize / 100)
    var age: Float,    // seconds
    var vx: Float = 0f,
    var vy: Float = 0f,
    var life: Float,
    val seed: Float,
)

private data class WetTrailSegment(
    val x: Float,
    val y0: Float,
    val y1: Float,
    val r: Float,
    var alpha: Float,
)

private data class StaticMistBead(
    val x: Float,
    val y: Float,
    val r: Float,
    val phase: Float,
    val speed: Float,
)

/**
 * Physical raindrop simulation adapted from Aceternity UI's `UPDATE` & `MERGE` compute shaders:
 * - Drops cling via surface friction until mass exceeds pinning threshold.
 * - Heavy drops accelerate with stick-slip stutter, meander slightly, merge by volume (`r^3`),
 *   and leave fading wet wiped-clear trails behind them.
 */
private class PhotorealRainSim(private val rMax: Float = 0.018f) {
    val drops = ArrayList<RealRainDrop>(MAX_GPU_DROPS)
    val trails = ArrayList<WetTrailSegment>(MAX_GPU_TRAILS)
    val mistBeads = ArrayList<StaticMistBead>(84)

    val dropData = FloatArray(MAX_GPU_DROPS * 4)
    val trailData = FloatArray(MAX_GPU_TRAILS * 4)
    val trailAlpha = FloatArray(MAX_GPU_TRAILS)

    var dropCount = 0
    var trailCount = 0
    private var seeded = false
    private var timeSec = 0f
    private var trailAccum = 0f

    private fun spawn(isInit: Boolean): RealRainDrop {
        val r3 = Random.nextFloat()
        var r = rMax * (0.34f + 0.56f * r3 * r3)
        if (Random.nextFloat() > 0.72f) r += rMax * 0.36f
        val lr = Random.nextFloat()
        return RealRainDrop(
            x = Random.nextFloat(),
            y = if (isInit) Random.nextFloat() else -0.04f - Random.nextFloat() * 0.14f,
            r = r,
            age = if (isInit) 1f else 0f,
            life = if (isInit) lr * 18f else 6f + 14f * lr,
            seed = Random.nextFloat() * 100f,
        )
    }

    fun ensureSeeded() {
        if (seeded) return
        seeded = true
        drops.clear()
        trails.clear()
        mistBeads.clear()
        for (i in 0 until MAX_GPU_DROPS) {
            drops.add(spawn(isInit = true))
        }
        for (i in 0 until 84) {
            val u = Random.nextFloat()
            mistBeads.add(
                StaticMistBead(
                    x = Random.nextFloat(),
                    y = Random.nextFloat(),
                    r = 0.0028f + u * u * 0.0062f,
                    phase = Random.nextFloat(),
                    speed = 0.03f + Random.nextFloat() * 0.04f,
                ),
            )
        }
    }

    fun step(rawDtSec: Float, speed: Float, aspect: Float) {
        ensureSeeded()
        val dt = (rawDtSec.coerceIn(0f, 0.05f)) * speed.coerceIn(0.4f, 2.2f)
        timeSec += dt
        trailAccum += dt
        val addTrail = trailAccum >= 0.08f
        if (addTrail) trailAccum = 0f

        // Fade existing wet trails (exponential decay matching tau ≈ 4.0s for trailLength = 0.5)
        val fade = exp(-dt / 4.2f)
        var ti = trails.lastIndex
        while (ti >= 0) {
            val seg = trails[ti]
            seg.alpha *= fade
            if (seg.alpha < 0.04f) trails.removeAt(ti)
            ti--
        }

        // Volume-conserving drop merges
        var i = 0
        while (i < drops.size) {
            val a = drops[i]
            val ga = (a.age / 0.12f).coerceIn(0f, 1f)
            var j = i + 1
            while (j < drops.size) {
                val b = drops[j]
                val gb = (b.age / 0.12f).coerceIn(0f, 1f)
                val reach = (a.r * ga + b.r * gb) * 0.85f
                val dx = (a.x - b.x) * aspect
                val dy = a.y - b.y
                if (dx * dx + dy * dy < reach * reach) {
                    val ma = a.r * a.r * a.r
                    val mb = b.r * b.r * b.r
                    val m = ma + mb
                    a.x = (a.x * ma + b.x * mb) / m
                    a.y = (a.y * ma + b.y * mb) / m
                    a.vx = (a.vx * ma + b.vx * mb) / m
                    a.vy = (a.vy * ma + b.vy * mb) / m
                    a.r = min(m.toDouble().pow(1.0 / 3.0).toFloat(), rMax * 1.75f)
                    a.life = max(a.life, 6f)
                    drops[j] = spawn(isInit = false)
                }
                j++
            }
            i++
        }

        // Integrate pinning friction, stutter runners, meander & trail carving
        for (k in drops.indices) {
            val d = drops[k]
            val prevY = d.y
            val pinR = rMax * 0.50f * (0.78f + 0.45f * fracHash(d.seed * 1.7f + floorInt(d.y * 12f)))
            val excess = d.r - pinR
            var tvx = 0f
            var tvy = 0f
            if (excess > 0f) {
                val stutter = 0.28f + 0.72f * smooth01(fracHash(d.y * 19f + d.seed * 2.1f))
                val hv = fracHash(d.seed * 0.618f + 0.123f)
                val hr = fracHash(d.seed * 0.382f + 0.71f)
                val runner = if (hr > 0.86f) 2.2f else 1f
                val mul = exp(-0.9f + 1.8f * hv) * runner
                val spd = 0.11f * (0.25f + excess / rMax * 1.6f) * (if (runner > 1f) 1f else stutter) * mul
                val meander = (fracHash(d.y * 5.3f + d.seed) - 0.5f) * 0.38f
                val mag = hypot(meander, 1f)
                tvx = (meander / mag) * spd * 0.35f
                tvy = (1f / mag) * spd
            }
            val blend = 1f - exp(-dt * 6f)
            d.vx += (tvx - d.vx) * blend
            d.vy += (tvy - d.vy) * blend
            d.x += (d.vx * dt) / max(aspect, 0.3f)
            d.y += d.vy * dt
            d.age += dt
            val sp = hypot(d.vx, d.vy)
            d.r *= (1f - dt * sp * 0.26f)
            d.life -= dt * if (sp > 0.01f) 0.2f else 1f
            if (d.life < 0f) d.r -= dt * rMax * 0.28f

            if (addTrail && sp > 0.025f && d.r > rMax * 0.42f && d.y > 0f && d.y < 1f) {
                if (trails.size >= MAX_GPU_TRAILS) trails.removeAt(0)
                trails.add(WetTrailSegment(x = d.x, y0 = prevY - d.r * 1.1f, y1 = d.y, r = d.r * 0.82f, alpha = 0.92f))
            }

            if (d.r < rMax * 0.12f || d.y > 1.08f || d.x < -0.1f || d.x > 1.1f) {
                drops[k] = spawn(isInit = false)
            }
        }

        // Pack flat GPU uniform arrays
        var dc = 0
        for (d in drops) {
            if (dc >= MAX_GPU_DROPS) break
            val grow = (d.age / 0.12f).coerceIn(0f, 1f)
            val sp = hypot(d.vx, d.vy)
            val stretch = 1f + (sp * 5.2f).coerceIn(0f, 0.65f)
            dropData[dc * 4] = d.x
            dropData[dc * 4 + 1] = d.y
            dropData[dc * 4 + 2] = d.r * grow
            dropData[dc * 4 + 3] = stretch
            dc++
        }
        dropCount = dc

        var tc = 0
        for (seg in trails) {
            if (tc >= MAX_GPU_TRAILS) break
            trailData[tc * 4] = seg.x
            trailData[tc * 4 + 1] = seg.y0
            trailData[tc * 4 + 2] = seg.y1
            trailData[tc * 4 + 3] = seg.r
            trailAlpha[tc] = seg.alpha
            tc++
        }
        trailCount = tc
    }

    val elapsed: Float get() = timeSec
}

private fun fracHash(x: Float): Float {
    val s = kotlin.math.sin(x * 12.9898f) * 43758.5453f
    return s - kotlin.math.floor(s)
}

private fun floorInt(x: Float): Float = kotlin.math.floor(x)

private fun smooth01(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Fast 3-pass separable box blur matching `frostBlur = 26` cleanly on API 24+ CPU bitmaps. */
private fun makeFrostedBitmap(source: Bitmap): Bitmap {
    val tw = 96
    val th = max(96, (source.height.toFloat() / source.width.coerceAtLeast(1) * tw).toInt()).coerceAtMost(192)
    val scaled = Bitmap.createScaledBitmap(source, tw, th, true)
    val srcPixels = IntArray(tw * th)
    val tmpPixels = IntArray(tw * th)
    scaled.getPixels(srcPixels, 0, tw, 0, 0, tw, th)
    val radius = 5
    repeat(3) {
        // Horizontal pass
        for (y in 0 until th) {
            val row = y * tw
            var rSum = 0; var gSum = 0; var bSum = 0
            val count = radius * 2 + 1
            for (k in -radius..radius) {
                val px = srcPixels[row + k.coerceIn(0, tw - 1)]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until tw) {
                tmpPixels[row + x] = (0xFF shl 24) or ((rSum / count) shl 16) or ((gSum / count) shl 8) or (bSum / count)
                val outX = (x - radius).coerceIn(0, tw - 1)
                val inX = (x + radius + 1).coerceIn(0, tw - 1)
                val pOut = srcPixels[row + outX]
                val pIn = srcPixels[row + inX]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until tw) {
            var rSum = 0; var gSum = 0; var bSum = 0
            val count = radius * 2 + 1
            for (k in -radius..radius) {
                val px = tmpPixels[k.coerceIn(0, th - 1) * tw + x]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until th) {
                srcPixels[y * tw + x] = (0xFF shl 24) or ((rSum / count) shl 16) or ((gSum / count) shl 8) or (bSum / count)
                val outY = (y - radius).coerceIn(0, th - 1)
                val inY = (y + radius + 1).coerceIn(0, th - 1)
                val pOut = tmpPixels[outY * tw + x]
                val pIn = tmpPixels[inY * tw + x]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }
    scaled.setPixels(srcPixels, 0, tw, 0, 0, tw, th)
    return scaled
}

/** Creates a realistic dark misty-night fallback glass scene when no artwork URL is present. */
private fun makeDefaultMorningGlassBitmap(): Bitmap {
    val w = 192
    val h = 288
    val bmp = createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = android.graphics.LinearGradient(
        0f, 0f, 0f, h.toFloat(),
        intArrayOf(0xFF152534.toInt(), 0xFF1C2D3D.toInt(), 0xFF0E1822.toInt(), 0xFF070C12.toInt()),
        floatArrayOf(0f, 0.38f, 0.72f, 1f),
        Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = android.graphics.RadialGradient(
        w * 0.56f, h * 0.24f, w * 0.65f,
        intArrayOf(0x558FA8B8, 0x00152534),
        null,
        Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    return bmp
}

private data class RainBackdropBitmaps(val sharp: Bitmap, val frost: Bitmap)

/**
 * Photorealistic **Rainy Window** frosted-glass backdrop adapted from Aceternity UI's
 * `RaindropShader`:
 * - Refracts the live **track album artwork** (`artUrl`) through sliding, merging water drops
 *   and wiped-clear wet trails over frosted hazy glass (`frostBlur = 26`, `frostHaze = 0.2`,
 *   `refraction = 1.0`, `highlight = 0.6`, `tint = (0.02, 0.03, 0.06)` @ `0.22`).
 * - **API 33+**: Real GPU AGSL composite shader (`RaindropAgslRenderer`) with dual resting mist
 *   layers, trail beads, dome refraction, dark rim, and 80-pow Blinn-Phong specular highlight.
 * - **API 24–32 (Android 9 safe)**: Pure `Canvas` + `BitmapShader` sharp-refraction domes & trails.
 * - Shared seamlessly across Player, **Lyrics**, and **Queue** screens on Primary, Secondary, & Flagship.
 */
@Composable
internal fun RainyWindowBackground(
    modifier: Modifier = Modifier,
    artUrl: String? = null,
    speed: Float = 1f,
    density: Float = 0.6f,
    dropSize: Float = 1.8f,
    refraction: Float = 1.0f,
    highlight: Float = 0.6f,
    frostHaze: Float = 0.2f,
    tintAmount: Float = 0.22f,
    running: Boolean = true,
) {
    val context = LocalContext.current
    val rMax = (dropSize / 100f).coerceIn(0.008f, 0.032f)
    val sim = remember(rMax) { PhotorealRainSim(rMax = rMax) }
    val defaultPair = remember {
        val base = makeDefaultMorningGlassBitmap()
        RainBackdropBitmaps(sharp = base, frost = makeFrostedBitmap(base))
    }
    var pair by remember { mutableStateOf(defaultPair) }

    LaunchedEffect(artUrl) {
        if (artUrl.isNullOrBlank()) {
            pair = defaultPair
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val loader = Coil.imageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(artUrl)
                    .size(320, 480)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(req)
                val bmp = (result as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
                if (bmp != null && !bmp.isRecycled) {
                    val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                    RainBackdropBitmaps(sharp = soft, frost = makeFrostedBitmap(soft))
                } else {
                    null
                }
            }.getOrNull()
        }
        if (loaded != null) pair = loaded
    }

    val agslRenderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RaindropAgslRenderer()
        } else {
            null
        }
    }

    val fallbackPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val matrix = remember { Matrix() }
    val sharpCache = remember { arrayOfNulls<BitmapShader>(1) }
    val frostCache = remember { arrayOfNulls<BitmapShader>(1) }
    val lastKey = remember { floatArrayOf(0f, 0f) }
    val lastBitmaps = remember { arrayOfNulls<Bitmap>(2) }
    var tick by remember { mutableLongStateOf(0L) }
    val aspectRef = remember { floatArrayOf(0.5f) }

    LaunchedEffect(speed, running, sim) {
        sim.ensureSeeded()
        if (!running) {
            tick++
            return@LaunchedEffect
        }
        var prevNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val dtSec = (nowNanos - prevNanos) / 1_000_000_000f
            prevNanos = nowNanos
            sim.step(dtSec, speed, aspectRef[0])
            tick++
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION")
        tick
        val w = size.width
        val h = size.height
        if (w < 1f || h < 1f) return@Canvas
        aspectRef[0] = w / h

        val curSharp = pair.sharp
        val curFrost = pair.frost

        // API 33+ photorealistic GPU AGSL composite path
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslRenderer?.isAvailable == true) {
            var drew = false
            drawIntoCanvas { canvas ->
                drew = agslRenderer.draw(
                    canvas = canvas.nativeCanvas,
                    w = w,
                    h = h,
                    sharpBitmap = curSharp,
                    frostBitmap = curFrost,
                    timeSec = sim.elapsed,
                    density = density,
                    rMax = rMax,
                    refraction = refraction,
                    highlight = highlight,
                    frostHaze = frostHaze,
                    tintAmount = tintAmount,
                    dropData = sim.dropData,
                    dropCount = sim.dropCount,
                    trailData = sim.trailData,
                    trailAlpha = sim.trailAlpha,
                    trailCount = sim.trailCount,
                )
            }
            if (drew) return@Canvas
        }

        // API 24–32 (Android 9 safe) photorealistic BitmapShader fallback
        if (lastBitmaps[0] !== curSharp || lastKey[0] != w || lastKey[1] != h) {
            val bs = BitmapShader(curSharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val s = maxOf(w / curSharp.width.coerceAtLeast(1), h / curSharp.height.coerceAtLeast(1))
            matrix.reset()
            matrix.setScale(s, s)
            matrix.postTranslate((w - curSharp.width * s) * 0.5f, (h - curSharp.height * s) * 0.5f)
            bs.setLocalMatrix(matrix)
            sharpCache[0] = bs
            lastBitmaps[0] = curSharp
        }
        if (lastBitmaps[1] !== curFrost || lastKey[0] != w || lastKey[1] != h) {
            val bs = BitmapShader(curFrost, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val s = maxOf(w / curFrost.width.coerceAtLeast(1), h / curFrost.height.coerceAtLeast(1))
            matrix.reset()
            matrix.setScale(s, s)
            matrix.postTranslate((w - curFrost.width * s) * 0.5f, (h - curFrost.height * s) * 0.5f)
            bs.setLocalMatrix(matrix)
            frostCache[0] = bs
            lastBitmaps[1] = curFrost
        }
        lastKey[0] = w
        lastKey[1] = h

        val sShader = sharpCache[0]
        val fShader = frostCache[0]

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            if (fShader != null) {
                fallbackPaint.shader = fShader
                fallbackPaint.alpha = 255
                nc.drawRect(0f, 0f, w, h, fallbackPaint)
            }
            // Subtle frost haze + moody dark tint from RaindropShaderDemo
            fallbackPaint.shader = null
            fallbackPaint.color = android.graphics.Color.argb((frostHaze * 28f).toInt().coerceIn(0, 60), 235, 242, 248)
            nc.drawRect(0f, 0f, w, h, fallbackPaint)

            // Wiped wet trails showing sharp unblurred cover art behind
            if (sShader != null) {
                fallbackPaint.shader = sShader
                fallbackPaint.strokeCap = Paint.Cap.ROUND
                for (seg in sim.trails) {
                    fallbackPaint.alpha = (seg.alpha * 225f).toInt().coerceIn(0, 255)
                    fallbackPaint.strokeWidth = max(2f, seg.r * h * 1.5f)
                    nc.drawLine(seg.x * w, seg.y0 * h, seg.x * w, seg.y1 * h, fallbackPaint)
                }

                // Resting mist droplets refracting sharp artwork
                for (bead in sim.mistBeads) {
                    val ph = (sim.elapsed * bead.speed + bead.phase) % 1f
                    val life = when {
                        ph < 0.08f -> ph / 0.08f
                        ph > 0.65f -> (1f - ph) / 0.35f
                        else -> 1f
                    }
                    if (life <= 0.05f) continue
                    val br = bead.r * h * kotlin.math.sqrt(life)
                    val bx = bead.x * w
                    val by = bead.y * h
                    fallbackPaint.shader = sShader
                    fallbackPaint.alpha = (230 * life).toInt().coerceIn(0, 255)
                    nc.drawCircle(bx, by, br, fallbackPaint)
                    fallbackPaint.shader = null
                    fallbackPaint.style = Paint.Style.STROKE
                    fallbackPaint.strokeWidth = (br * 0.25f).coerceAtLeast(0.8f)
                    fallbackPaint.color = android.graphics.Color.argb((95 * life).toInt(), 0, 0, 0)
                    nc.drawCircle(bx, by, br, fallbackPaint)
                    fallbackPaint.style = Paint.Style.FILL
                    fallbackPaint.color = android.graphics.Color.argb((175 * life * highlight).toInt(), 255, 255, 255)
                    nc.drawCircle(bx - br * 0.28f, by - br * 0.30f, br * 0.24f, fallbackPaint)
                }

                // Sliding, merging raindrops with dark refractive rim & specular highlight
                for (i in 0 until sim.dropCount) {
                    val dx = sim.dropData[i * 4] * w
                    val dy = sim.dropData[i * 4 + 1] * h
                    val r = sim.dropData[i * 4 + 2] * h
                    val stretch = sim.dropData[i * 4 + 3]
                    if (r < 1.5f) continue
                    val ry = r * (0.95f + (stretch - 1f) * 0.45f)

                    // Drop shadow
                    fallbackPaint.shader = null
                    fallbackPaint.style = Paint.Style.FILL
                    fallbackPaint.color = android.graphics.Color.argb(110, 0, 0, 0)
                    nc.drawOval(dx - r, dy - ry + r * 0.14f, dx + r, dy + ry + r * 0.14f, fallbackPaint)

                    // Sharp unblurred refracted album art inside teardrop
                    fallbackPaint.shader = sShader
                    fallbackPaint.alpha = 255
                    nc.drawOval(dx - r, dy - ry, dx + r, dy + ry, fallbackPaint)

                    // Refractive dark rim
                    fallbackPaint.shader = null
                    fallbackPaint.style = Paint.Style.STROKE
                    fallbackPaint.strokeWidth = (r * 0.22f).coerceAtLeast(1f)
                    fallbackPaint.color = android.graphics.Color.argb(135, 0, 0, 0)
                    nc.drawOval(dx - r, dy - ry, dx + r, dy + ry, fallbackPaint)

                    // Bottom bright internal catch-light arc
                    fallbackPaint.strokeWidth = (r * 0.16f).coerceAtLeast(0.8f)
                    fallbackPaint.color = android.graphics.Color.argb((120 * highlight).toInt(), 255, 255, 255)
                    nc.drawArc(dx - r * 0.8f, dy - ry * 0.8f, dx + r * 0.8f, dy + ry * 0.8f, 35f, 110f, false, fallbackPaint)

                    // Top-left Blinn-Phong specular glint
                    fallbackPaint.style = Paint.Style.FILL
                    fallbackPaint.color = android.graphics.Color.argb((220 * highlight).toInt(), 255, 255, 255)
                    nc.drawOval(dx - r * 0.44f, dy - ry * 0.56f, dx - r * 0.08f, dy - ry * 0.22f, fallbackPaint)
                }
            }
            fallbackPaint.shader = null
        }

        // Exact RaindropShaderDemo scrim gradient (from-[#0a121a8c] via-[#0a121a59] to-[#0a121abf])
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0x8C0A121A),
                0.5f to Color(0x590A121A),
                1f to Color(0xBF0A121A),
            ),
        )
    }
}
