/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Photorealistic frosted-glass raindrop composite shader adapted from
 * Aceternity UI's `RaindropShader` (`COMPOSITE` + `staticLayer` + `beadLayer`).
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
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Isolated API 33+ AGSL bridge so [RainyWindowBackground] never references
 * `android.graphics.RuntimeShader` directly (keeps Android 9 / API 28 ART verification clean).
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class RaindropAgslRenderer {
    private val shader: RuntimeShader? = runCatching { RuntimeShader(RAINDROP_COMPOSITE_AGSL) }.getOrNull()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastSharp: Bitmap? = null
    private var lastFrost: Bitmap? = null
    private var lastW = 0f
    private var lastH = 0f
    private var sharpShader: BitmapShader? = null
    private var frostShader: BitmapShader? = null
    private val matrix = Matrix()

    val isAvailable: Boolean get() = shader != null

    fun draw(
        canvas: android.graphics.Canvas,
        w: Float,
        h: Float,
        sharpBitmap: Bitmap,
        frostBitmap: Bitmap,
        timeSec: Float,
        density: Float,
        rMax: Float,
        refraction: Float,
        highlight: Float,
        frostHaze: Float,
        tintAmount: Float,
        dropData: FloatArray,
        dropCount: Int,
        trailData: FloatArray,
        trailAlpha: FloatArray,
        trailCount: Int,
    ): Boolean {
        val sh = shader ?: return false
        if (w < 1f || h < 1f || sharpBitmap.isRecycled || frostBitmap.isRecycled) return false

        if (sharpBitmap !== lastSharp || lastW != w || lastH != h) {
            sharpShader = makeCoverShader(sharpBitmap, w, h)
            lastSharp = sharpBitmap
        }
        if (frostBitmap !== lastFrost || lastW != w || lastH != h) {
            frostShader = makeCoverShader(frostBitmap, w, h)
            lastFrost = frostBitmap
        }
        lastW = w
        lastH = h
        val sTex = sharpShader ?: return false
        val fTex = frostShader ?: return false

        return runCatching {
            sh.setInputShader("uSharp", sTex)
            sh.setInputShader("uFrost", fTex)
            sh.setFloatUniform("uDims", w, h)
            sh.setFloatUniform("uTime", timeSec)
            sh.setFloatUniform("uDensity", density)
            sh.setFloatUniform("uRMax", rMax)
            sh.setFloatUniform("uRefraction", refraction)
            sh.setFloatUniform("uHighlight", highlight)
            sh.setFloatUniform("uFrostHaze", frostHaze)
            sh.setFloatUniform("uTintAmount", tintAmount)
            sh.setFloatUniform("uTintColor", 0.02f, 0.03f, 0.06f)
            sh.setFloatUniform("uDrops", dropData)
            sh.setIntUniform("uDropCount", dropCount)
            sh.setFloatUniform("uTrails", trailData)
            sh.setFloatUniform("uTrailAlpha", trailAlpha)
            sh.setIntUniform("uTrailCount", trailCount)
            paint.shader = sh
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            true
        }.getOrDefault(false)
    }

    private fun makeCoverShader(bmp: Bitmap, targetW: Float, targetH: Float): BitmapShader {
        val bs = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = maxOf(targetW / bmp.width.coerceAtLeast(1), targetH / bmp.height.coerceAtLeast(1))
        val dx = (targetW - bmp.width * scale) * 0.5f
        val dy = (targetH - bmp.height * scale) * 0.5f
        matrix.reset()
        matrix.setScale(scale, scale)
        matrix.postTranslate(dx, dy)
        bs.setLocalMatrix(matrix)
        return bs
    }

    companion object {
        // Faithful AGSL port of Aceternity UI RaindropShader COMPOSITE pass:
        // - Dual resting mist droplet layers (staticLayer A + B) with life/evaporation
        // - Wiped-clear wet trails revealing sharp unblurred art + tiny beads inside
        // - Dynamic teardrop domes with exact height-field refraction, dark rim, 80-pow Blinn-Phong
        //   specular, warm lower catch-light, tint rgb(0.02, 0.03, 0.06), and subtle vignette
        private const val RAINDROP_COMPOSITE_AGSL = """
uniform shader uSharp;
uniform shader uFrost;
uniform float2 uDims;
uniform float uTime;
uniform float uDensity;
uniform float uRMax;
uniform float uRefraction;
uniform float uHighlight;
uniform float uFrostHaze;
uniform float uTintAmount;
uniform float3 uTintColor;
uniform float4 uDrops[28];
uniform int uDropCount;
uniform float4 uTrails[28];
uniform float uTrailAlpha[28];
uniform int uTrailCount;

float hash2(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, float3(p3.y, p3.z, p3.x) + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float2 staticLayer(float2 p, float t, float prob, float aaP, float seed) {
    float2 id = floor(p);
    float2 f = fract(p) - 0.5;
    float h1 = hash2(id + seed * 3.7);
    float h2 = hash2(id + seed * 3.7 + 31.7);
    float h3 = hash2(id + seed * 3.7 + 71.3);
    float h4 = hash2(id + seed * 3.7 + 113.9);
    float2 c = (float2(h1, h2) - 0.5) * 0.55;
    float2 d = f - c;
    float ph = fract(t * 0.06 * (0.6 + 0.8 * h3) + h4 * 7.0);
    float life = smoothstep(0.0, 0.04, ph) * (1.0 - smoothstep(0.55, 1.0, ph));
    float on = step(1.0 - prob, h4) * step(0.001, life);
    float r = max((0.07 + 0.15 * h3 * h3) * sqrt(life), 0.0001);
    float len = length(d);
    float mask = (1.0 - smoothstep(r - aaP, r, len)) * on;
    float k = min(len / r, 1.0);
    return float2(sqrt(max(1.0 - k * k, 0.0)) * r * on, mask);
}

float2 beadLayer(float2 p, float aaP, float trail) {
    float2 id = floor(p);
    float2 f = fract(p) - 0.5;
    float h1 = hash2(id + 211.0);
    float h2 = hash2(id + 241.7);
    float h3 = hash2(id + 271.3);
    float h4 = hash2(id + 307.9);
    float2 d = f - (float2(h1, h2) - 0.5) * 0.5;
    float rr = (0.08 + 0.12 * h3) * clamp((trail - 0.12) * 1.5, 0.0, 1.0);
    float on = step(0.45, h4) * step(0.01, rr);
    float r = max(rr, 0.0001);
    float len = length(d);
    float mask = (1.0 - smoothstep(r - aaP, r, len)) * on;
    float k = min(len / r, 1.0);
    return float2(sqrt(max(1.0 - k * k, 0.0)) * r * on, mask);
}

float2 mistAt(float2 p, float t, float aaP, float dens, float trail) {
    float wipe = 1.0 - clamp(trail * 1.6, 0.0, 1.0);
    float2 sA = staticLayer(p * 1.3 + float2(11.0, 7.0), t, mix(0.22, 0.80, dens), aaP * 1.3, 1.0);
    float2 sB = staticLayer(p * 2.7 + float2(3.0, 5.0), t, mix(0.28, 0.90, dens), aaP * 2.7, 2.0);
    float2 bd = beadLayer(p * 2.1 + float2(5.0, 9.0), aaP * 2.1, trail);
    float h = max(max(sA.x / 1.3, sB.x / 2.7) * wipe, bd.x / 2.1);
    float m = max(max(sA.y, sB.y) * wipe, bd.y);
    return float2(h, m);
}

float trailField(float2 pNorm, float aspect) {
    float tr = 0.0;
    for (int i = 0; i < 28; i++) {
        if (i < uTrailCount) {
            float4 seg = uTrails[i];
            float yMin = min(seg.y, seg.z);
            float yMax = max(seg.y, seg.z);
            float dy = clamp(pNorm.y, yMin, yMax) - pNorm.y;
            float dx = (pNorm.x - seg.x) * aspect;
            float dist = sqrt(dx * dx + dy * dy);
            float r = max(seg.w, 0.002);
            float v = (1.0 - smoothstep(r * 0.40, r * 0.85, dist)) * uTrailAlpha[i];
            tr = max(tr, v);
        }
    }
    return clamp(tr, 0.0, 1.0);
}

float2 dropField(float2 pNorm, float aspect, float aaH) {
    float maxH = 0.0;
    float maxCov = 0.0;
    for (int i = 0; i < 28; i++) {
        if (i < uDropCount) {
            float4 dp = uDrops[i];
            float r = dp.z;
            if (r > 0.0005) {
                float stretch = dp.w;
                float lx = (pNorm.x - dp.x) * aspect;
                float ly = pNorm.y - dp.y;
                float ea = ly < 0.0 ? ly / stretch : ly * 1.08;
                float ep = lx * (1.0 + 0.12 * clamp(ly / r, -1.0, 1.0));
                float len = sqrt(ea * ea + ep * ep);
                if (len < r + aaH) {
                    float cov = 1.0 - smoothstep(r - aaH, r, len);
                    float k = min(len / r, 1.0);
                    float hh = sqrt(max(1.0 - k * k, 0.0)) * r;
                    maxH = max(maxH, hh);
                    maxCov = max(maxCov, cov);
                }
            }
        }
    }
    return float2(maxH, maxCov);
}

half4 main(float2 fragCoord) {
    float2 dims = max(uDims, float2(1.0));
    float2 uv = fragCoord / dims;
    float aspect = dims.x / dims.y;
    float aaH = 1.2 / dims.y;

    float trail = trailField(uv, aspect);

    float cellW = max(uRMax * 5.0, 0.015);
    float2 mp = float2(uv.x * aspect, uv.y) / cellW;
    float aaP = 1.0 / (dims.y * cellW);

    float2 mC = mistAt(mp, uTime, aaP, uDensity, trail);
    float2 mR = mistAt(mp + float2(aaP, 0.0), uTime, aaP, uDensity, trail);
    float2 mD = mistAt(mp + float2(0.0, aaP), uTime, aaP, uDensity, trail);

    float2 dC = dropField(uv, aspect, aaH);
    float2 dR = dropField(uv + float2(1.0 / dims.x, 0.0), aspect, aaH);
    float2 dD = dropField(uv + float2(0.0, 1.0 / dims.y), aspect, aaH);

    float hC = max(dC.x, mC.x * cellW);
    float hR = max(dR.x, mR.x * cellW);
    float hD = max(dD.x, mD.x * cellW);

    float2 g = float2(hR - hC, hD - hC) * dims.y;
    float gl = length(g);
    g = g * min(1.0, 4.0 / max(gl, 0.00001));
    float gm = length(g);
    float cov = clamp(max(dC.y, mC.y), 0.0, 1.0);

    // Real inverted/minified lens offset through water dome
    float2 offUv = -g * uRefraction * 2.75 * uRMax * cov / float2(aspect, 1.0);
    float2 sharpCoord = clamp((uv + offUv) * dims, float2(0.0), dims - float2(1.0));
    float3 sharp = float3(uSharp.eval(sharpCoord).rgb);

    // Frosted glass backdrop with haze and subtle glass grain
    float3 blur = float3(uFrost.eval(clamp(fragCoord, float2(0.0), dims - float2(1.0))).rgb);
    float grain = (hash2(floor(fragCoord) + 7.13) - 0.5) * 0.035;
    float3 frost = mix(blur, float3(1.0), uFrostHaze * 0.14) + float3(grain);

    // Reveal sharp image inside drops & wiped-clear wet trails
    float clr = clamp(max(cov, trail * 0.90), 0.0, 1.0);
    float3 rgb = mix(frost, sharp, clr);

    // Exact Blinn-Phong specular highlight + lower catch-light + refractive dark rim
    float3 n = normalize(float3(-g, 1.0));
    float3 L = normalize(float3(-0.45, -0.75, 0.6));
    float3 Hh = normalize(L + float3(0.0, 0.0, 1.0));
    float spec = pow(max(dot(n, Hh), 0.0001), 80.0) * cov;
    float catchLight = pow(max(dot(n, normalize(float3(0.35, 0.85, 0.5))), 0.0001), 6.0) * cov * 0.12;
    float dark = smoothstep(1.4, 4.0, gm) * cov;

    rgb = rgb * (1.0 - dark * 0.50);
    rgb = rgb * (1.0 - uTintAmount) + uTintColor * uTintAmount;
    rgb = rgb + float3((spec * 1.4 + catchLight) * uHighlight);

    // Subtle cool cinematic vignette matching RaindropShaderDemo scrim
    float vr = length((uv - 0.5) * 2.0) / 1.41421356;
    float vAmt = smoothstep(0.32, 1.0, vr) * 0.34;
    rgb = mix(rgb, float3(0.04, 0.07, 0.10), vAmt);
    rgb = clamp(rgb, float3(0.0), float3(1.0));
    return half4(half3(rgb), 1.0);
}
"""
    }
}
