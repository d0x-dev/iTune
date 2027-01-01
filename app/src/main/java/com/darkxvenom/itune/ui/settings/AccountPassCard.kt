/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Brushed-metal reflective surface shader, chamfer bevel, studio softboxes,
 * and tilt/glare physics adapted from React Bits' `<ReflectiveCard />` for Jetpack Compose.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.settings

import android.content.Context
import android.graphics.Paint as FrameworkPaint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.darkxvenom.itune.data.auth.YouTubeAccountUiState
import com.darkxvenom.itune.ui.artist.components.backdrop.RuntimeShader
import com.darkxvenom.itune.ui.artist.components.backdrop.asComposeShader
import com.darkxvenom.itune.ui.artist.components.backdrop.isRuntimeShaderSupported
import com.darkxvenom.itune.ui.artist.haptics.Haptic
import com.darkxvenom.itune.ui.artist.haptics.rememberHaptics
import com.darkxvenom.itune.ui.theme.LocalAppFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ───────────────────────────── Motion (compass / orientation) ─────────────────────────────

/**
 * Smoothed phone-orientation values for the account card. Read inside graphicsLayer / draw
 * lambdas so sensor ticks invalidate the draw phase without recomposing the scrolling screen.
 */
@Stable
internal class CardMotionState {
    /** Pitch delta against the held pose, -1..1. Drives rotationX. */
    var tiltX by mutableFloatStateOf(0f)

    /** Roll delta against the held pose, -1..1. Drives rotationY. */
    var tiltY by mutableFloatStateOf(0f)

    /** Heading delta against the held pose, -1..1. */
    var heading by mutableFloatStateOf(0f)

    /** Absolute compass azimuth in radians (0 = north). */
    var azimuthRad by mutableFloatStateOf(0f)

    /** Whole-degree compass heading, 0..359, updated in 2 degree steps. */
    var headingDeg by mutableIntStateOf(0)
}

private const val TWO_PI_F = (2.0 * PI).toFloat()
private const val PI_F = PI.toFloat()

private fun wrapPi(angle: Float): Float {
    var x = angle
    while (x > PI_F) x -= TWO_PI_F
    while (x < -PI_F) x += TWO_PI_F
    return x
}

private class CardSensorListener(private val motion: CardMotionState) : SensorEventListener {
    private val rot = FloatArray(9)
    private val remapped = FloatArray(9)
    private val orientation = FloatArray(3)
    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false

    private var ready = false
    private var basePitch = 0f
    private var baseRoll = 0f
    private var baseAzimuth = 0f
    private var smoothX = 0f
    private var smoothY = 0f
    private var smoothHeading = 0f
    private var sinAz = 0f
    private var cosAz = 1f

    fun reset() {
        ready = false
        hasGravity = false
        hasGeomagnetic = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rot, event.values)
                consume()
            }
            Sensor.TYPE_ACCELEROMETER -> {
                lowPass(gravity, event.values, hasGravity, 0.2f)
                hasGravity = true
                if (hasGeomagnetic && SensorManager.getRotationMatrix(rot, null, gravity, geomagnetic)) consume()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                lowPass(geomagnetic, event.values, hasGeomagnetic, 0.25f)
                hasGeomagnetic = true
                if (hasGravity && SensorManager.getRotationMatrix(rot, null, gravity, geomagnetic)) consume()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun lowPass(target: FloatArray, values: FloatArray, seeded: Boolean, alpha: Float) {
        if (!seeded) {
            target[0] = values[0]; target[1] = values[1]; target[2] = values[2]
        } else {
            target[0] += (values[0] - target[0]) * alpha
            target[1] += (values[1] - target[1]) * alpha
            target[2] += (values[2] - target[2]) * alpha
        }
    }

    private fun consume() {
        val pitch = atan2(rot[7], rot[8])
        val roll = asin(rot[6].coerceIn(-1f, 1f))
        val source = if (abs(rot[8]) < 0.7f &&
            SensorManager.remapCoordinateSystem(rot, SensorManager.AXIS_X, SensorManager.AXIS_Z, remapped)
        ) remapped else rot
        SensorManager.getOrientation(source, orientation)
        val azimuth = orientation[0]

        if (!ready) {
            ready = true
            basePitch = pitch
            baseRoll = roll
            baseAzimuth = azimuth
            sinAz = sin(azimuth)
            cosAz = cos(azimuth)
        }
        basePitch += (pitch - basePitch) * 0.004f
        baseRoll += (roll - baseRoll) * 0.004f
        baseAzimuth += wrapPi(azimuth - baseAzimuth) * 0.004f

        val dPitch = (pitch - basePitch).coerceIn(-0.6f, 0.6f) / 0.6f
        val dRoll = (roll - baseRoll).coerceIn(-0.6f, 0.6f) / 0.6f
        val dHeading = wrapPi(azimuth - baseAzimuth).coerceIn(-0.8f, 0.8f) / 0.8f

        smoothX += (dPitch - smoothX) * 0.14f
        smoothY += (dRoll - smoothY) * 0.14f
        smoothHeading += (dHeading - smoothHeading) * 0.10f
        sinAz += (sin(azimuth) - sinAz) * 0.12f
        cosAz += (cos(azimuth) - cosAz) * 0.12f

        if (abs(smoothX - motion.tiltX) > 0.002f) motion.tiltX = smoothX
        if (abs(smoothY - motion.tiltY) > 0.002f) motion.tiltY = smoothY
        if (abs(smoothHeading - motion.heading) > 0.002f) motion.heading = smoothHeading

        val az = atan2(sinAz, cosAz)
        if (abs(wrapPi(az - motion.azimuthRad)) > 0.004f) motion.azimuthRad = az
        val deg = (((Math.toDegrees(az.toDouble()) + 360.0) % 360.0) / 2.0).roundToInt() * 2 % 360
        if (deg != motion.headingDeg) motion.headingDeg = deg
    }
}

