/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Audio Pipeline sheet, timeline beam animation, and FloatingCard layout ported from
 * justshivv/Opentune (SignalPath.kt & FloatingCard.kt, commit ee7287c7:
 * "Signal path: an encoded stream says the effects are bypassed").
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.ui.player

import android.media.AudioManager
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darkxvenom.itune.audio.AudioDeviceCategory
import com.darkxvenom.itune.audio.AudioEngineManager
import com.darkxvenom.itune.audio.AudioOutputManager
import com.darkxvenom.itune.audio.PipelineTelemetry
import com.darkxvenom.itune.audio.StreamTraceStore
import com.darkxvenom.itune.backend.MusicCacheManager
import com.darkxvenom.itune.backend.MusicPlayerState
import com.darkxvenom.itune.backend.MusicTrack
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val RAIL_WIDTH = 44.dp
private val NODE_SIZE = 32.dp
private val NODE_CENTER = 30.dp
private const val BEAM_DP_PER_S = 260f
private const val BEAM_REST_MS = 700L
private const val BEAM_FADE = 0.35f
private const val EXIT_MS = 200L
private const val FLING_VELOCITY = 1400f
private val SHEET_MAX_WIDTH = 640.dp

private val SheetSurface = Color(0xFF141416)
private val SheetInk = Color(0xFFF5F5F7)
private val SheetMuted = Color(0xFF9E9EA6)
private val SheetDivider = Color(0xFF3A3A3E)

/**
 * Every stage the sound passes through, from the stream to the speaker:
 * track info, decoder, resampler, DSP and output, each a node on one rail
 * with what the player reports about it. A glowing beam travels down the rail,
 * orbits 1.5 turns round each intermediate node ring, and finishes 1 turn on
 * the final output ring before fading out.
 *
 * Ported from justshivv/Opentune `SignalPath.kt` (commit ee7287c7).
 */
