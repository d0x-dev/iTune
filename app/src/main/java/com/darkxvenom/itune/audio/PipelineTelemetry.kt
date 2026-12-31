/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 * Audio pipeline telemetry ported from justshivv/Opentune
 * (core/src/main/java/com/opentune/playback/PipelineTelemetry.kt, commit ee7287c7).
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.audio

import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class PipelineSnapshot(
    val decoderName: String? = null,
    val decoderOutput: String? = null,
    val outputSampleRateHz: Int? = null,
    val outputEncoding: String? = null,
    val outputChannels: Int? = null,
    val bufferFrames: Int? = null,
    val bufferMs: Int? = null,
    val offload: Boolean = false,
    val encoded: Boolean = false,
)

/**
 * Reports live Media3 decode and AudioTrack output stages for the Audio Pipeline sheet:
 * which decoder opened, the PCM coming out of it, and the AudioTrack configuration.
 *
 * Ported from justshivv/Opentune `PipelineTelemetry.kt`.
 */
@OptIn(UnstableApi::class)
object PipelineTelemetry : AnalyticsListener {
    const val PASSTHROUGH = "Encoded passthrough"

    private val _state = MutableStateFlow(PipelineSnapshot())
    val state: StateFlow<PipelineSnapshot> = _state.asStateFlow()

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        _state.update { it.copy(decoderName = decoderName) }
    }

    override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        val out = if (format.sampleMimeType == MimeTypes.AUDIO_RAW) {
            encodingLabel(format.pcmEncoding)
        } else {
            null
        }
        _state.update { it.copy(decoderOutput = out ?: it.decoderOutput) }
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig,
    ) {
        val bytesPerFrame = bytesPerSample(audioTrackConfig.encoding) *
            Integer.bitCount(audioTrackConfig.channelConfig).coerceAtLeast(1)
        val frames = if (bytesPerFrame > 0) audioTrackConfig.bufferSize / bytesPerFrame else null
        val label = encodingLabel(audioTrackConfig.encoding)
        _state.update {
            it.copy(
                decoderOutput = it.decoderOutput ?: label,
                outputSampleRateHz = audioTrackConfig.sampleRate,
                outputEncoding = label,
                outputChannels = Integer.bitCount(audioTrackConfig.channelConfig).takeIf { c -> c > 0 },
                bufferFrames = frames,
                bufferMs = frames?.let { f -> (f * 1000L / audioTrackConfig.sampleRate.coerceAtLeast(1)).toInt() },
                offload = audioTrackConfig.offload,
                encoded = label == PASSTHROUGH,
            )
        }
    }

    override fun onAudioDecoderReleased(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
    ) {
        _state.update { it.copy(decoderName = null, decoderOutput = null) }
    }

    private fun encodingLabel(encoding: Int): String? = when (encoding) {
        C.ENCODING_PCM_8BIT -> "8-bit PCM"
        C.ENCODING_PCM_16BIT -> "16-bit PCM"
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "24-bit PCM"
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> "32-bit PCM"
        C.ENCODING_PCM_FLOAT -> "Float32"
        C.ENCODING_INVALID, Format.NO_VALUE -> null
        else -> PASSTHROUGH
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }
}