/** Registers orientation sensors only while the screen is RESUMED. No sensor = graceful no-op. */
@Composable
internal fun rememberCardMotion(): CardMotionState {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val motion = remember { CardMotionState() }
    DisposableEffect(context, owner) {
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotation = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accel = if (rotation == null) sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
        val magnet = if (rotation == null) sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) else null
        val usable = sm != null && (rotation != null || (accel != null && magnet != null))
        if (!usable || sm == null) {
            onDispose { }
        } else {
            val listener = CardSensorListener(motion)
            var registered = false
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> if (!registered) {
                        registered = true
                        listener.reset()
                        if (rotation != null) {
                            sm.registerListener(listener, rotation, SensorManager.SENSOR_DELAY_GAME)
                        } else {
                            sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME)
                            sm.registerListener(listener, magnet, SensorManager.SENSOR_DELAY_GAME)
                        }
                    }
                    Lifecycle.Event.ON_PAUSE -> if (registered) {
                        registered = false
                        sm.unregisterListener(listener)
                    }
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose {
                owner.lifecycle.removeObserver(observer)
                if (registered) {
                    registered = false
                    sm.unregisterListener(listener)
                }
            }
        }
    }
    return motion
}

// ───────────────────────────── ReflectiveCard AGSL Shader ─────────────────────────────

private val CardBaseColor = Color(0xFF1D1C22)
private val CardInkColor = Color(0xFFF4F4F5)
private val CardMutedColor = Color(0x99F4F4F5)
private val CardStatusGreen = Color(0xFF22C55E)
private val CardShape = RoundedCornerShape(24.dp)
private val TileShape = RoundedCornerShape(12.dp)