@Composable
fun SignalPathSheet(
    track: MusicTrack?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val am = remember(context) { context.getSystemService(AudioManager::class.java) }
    val engine by AudioEngineManager.state.collectAsStateWithLifecycle()
    val output by AudioOutputManager.state.collectAsStateWithLifecycle()
    val pipe by PipelineTelemetry.state.collectAsStateWithLifecycle()
    val traces by StreamTraceStore.traces.collectAsStateWithLifecycle()

    var liveFormat by remember { mutableStateOf(MusicPlayerState.liveAudioFormat()) }
    LaunchedEffect(track?.id) {
        while (true) {
            liveFormat = MusicPlayerState.liveAudioFormat()
            delay(1000L)
        }
    }

    val trace = track?.let { traces[it.id] }
    val fmt = liveFormat
    val mixerRate = remember(am) { am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() }
    val volume = remember(am, liveFormat) { am?.getStreamVolume(AudioManager.STREAM_MUSIC) }
    val maxVolume = remember(am) { am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }

    val traceQuality = trace?.quality.orEmpty()
    val codec = fmt?.sampleMimeType?.lowercase(Locale.ROOT)?.let { m ->
        when {
            "flac" in m -> "FLAC"
            "alac" in m -> "ALAC"
            "mp4a" in m || "aac" in m -> "AAC"
            "opus" in m -> "Opus"
            "vorbis" in m -> "Vorbis"
            "mpeg" in m -> "MP3"
            "eac3" in m || "ec3" in m -> "E-AC-3"
            "raw" in m -> "PCM"
            else -> m.substringAfter('/').uppercase(Locale.ROOT)
        }
    } ?: when {
        traceQuality.contains("FLAC", true) -> "FLAC"
        traceQuality.contains("ALAC", true) -> "ALAC"
        traceQuality.contains("AAC", true) -> "AAC"
        traceQuality.contains("Opus", true) -> "Opus"
        traceQuality.contains("MP3", true) -> "MP3"
        else -> null
    }

    val isLossless = codec?.let { c ->
        listOf("FLAC", "ALAC", "WAV", "AIFF", "DSD", "WavPack", "APE").any { c.contains(it, ignoreCase = true) }
    } == true || traceQuality.contains("lossless", true)

    val bits = when {
        traceQuality.contains("24-bit", true) -> 24
        traceQuality.contains("16-bit", true) -> 16
        traceQuality.contains("32-bit", true) -> 32
        isLossless -> 16
        else -> null
    }
    val traceRateHz = remember(traceQuality) {
        Regex("""(\d+(?:\.\d+)?)\s*kHz""", RegexOption.IGNORE_CASE)
            .find(traceQuality)
            ?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 1000).toInt() }
    }
    val traceKbps = remember(traceQuality) {
        Regex("""(\d+)\s*kbps""", RegexOption.IGNORE_CASE)
            .find(traceQuality)
            ?.groupValues?.get(1)?.toIntOrNull()
    }

    val rate = fmt?.sampleRate?.takeIf { it > 0 } ?: traceRateHz
    val channels = fmt?.channelCount?.takeIf { it > 0 } ?: pipe.outputChannels
    val kbps = fmt?.bitrate?.takeIf { it > 0 }?.div(1000) ?: traceKbps
    val pcmKbps = if (isLossless && bits != null && rate != null && channels != null) {
        bits.toLong() * rate * channels / 1000L
    } else null

    val locked = engine.bypassAllEffects || (engine.bitPerfectEnabled && engine.bitPerfectActive)
    val directActive = output.bitPerfectEnabled && output.bitPerfectActive
    val trackRate = pipe.outputSampleRateHz ?: rate
    val encoded = !directActive && pipe.encoded
    val resampled = !directActive && !encoded && trackRate != null && mixerRate != null && trackRate != mixerRate

    val dspStages = buildList {
        if (engine.eqEnabled) add("Equalizer")
        if (engine.dolbyAtmosEnabled) add("Dolby Atmos")
        if (engine.spatialAudioEnabled) add("Stereo widening")
        if (engine.stage.enabled) add("3D sound")
        else if (engine.eightDAudioEnabled) add("${engine.eightDAudioLevel}D")
        if (engine.djEnabled) add("DJ Studio")
        if (engine.reverb.enabled) add("Reverb")
        if (engine.lowPassAlwaysOn || engine.lowPassFilterActive) add("Low-Pass")
    }

    val sourceLabel = trace?.source
        ?: track?.let { MusicCacheManager.cachedSource(it.id)?.let { s -> "Local cache ($s)" } }
        ?: "Waiting for the stream"

    val outputIcon = when (output.activeDevice?.category) {
        AudioDeviceCategory.BLUETOOTH_BUDS -> Icons.Rounded.BluetoothAudio
        AudioDeviceCategory.WIRED_OR_USB_HEADPHONE -> Icons.Rounded.Headphones
        AudioDeviceCategory.USB_DAC -> Icons.Rounded.Usb
        AudioDeviceCategory.CAST_DEVICE -> Icons.Rounded.Cast
        AudioDeviceCategory.HEARING_AID -> Icons.Rounded.Hearing
        else -> Icons.Rounded.Speaker
    }

    val pcmFormatLabel = pipe.outputEncoding ?: if (directActive && bits == 24) "24-bit PCM" else "16-bit PCM"
    val speed = engine.playbackSpeed
    val pitch = engine.pitch
    val tempoText = if (speed == 1f && pitch == 1f) {
        "1.00x"
    } else {
        "%.2fx speed, %.2fx pitch".format(Locale.ROOT, speed, pitch)
    }
    val loudnessText = when {
        encoded && engine.normalizationEnabled -> "Bypassed"
        !engine.normalizationEnabled -> "Off"
        locked -> "Bypassed for bit-perfect output"
        else -> {
            val gainDb = engine.activeAppliedGainMb / 100f
            if (engine.activeAppliedGainMb != 0) {
                "%+.1f dB (%s)".format(Locale.ROOT, gainDb, engine.normalizationProfile.label)
            } else {
                "Waiting for a measurement"
            }
        }
    }

    val bitPerfectLine: Pair<String, String>? = when {
        output.bitPerfectActive && output.bitPerfectEnabled -> {
            "Bit-perfect" to (output.bitPerfectFormatLabel ?: output.activeDevice?.name ?: "Active")
        }
        output.bitPerfectEnabled && !output.usbDevicePresent -> {
            "Bit-perfect" to "Waiting for a USB DAC"
        }
        output.bitPerfectEnabled -> {
            "Bit-perfect" to (output.bitPerfectFormatLabel ?: "Standby")
        }
        else -> null
    }

    val stages = listOf(
        Stage(
            icon = Icons.Rounded.Description,
            title = "Track info",
            rows = emptyList(),
            content = {
                TrackInfo(
                    source = sourceLabel,
                    specs = listOfNotNull(
                        codec,
                        if (isLossless) bits?.let { "$it-bit" } else null,
                        rate?.let(::khz),
                        kbps?.takeIf { it > 0 }?.let { "$it kbps" },
                        channels?.let(::channelLabel),
                    ),
                    pcmKbps = pcmKbps,
                    steps = trace?.steps.orEmpty(),
                )
            },
        ),
        Stage(
            icon = Icons.Rounded.Memory,
            title = "Decoder",
            rows = listOfNotNull(
                "Decoder Name" to (pipe.decoderName ?: if (pipe.offload) "Hardware offload" else "Starting…"),
                pipe.decoderOutput?.let { "Format" to it },
            ),
        ),
        Stage(
            icon = Icons.Rounded.Tune,
            title = "Resampler",
            rows = listOf(
                "I/O Rate" to if (trackRate != null) {
                    "${khz(trackRate)} → ${khz(if (directActive || encoded) trackRate else mixerRate ?: trackRate)}"
                } else {
                    "Unknown"
                },
                "Type" to if (resampled) "Android mixer resampler" else "None",
                "Cutoff" to "—",
                "Quality" to when {
                    directActive -> "Bit-perfect"
                    resampled -> "Resampled"
                    else -> "Passthrough"
                },
            ),
        ),
        Stage(
            icon = Icons.Rounded.GraphicEq,
            title = "DSP",
            rows = listOfNotNull(
                if (encoded) null else "PCM Format" to pcmFormatLabel,
                "Effects" to if (encoded || locked || dspStages.isEmpty()) "Bypassed" else dspStages.joinToString(", "),
                "Tempo" to tempoText,
                "Loudness" to loudnessText,
                if (encoded) null else "Dither" to if (pcmFormatLabel == "Float32") "Bypassed (float)" else "TPDF, noise shaped",
                "System effects" to if (locked) "Closed" else "Open",
                pipe.bufferMs?.let { ms ->
                    "Buffer" to ("$ms ms" + (pipe.bufferFrames?.let { " ($it frames)" } ?: ""))
                },
            ),
        ),
        Stage(
            icon = outputIcon,
            title = "Output",
            rows = listOfNotNull(
                "Device" to (output.activeDevice?.name ?: output.activeSummary),
                if (directActive && bits != null && trackRate != null) {
                    "USB DAC" to "$bits-bit / ${khz(trackRate)}"
                } else {
                    "AudioTrack" to listOfNotNull(pcmFormatLabel, trackRate?.let(::khz)).joinToString(" / ")
                },
                if (!directActive && !encoded) {
                    mixerRate?.let { "System" to "AudioFlinger mixer, ${khz(it)}" }
                } else {
                    null
                },
                bitPerfectLine,
                if (volume != null && maxVolume != null) "Volume" to "$volume of $maxVolume" else null,
            ),
        ),
    )

    PipelineFloatingCard(
        title = "Audio Pipeline",
        subtitle = "Live signal path, decoder to output",
        onDismiss = onDismiss,
    ) {
        HorizontalDivider(color = SheetDivider.copy(alpha = 0.5f))
        Timeline(stages)
    }
}