private const val REFLECTIVE_AGSL = """
uniform float2 uSize;
uniform float uRadius;
uniform float uScale;
uniform float3 uRot0;
uniform float3 uRot1;
uniform float3 uRot2;
uniform float uBlur;
uniform float uRough;
uniform float uMetal;
uniform float uWarp;
uniform float uWarpScale;
uniform float uShine;
uniform float uBevel;
uniform float uGlare;
uniform float2 uPointer;

float hash(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, float3(p3.y, p3.z, p3.x) + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float2 hash2(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * float3(0.1031, 0.103, 0.0973));
    p3 += dot(p3, float3(p3.y, p3.z, p3.x) + 33.33);
    return fract((float2(p3.x, p3.x) + float2(p3.y, p3.z)) * float2(p3.z, p3.y)) * 2.0 - 1.0;
}

float3 gradientNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float2 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    float2 ga = hash2(i);
    float2 gb = hash2(i + float2(1.0, 0.0));
    float2 gc = hash2(i + float2(0.0, 1.0));
    float2 gd = hash2(i + float2(1.0, 1.0));
    float va = dot(ga, f);
    float vb = dot(gb, f - float2(1.0, 0.0));
    float vc = dot(gc, f - float2(0.0, 1.0));
    float vd = dot(gd, f - float2(1.0, 1.0));
    float k = va - vb - vc + vd;
    float value = va + u.x * (vb - va) + u.y * (vc - va) + u.x * u.y * k;
    float2 slope = ga + u.x * (gb - ga) + u.y * (gc - ga) + u.x * u.y * (ga - gb - gc + gd) + du * (float2(u.y, u.x) * k + float2(vb, vc) - va);
    return float3(value, slope.x, slope.y);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float erfApprox(float x) {
    float x2 = x * x;
    float s = x >= 0.0 ? 1.0 : -1.0;
    return s * sqrt(max(1.0 - exp(-x2 * (1.2732395 + 0.147 * x2) / (1.0 + 0.147 * x2)), 0.0));
}

float band(float x, float halfWidth, float sigma) {
    float s = 1.4142136 * max(sigma, 0.0001);
    return 0.5 * (erfApprox((x + halfWidth) / s) - erfApprox((x - halfWidth) / s));
}

float strip(float2 q, float2 center, float2 dir, float halfWidth, float2 sigma) {
    float2 normal = float2(-dir.y, dir.x);
    return band(dot(q - center, normal), halfWidth, length(sigma * normal));
}

float softbox(float2 q, float2 sigma) {
    float2 sweep = normalize(float2(0.5, 0.86));
    float key = strip(q, float2(-0.1, -0.16), sweep, 0.022, sigma + 0.018);
    float top = band(q.y + 0.6, 0.12, sigma.y + 0.05);
    float side = band(q.x - 0.46, 0.05, sigma.x + 0.05);
    return key + top * 0.8 + side * 0.35;
}

float room(float2 q, float2 sigma) {
    float2 sweep = normalize(float2(0.5, 0.86));
    float fall = smoothstep(-0.55, 0.5, q.y);
    float flag = strip(q, float2(0.24, -0.02), sweep, 0.09, sigma + 0.08);
    return mix(0.85, 0.12, fall) * (1.0 - 0.6 * flag);
}

float3 mulRot(float3 v) {
    return float3(
        uRot0.x * v.x + uRot1.x * v.y + uRot2.x * v.z,
        uRot0.y * v.x + uRot1.y * v.y + uRot2.y * v.z,
        uRot0.z * v.x + uRot1.z * v.y + uRot2.z * v.z
    );
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord / uScale - uSize * 0.5;
    float2 halfSize = uSize * 0.5;
    float r = min(uRadius, min(halfSize.x, halfSize.y));
    float2 corner = abs(p) - halfSize + r;
    float2 side = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
    float d;
    float2 outward;
    if (corner.x > 0.0 && corner.y > 0.0) {
        d = length(corner) - r;
        outward = normalize(corner) * side;
    } else if (corner.x > corner.y) {
        d = corner.x - r;
        outward = float2(side.x, 0.0);
    } else {
        d = corner.y - r;
        outward = float2(0.0, side.y);
    }
    float coverage = clamp(0.5 - d * uScale, 0.0, 1.0);

    float chamferWidth = min(uBevel, max(r, 1.0));
    float chamfer = chamferWidth > 0.01 ? 1.0 - smoothstep(0.0, chamferWidth, -d) : 0.0;
    float2 slope = outward * chamfer;

    float2 wp = p / (220.0 * uWarpScale);
    float3 w1 = gradientNoise(wp);
    float3 w2 = gradientNoise(wp * 2.07 + 13.7);
    float2 ripple = (w1.yz + w2.yz * 0.5) * uWarp;
    slope += ripple * 0.008;

    float grain = valueNoise(float2(p.x * 0.008, p.y * 0.55)) * 0.45
        + valueNoise(float2(p.x * 0.019 + 3.7, p.y * 0.23)) * 0.35
        + valueNoise(float2(p.x * 0.004 + 9.2, p.y * 0.09)) * 0.2;
    float brush = uRough * uRough;
    slope.y += (grain - 0.5) * brush * 0.004;

    float3 normal = mulRot(normalize(float3(slope, 1.0)));
    float3 position = mulRot(float3(p, 0.0));
    float viewDist = 900.0;
    float3 view = normalize(position - float3(0.0, 0.0, viewDist));
    float3 bounce = reflect(view, normal);
    float2 q = bounce.xy / max(bounce.z, 0.2);

    float blurTerm = uBlur / viewDist;
    float2 sigma = float2(sqrt(blurTerm * blurTerm + 0.00001), sqrt(blurTerm * blurTerm + 0.00001)) + float2(0.004, 0.05) * uRough;

    float sceneVal = room(q, sigma) * (1.0 + (grain - 0.5) * brush * 0.3);

    float2 toPointer = (uPointer - p) / (120.0 + uBlur * 4.0);
    float2 spread = toPointer * float2(1.0, 1.0 / (1.0 + 2.5 * uRough));
    float reach = dot(spread, spread);
    float glint = max(1.0 + 3.0 * dot(slope, toPointer), 0.0);
    float glare = (exp(-reach * 1.6) + exp(-reach * 0.35) * 0.15) * glint * uGlare * (1.0 + 0.8 * (grain - 0.5) * brush);
    float highlight = (softbox(q, sigma) * uShine + glare) * mix(0.4, 1.0, uMetal);

    float3 col = float3(0.005, 0.005, 0.006) + float3(sceneVal * 0.05 * uMetal + highlight * 0.36);
    col = min(col, 0.7) + 0.3 * (1.0 - exp(-max(col - 0.7, 0.0) / 0.3));
    col = pow(clamp(col, 0.00001, 1.0), float3(1.0 / 2.2));
    col += (hash(fragCoord) - 0.5) / 255.0;
    col = clamp(col, 0.0, 1.0);
    return half4(half3(col * coverage), half(coverage));
}
"""

private fun formatAccountIdNumber(accountId: String, displayName: String): String {
    val seed = "${accountId.ifBlank { displayName }}|itune".toByteArray(Charsets.UTF_8)
    var hash = 1125899906842597L
    for (b in seed) {
        hash = 31L * hash + (b.toLong() and 0xFFL)
    }
    val positive = abs(hash % 1_000_000_000_000L).let { if (it < 100_000_000_000L) it + 800_000_000_000L else it }
    val digits = positive.toString().padStart(12, '0').take(12)
    return "${digits.substring(0, 4)} ${digits.substring(4, 8)} ${digits.substring(8, 12)}"
}

/**
 * Exact Jetpack Compose port of React Bits' `<ReflectiveCard />` (dark brushed-metal theme):
 * - Vertical 320×500 proportion (`aspectRatio = 0.64f`, `24.dp` corners).
 * - Live AGSL brushed-metal reflection shader with studio softbox sweep, bevel chamfer, surface
 *   warp, brushed grain, and glare following both device tilt/compass and touch (API 33+), plus
 *   a layered brushed-metal Compose fallback on API 24–32 (Android 9 safe).
 * - Top left Verified badge, top right green status chip, bottom identity (`name` + `role`),
 *   footer monospace `ID number`, and raised metallic `44.dp` Fingerprint tile.
 */