@Composable
private fun PipelineFloatingCard(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    var open by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    var extra by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            open = false
            delay(EXIT_MS)
            dismiss()
        }
    }

    LaunchedEffect(Unit) {
        open = true
    }

    val shown by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = if (open) spring(dampingRatio = 1f, stiffness = 340f) else tween(EXIT_MS.toInt()),
        label = "pipelineCardShown",
    )

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.48f * shown.coerceIn(0f, 1f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::close,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val fullHeightPx = with(density) { maxHeight.toPx() }
            val halfHeightPx = fullHeightPx * 0.62f
            val range = (fullHeightPx - halfHeightPx).coerceAtLeast(1f)
            val statusTopPx = with(density) { statusTop.toPx() }

            fun edgeNow(): Float {
                if (statusTopPx <= 0f) return 0f
                val requestedHeight = halfHeightPx + extra
                return ((fullHeightPx - requestedHeight) / statusTopPx).coerceIn(0f, 1f)
            }

            fun settle(velocity: Float) {
                settling?.cancel()
                settling = scope.launch {
                    val target = when {
                        velocity < -FLING_VELOCITY -> range
                        velocity > FLING_VELOCITY -> 0f
                        else -> if (extra > range / 2f) range else 0f
                    }
                    launch {
                        animate(
                            initialValue = drag,
                            targetValue = 0f,
                            initialVelocity = if (drag > 0f) velocity else 0f,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 500f),
                        ) { v, _ -> drag = v.coerceAtLeast(0f) }
                    }
                    animate(
                        initialValue = extra,
                        targetValue = target,
                        initialVelocity = -velocity,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 450f),
                    ) { v, _ -> extra = v.coerceIn(0f, range) }
                }
            }

            fun pull(delta: Float) {
                var left = delta
                if (left < 0f && drag <= 0f) {
                    val take = minOf(-left, range - extra)
                    extra += take
                    left += take
                } else if (left > 0f && extra > 0f && drag <= 0f) {
                    val take = minOf(left, extra)
                    extra -= take
                    left -= take
                }
                if (left != 0f) drag = (drag + left).coerceAtLeast(0f)
            }

            val grow = remember(range) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput || available.y >= 0f || extra >= range) return Offset.Zero
                        settling?.cancel()
                        val take = minOf(-available.y, range - extra)
                        extra += take
                        return Offset(0f, -take)
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                        settling?.cancel()
                        if (extra <= 0f) {
                            drag += available.y
                            return Offset(0f, available.y)
                        }
                        val take = minOf(available.y, extra)
                        extra -= take
                        return Offset(0f, take)
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (drag > 0f) {
                            if (drag > with(density) { 110.dp.toPx() } || available.y > FLING_VELOCITY) close() else settle(available.y)
                            return available
                        }
                        if (extra <= 0f || extra >= range) return Velocity.Zero
                        settle(available.y)
                        return available
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (drag > 0f) {
                            if (drag > with(density) { 110.dp.toPx() }) close() else settle(0f)
                        }
                        return Velocity.Zero
                    }
                }
            }

            val curHeightDp = with(density) { (halfHeightPx + extra).coerceIn(halfHeightPx, fullHeightPx).toDp() }
            val e = edgeNow()
            val topPadDp = (10.dp * (1f - (1f - e))) + (statusTop * (1f - e))

            Column(
                modifier = Modifier
                    .widthIn(max = SHEET_MAX_WIDTH)
                    .fillMaxWidth()
                    .height(curHeightDp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        translationY = (1f - shown) * size.height * 0.5f + drag
                        alpha = shown.coerceIn(0f, 1f)
                        shape = RoundedCornerShape(topStart = 32.dp * edgeNow(), topEnd = 32.dp * edgeNow())
                        clip = true
                    }
                    .background(SheetSurface)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.07f),
                            0.35f to Color.White.copy(alpha = 0f),
                        ),
                    )
                    .drawWithContent {
                        drawContent()
                        val rimEdge = edgeNow()
                        if (rimEdge > 0f) {
                            val stroke = 1.dp.toPx()
                            val outline = RoundedCornerShape(topStart = 32.dp * rimEdge, topEnd = 32.dp * rimEdge)
                                .createOutline(Size(size.width - stroke, size.height - stroke), layoutDirection, this)
                            drawContext.canvas.save()
                            drawContext.canvas.translate(stroke / 2f, stroke / 2f)
                            drawPath(
                                path = androidx.compose.ui.graphics.Path().apply {
                                    when (outline) {
                                        is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
                                        is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
                                        is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
                                    }
                                },
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.22f * rimEdge),
                                        Color.White.copy(alpha = 0.04f * rimEdge),
                                    ),
                                ),
                                style = Stroke(stroke),
                            )
                            drawContext.canvas.restore()
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = 10.dp, end = 10.dp, top = topPadDp, bottom = navBottom),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState(::pull),
                            onDragStarted = { settling?.cancel() },
                            onDragStopped = { v ->
                                if (drag > with(density) { 110.dp.toPx() } || (v > FLING_VELOCITY && extra <= 1f)) {
                                    close()
                                } else {
                                    settle(v)
                                }
                            },
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "Expand or collapse sheet",
                                role = Role.Button,
                            ) { settle(if (extra < range / 2f) -FLING_VELOCITY - 1f else FLING_VELOCITY + 1f) }
                            .semantics { contentDescription = "Sheet drag handle" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(SheetInk.copy(alpha = 0.2f)),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = SheetInk,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitle,
                                color = SheetMuted,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(SheetInk.copy(alpha = 0.08f))
                                .clickable(onClickLabel = "Close", role = Role.Button, onClick = ::close),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = SheetInk,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(grow)
                        .padding(horizontal = 14.dp)
                        .graphicsLayer {
                            val rise = ((shown - 0.2f) / 0.8f).coerceIn(0f, 1f)
                            alpha = rise
                            translationY = (1f - rise) * 16.dp.toPx()
                        }
                        .verticalScroll(rememberScrollState()),
                ) {
                    content()
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(50))
                            .background(SheetInk)
                            .clickable(role = Role.Button, onClick = ::close),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Done",
                            color = Color(0xFF101012),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private data class Stage(
    val icon: ImageVector,
    val title: String,
    val rows: List<Pair<String, String>>,
    val content: (@Composable () -> Unit)? = null,
)