@Composable
internal fun AppleAccountPassCard(
    displayName: String,
    avatarId: Int,
    ytAccount: YouTubeAccountUiState,
    likedCount: Int,
    playlistsCount: Int,
    cachedCount: Int,
    eqActive: Boolean,
    spotifyConnected: Boolean,
    onOpenAvatar: () -> Unit,
    accountId: String = "",
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_VARIABLE")
    val keepCompat = avatarId + likedCount + playlistsCount + cachedCount + (if (eqActive) 1 else 0) + (if (spotifyConnected) 1 else 0)

    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val fontFamily = LocalAppFontFamily.current
    val motion = rememberCardMotion()

    // Intro fade/lift + diagonal light sweep matching ReflectiveCard intro={true}
    val presence = remember { Animatable(0f) }
    val introTiltX = remember { Animatable(0.62f) }
    val introTiltY = remember { Animatable(-0.55f) }
    val introGlare = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        launch {
            presence.animateTo(1f, tween(650, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
        }
        launch {
            introTiltX.animateTo(0f, tween(1400, easing = CubicBezierEasing(0.25f, 0.9f, 0.35f, 1f)))
        }
        launch {
            introTiltY.animateTo(0f, tween(1400, easing = CubicBezierEasing(0.25f, 0.9f, 0.35f, 1f)))
        }
        launch {
            delay(180L)
            introGlare.animateTo(0f, tween(1220, easing = CubicBezierEasing(0.25f, 0.9f, 0.35f, 1f)))
        }
    }

    var touchActive by remember { mutableStateOf(false) }
    var pointerNx by remember { mutableFloatStateOf(0f) }
    var pointerNy by remember { mutableFloatStateOf(0f) }

    val smoothNx by animateFloatAsState(
        targetValue = if (touchActive) pointerNx else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 120f),
        label = "rcTiltX",
    )
    val smoothNy by animateFloatAsState(
        targetValue = if (touchActive) pointerNy else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 120f),
        label = "rcTiltY",
    )
    val touchGlare by animateFloatAsState(
        targetValue = if (touchActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 160f),
        label = "rcGlare",
    )

    val shaderObj = remember {
        if (isRuntimeShaderSupported()) {
            runCatching { RuntimeShader(REFLECTIVE_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val frameworkPaint = remember { FrameworkPaint(FrameworkPaint.ANTI_ALIAS_FLAG) }

    val badgeLabel = if (ytAccount.isSignedIn) "Verified" else "iTune Pass"
    val statusLabel = if (ytAccount.isSignedIn) "Synced" else "Active"
    val roleLabel = when {
        ytAccount.isSignedIn && ytAccount.accountHandle.isNotBlank() -> ytAccount.accountHandle
        ytAccount.isSignedIn && ytAccount.accountEmail.isNotBlank() -> ytAccount.accountEmail
        ytAccount.isSignedIn -> "YouTube Music · Connected"
        else -> "iTune Listener"
    }
    val idValue = remember(accountId, displayName) { formatAccountIdNumber(accountId, displayName) }
    val cameraDist = 14f * density.density

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 304.dp)
                .fillMaxWidth()
                .aspectRatio(0.64f)
                .graphicsLayer {
                    val nx = (motion.tiltY + smoothNx + introTiltX.value).coerceIn(-1f, 1f)
                    val ny = (-motion.tiltX + smoothNy + introTiltY.value).coerceIn(-1f, 1f)
                    cameraDistance = cameraDist
                    rotationX = ny * 12f
                    rotationY = -nx * 12f
                    val ease = presence.value
                    alpha = ease
                    translationY = (1f - ease) * 14.dp.toPx()
                    shadowElevation = 24.dp.toPx()
                    shape = CardShape
                    ambientShadowColor = Color.Black
                    spotShadowColor = Color.Black
                }
                .semantics { contentDescription = "Reflective account card for $displayName" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        touchActive = true
                        pointerNx = ((down.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                        pointerNy = ((down.position.y / h) * 2f - 1f).coerceIn(-1f, 1f)
                        var movedVertically = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dx = abs(change.position.x - down.position.x)
                            val dy = abs(change.position.y - down.position.y)
                            if (!movedVertically && dy > 22f && dy > dx * 1.4f) {
                                // Yield vertical scroll back to the parent screen
                                movedVertically = true
                                break
                            }
                            pointerNx = ((change.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                            pointerNy = ((change.position.y / h) * 2f - 1f).coerceIn(-1f, 1f)
                        }
                        touchActive = false
                    }
                }
                .clip(CardShape)
                .background(CardBaseColor)
                .drawBehind {
                    val nx = (motion.tiltY + smoothNx + introTiltX.value).coerceIn(-1f, 1f)
                    val ny = (-motion.tiltX + smoothNy + introTiltY.value).coerceIn(-1f, 1f)
                    val glareAmt = 0.5f * maxOf(touchGlare, introGlare.value * 0.85f, (abs(motion.tiltY) + abs(motion.tiltX)) * 0.45f).coerceIn(0f, 1f)
                    val rx = ny * 12f * (PI.toFloat() / 180f)
                    val ry = -nx * 12f * (PI.toFloat() / 180f)
                    val scale = density.density.coerceAtLeast(1f)
                    val widthDp = size.width / scale
                    val heightDp = size.height / scale
                    val pX = nx * widthDp * 0.5f
                    val pY = ny * heightDp * 0.5f

                    if (shaderObj != null) {
                        val cx = cos(rx)
                        val sx = sin(rx)
                        val cy = cos(ry)
                        val sy = sin(ry)
                        drawIntoCanvas { canvas ->
                            shaderObj.setFloatUniform("uSize", widthDp, heightDp)
                            shaderObj.setFloatUniform("uRadius", 24f)
                            shaderObj.setFloatUniform("uScale", scale)
                            shaderObj.setFloatUniform("uRot0", cy, sx * sy, -cx * sy)
                            shaderObj.setFloatUniform("uRot1", 0f, cx, sx)
                            shaderObj.setFloatUniform("uRot2", sy, -sx * cy, cx * cy)
                            shaderObj.setFloatUniform("uBlur", 6f)
                            shaderObj.setFloatUniform("uRough", 0.30f)
                            shaderObj.setFloatUniform("uMetal", 1f)
                            shaderObj.setFloatUniform("uWarp", 0.60f)
                            shaderObj.setFloatUniform("uWarpScale", 1f)
                            shaderObj.setFloatUniform("uShine", 1f)
                            shaderObj.setFloatUniform("uBevel", 3f)
                            shaderObj.setFloatUniform("uGlare", glareAmt)
                            shaderObj.setFloatUniform("uPointer", pX, pY)
                            frameworkPaint.shader = shaderObj.asComposeShader()
                            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, frameworkPaint)
                            frameworkPaint.shader = null
                        }
                    } else {
                        drawBrushedMetalFallback(nx = nx, ny = ny, glareAmt = glareAmt)
                    }
                },
        ) {
            // Exact ReflectiveCard content stack
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
            ) {
                // Header: Verified badge (left) + Active/Synced status chip (right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = CardInkColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = badgeLabel,
                            fontFamily = fontFamily,
                            color = CardInkColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 20.sp,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(CardStatusGreen),
                        )
                        Text(
                            text = statusLabel,
                            fontFamily = fontFamily,
                            color = CardMutedColor,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                // Bottom-aligned Identity
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = displayName,
                        fontFamily = fontFamily,
                        color = CardInkColor,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.02).em,
                        lineHeight = 27.6.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = roleLabel,
                        fontFamily = fontFamily,
                        color = CardMutedColor,
                        fontSize = 14.sp,
                        lineHeight = 19.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(24.dp))

                // Footer: Monospace ID number + raised metallic 44dp Fingerprint tile
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "ID number",
                            fontFamily = fontFamily,
                            color = CardMutedColor,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                        Text(
                            text = idValue,
                            color = CardInkColor,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.02.em,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(
                                elevation = 8.dp,
                                shape = TileShape,
                                ambientColor = Color.Black.copy(alpha = 0.7f),
                                spotColor = Color.Black.copy(alpha = 0.7f),
                            )
                            .clip(TileShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF3A3644), Color(0xFF27242F)),
                                ),
                            )
                            .border(
                                width = 0.8.dp,
                                brush = Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = 0.14f),
                                    0.35f to Color.White.copy(alpha = 0.07f),
                                    1f to Color.White.copy(alpha = 0.05f),
                                ),
                                shape = TileShape,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                haptics.play(Haptic.Tap)
                                onOpenAvatar()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = "Edit avatar",
                            tint = CardMutedColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Outer specular rim overlay matching .reflective-card__rim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 0.9.dp,
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.14f),
                            0.18f to Color.White.copy(alpha = 0.07f),
                            1f to Color.White.copy(alpha = 0.07f),
                        ),
                        shape = CardShape,
                    ),
            )
        }
    }
}