internal data class SourceAnswer(
    val who: String?,
    val said: String,
    val outcome: Outcome,
) {
    enum class Outcome { CHOSEN, NONE, TROUBLE }
}

internal fun sourceAnswers(steps: List<String>): List<SourceAnswer> =
    steps.map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
        val m = Regex("""^([^:]{1,40}):\s+(.+)$""").find(line)
        val who = m?.groupValues?.get(1)?.let { if (it == "FLAC") "Add-ons" else it }
        val said = m?.groupValues?.get(2) ?: line
        val lower = said.lowercase(Locale.ROOT)
        val outcome = when {
            listOf("verified", "selected", "picked", "higher quality", "switched", "matched", "decrypted")
                .any { it in lower } && "no verified" !in lower -> SourceAnswer.Outcome.CHOSEN
            listOf("rate limit", "http", "timed out", "time out", "error", "didn't answer", "did not answer", "couldn't", "failed", "unreachable", "refused")
                .any { it in lower } -> SourceAnswer.Outcome.TROUBLE
            else -> SourceAnswer.Outcome.NONE
        }
        SourceAnswer(who, said.replaceFirstChar { it.uppercase() }, outcome)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackInfo(
    source: String,
    specs: List<String>,
    pcmKbps: Long?,
    steps: List<String>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = source,
            color = SheetInk,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (specs.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                specs.forEach { spec ->
                    Text(
                        text = spec,
                        color = SheetInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SheetInk.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (pcmKbps != null) {
            Text(
                text = "$pcmKbps kbps of PCM once decoded",
                color = SheetMuted,
                fontSize = 12.5.sp,
            )
        }
        val answers = sourceAnswers(steps)
        if (answers.isNotEmpty()) {
            Text(
                text = "HOW IT WAS CHOSEN",
                color = SheetMuted,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SheetInk.copy(alpha = 0.05f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                answers.forEach { a ->
                    Row(verticalAlignment = Alignment.Top) {
                        val dot = when (a.outcome) {
                            SourceAnswer.Outcome.CHOSEN -> Color(0xFF4ADE80)
                            SourceAnswer.Outcome.TROUBLE -> Color(0xFFFBBF24)
                            SourceAnswer.Outcome.NONE -> SheetMuted.copy(alpha = 0.6f)
                        }
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dot),
                        )
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            if (a.who != null) {
                                Text(
                                    text = a.who,
                                    color = SheetInk,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = a.said,
                                color = SheetMuted,
                                fontSize = 12.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun khz(hz: Int): String =
    "${String.format(Locale.ROOT, "%.1f", hz / 1000.0).removeSuffix(".0")} kHz"

private fun channelLabel(n: Int) = when (n) {
    1 -> "Mono"
    2 -> "Stereo"
    else -> "$n (Surround)"
}

/**
 * The nodes down one rail. The rail, the rings' glow and the traveling light
 * are drawn over the rows from a frame clock read only during draw, so each
 * animation frame redraws without recomposing the sheet.
 */
@Composable
private fun Timeline(stages: List<Stage>) {
    val clock = remember { mutableLongStateOf(-1L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { clock.longValue = it - start }
    }
    val nodeY = remember { mutableStateMapOf<Int, Float>() }
    val box = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { box[0] = it }
            .drawWithContent {
                val centres = stages.indices.map { nodeY[it] ?: return@drawWithContent drawContent() }
                val cx = RAIL_WIDTH.toPx() / 2f
                val r = NODE_SIZE.toPx() / 2f
                for (i in 0 until centres.lastIndex) {
                    drawLine(
                        color = SheetMuted.copy(alpha = 0.26f),
                        start = Offset(cx, centres[i] + r),
                        end = Offset(cx, centres[i + 1] - r),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
                drawContent()
                val t = clock.longValue
                val path = BeamPath(centres, cx, r, lead = 26.dp.toPx())
                val head = if (t < 0L) {
                    -1f
                } else {
                    val runMs = (path.length / (BEAM_DP_PER_S * density) * 1000f).toLong().coerceAtLeast(1L)
                    val inRun = t % (runMs + BEAM_REST_MS)
                    if (inRun > runMs) -1f else inRun / runMs.toFloat() * path.length
                }
                val falloff = 30.dp.toPx()
                centres.forEachIndexed { i, cy ->
                    val (from, to) = path.orbit(i)
                    val off = when {
                        head < 0f -> Float.MAX_VALUE
                        head < from -> from - head
                        head > to -> head - to
                        else -> 0f
                    }
                    val act = (1f - off / falloff).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                    drawRing(SheetInk, Offset(cx, cy), r, act)
                }
                if (head >= 0f) {
                    drawBeam(
                        path = path,
                        head = head,
                        ink = SheetInk,
                        fade = path.remaining(head).let { left -> (left / BEAM_FADE).coerceIn(0f, 1f) },
                    )
                }
            },
    ) {
        Column {
            stages.forEachIndexed { i, stage ->
                StageRow(
                    stage = stage,
                    last = i == stages.lastIndex,
                    reportNodeY = { node ->
                        val parent = box[0]
                        if (parent != null && parent.isAttached && node.isAttached) {
                            nodeY[i] = parent.localPositionOf(
                                node,
                                Offset(node.size.width / 2f, node.size.height / 2f),
                            ).y
                        }
                    },
                )
            }
        }
    }
}

private class BeamPath(
    private val centres: List<Float>,
    private val cx: Float,
    private val r: Float,
    lead: Float,
) {
    private fun halfTurns(i: Int) = if (i == centres.lastIndex) 2 else 3
    private fun orbitLen(i: Int) = halfTurns(i) * PI.toFloat() * r
    private val orbitStart = FloatArray(centres.size)
    private val startY = (centres.first() - r - lead).coerceAtLeast(0f)
    val length: Float

    init {
        var d = 0f
        var y = startY
        centres.forEachIndexed { i, cy ->
            d += (cy - r) - y
            orbitStart[i] = d
            d += orbitLen(i)
            y = cy + r
        }
        length = d
    }

    fun orbit(i: Int) = orbitStart[i] to orbitStart[i] + orbitLen(i)

    fun remaining(d: Float): Float {
        val s = orbitStart.last()
        return if (d <= s) 1f else (1f - (d - s) / orbitLen(centres.lastIndex)).coerceIn(0f, 1f)
    }

    fun at(d: Float): Offset {
        centres.forEachIndexed { i, cy ->
            val s = orbitStart[i]
            if (d < s) return Offset(cx, (cy - r) - (s - d))
            if (d <= s + orbitLen(i) || i == centres.lastIndex) {
                val a = (-PI / 2 + (d - s).coerceAtMost(orbitLen(i)) / orbitLen(i) * halfTurns(i) * PI).toFloat()
                return Offset(cx + r * cos(a), cy + r * sin(a))
            }
        }
        return Offset(cx, centres.last() - r)
    }
}

private fun DrawScope.drawRing(ink: Color, c: Offset, r: Float, act: Float) {
    if (act > 0f) {
        drawCircle(
            brush = Brush.radialGradient(
                listOf(ink.copy(alpha = 0.30f * act), ink.copy(alpha = 0f)),
                center = c,
                radius = r + 10.dp.toPx(),
            ),
            radius = r + 10.dp.toPx(),
            center = c,
            blendMode = BlendMode.Plus,
        )
        drawCircle(ink.copy(alpha = 0.22f * act), r + 1.2.dp.toPx(), c, style = Stroke(2.dp.toPx()))
    }
    drawCircle(ink.copy(alpha = 0.35f + 0.6f * act), r, c, style = Stroke(1.2.dp.toPx()))
}

private fun DrawScope.drawBeam(path: BeamPath, head: Float, ink: Color, fade: Float = 1f) {
    if (fade <= 0f) return
    val tail = 40.dp.toPx()
    val steps = 22
    for (k in steps downTo 0) {
        val d = head - tail * k / steps
        if (d < 0f) continue
        val f = 1f - k / steps.toFloat()
        val p = path.at(d)
        drawCircle(ink.copy(alpha = 0.10f * f * f * fade), 5.dp.toPx(), p, blendMode = BlendMode.Plus)
        drawCircle(ink.copy(alpha = 0.95f * f * f * fade), 1.3.dp.toPx(), p)
    }
    val h = path.at(head)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(ink.copy(alpha = 0.55f * fade), ink.copy(alpha = 0f)),
            center = h,
            radius = 8.dp.toPx(),
        ),
        radius = 8.dp.toPx(),
        center = h,
        blendMode = BlendMode.Plus,
    )
    drawCircle(Color.White.copy(alpha = fade), 2.dp.toPx(), h)
}

@Composable
private fun StageRow(
    stage: Stage,
    last: Boolean,
    reportNodeY: (LayoutCoordinates) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(RAIL_WIDTH)) {
                Box(
                    modifier = Modifier
                        .padding(top = NODE_CENTER - NODE_SIZE / 2)
                        .align(Alignment.TopCenter)
                        .onGloballyPositioned { reportNodeY(it) }
                        .size(NODE_SIZE)
                        .clip(CircleShape)
                        .background(Color(0xFF131315)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = stage.icon,
                        contentDescription = null,
                        tint = SheetInk.copy(alpha = 0.9f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            Column(Modifier.padding(start = 10.dp, top = 20.dp, bottom = 16.dp)) {
                Text(
                    text = stage.title.uppercase(Locale.ROOT),
                    color = SheetMuted,
                    fontSize = 13.sp,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                stage.content?.invoke()
                stage.rows.forEach { (label, value) ->
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = SheetInk)) {
                                append("$label: ")
                            }
                            withStyle(SpanStyle(color = SheetInk.copy(alpha = 0.92f))) {
                                append(value)
                            }
                        },
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }
        if (!last) {
            HorizontalDivider(
                modifier = Modifier.padding(start = RAIL_WIDTH + 10.dp),
                color = SheetDivider.copy(alpha = 0.5f),
            )
        }
    }
}