private fun DrawScope.drawBrushedMetalFallback(nx: Float, ny: Float, glareAmt: Float) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color(0xFF2A2930),
            0.48f to Color(0xFF1D1C22),
            1f to Color(0xFF0E0E12),
        ),
    )
    // Subtle diagonal softbox key strip sweeping with tilt
    val bandW = w * 0.42f
    val startX = (0.5f + nx * 0.45f) * (w + bandW) - bandW
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent),
            start = Offset(startX, -h * 0.1f),
            end = Offset(startX + bandW * 1.15f, h * 0.9f),
        ),
    )
    // Top softbox sheen
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.11f),
            0.28f to Color.Transparent,
        ),
    )
    // Subtle horizontal brushed-metal grain lines
    val step = 3.dp.toPx()
    var y = 0f
    var row = 0
    while (y < h) {
        val alpha = if (row % 3 == 0) 0.022f else 0.010f
        drawRect(
            color = Color.White.copy(alpha = alpha),
            topLeft = Offset(0f, y),
            size = Size(w, 1.dp.toPx()),
        )
        y += step
        row++
    }
    // Pointer/tilt glare spot
    if (glareAmt > 0.01f) {
        val gx = w * (0.5f + nx * 0.42f)
        val gy = h * (0.45f + ny * 0.40f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.24f * glareAmt), Color.Transparent),
                center = Offset(gx, gy),
                radius = w * 0.72f,
            ),
        )
    }
    // Inner bevel chamfer glow
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.24f),
            0.5f to Color.White.copy(alpha = 0.05f),
            1f to Color.White.copy(alpha = 0.14f),
        ),
        cornerRadius = CornerRadius(24.dp.toPx()),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
    )
}
