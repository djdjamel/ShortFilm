package com.shortfilm.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin

/**
 * Générateur MP4 H.264 + AAC synthétique déterministe pour tests instrumentés Transformer/MediaCodec
 * sur appareil Android réel. Dessine des mires colorées animées avec numéro de frame et bande
 * mobile pour valider visuellement transitions GL, LUTs, recadrage 16:9/9:16 et durée exacte.
 */
internal object SyntheticMp4Generator {

    fun generateColorBarsClip(
        outputFile: File,
        width: Int = 1280,
        height: Int = 720,
        fps: Int = 30,
        durationMs: Long = 3_000L,
        primaryColor: Int,
        secondaryColor: Int,
        label: String,
        toneHz: Double = 220.0,
        verticalStripes: Boolean = false
    ): File {
        val totalFrames = ((durationMs * fps) / 1_000L).toInt().coerceAtLeast(fps)
        val stepUs = 1_000_000L / fps.coerceAtLeast(1)
        val ptsList = List(totalFrames) { idx -> idx * stepUs }
        return generateCustomPtsClip(
            outputFile = outputFile,
            width = width,
            height = height,
            nominalFps = fps,
            framePtsUs = ptsList,
            iFrameIntervalSec = 1,
            includeAudio = true,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            label = label,
            toneHz = toneHz,
            duplicateFrames = false,
            verticalStripes = verticalStripes
        )
    }

    fun generateCustomPtsClip(
        outputFile: File,
        width: Int = 1280,
        height: Int = 720,
        nominalFps: Int = 30,
        framePtsUs: List<Long>,
        iFrameIntervalSec: Int = 1,
        includeAudio: Boolean = true,
        primaryColor: Int,
        secondaryColor: Int,
        label: String,
        toneHz: Double = 220.0,
        duplicateFrames: Boolean = false,
        verticalStripes: Boolean = false,
        customFrameDrawer: ((Canvas, Int, Int) -> Unit)? = null
    ): File {
        require(framePtsUs.size >= 2) { "framePtsUs must have at least 2 timestamps" }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val totalFrames = framePtsUs.size
        val lastFrameDeltaUs = (framePtsUs.last() - framePtsUs[framePtsUs.lastIndex - 1])
            .coerceAtLeast(1_000_000L / nominalFps.coerceAtLeast(1))
        val durationMs = ((framePtsUs.last() + lastFrameDeltaUs) / 1_000L).coerceAtLeast(500L)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
            setInteger(MediaFormat.KEY_BIT_RATE, if (width >= 1920) 6_000_000 else 3_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, nominalFps.coerceAtLeast(1))
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrameIntervalSec.coerceAtLeast(0))
        }
        val videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = videoEncoder.createInputSurface()
        videoEncoder.start()

        val sampleRate = 48_000
        val channelCount = 2
        val audioEncoder = if (includeAudio) {
            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
        } else null

        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var muxerStarted = false
        val pendingVideoSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
        val pendingAudioSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()

        fun tryStartMuxer() {
            val ready = if (includeAudio) {
                videoTrackIndex >= 0 && audioTrackIndex >= 0
            } else {
                videoTrackIndex >= 0
            }
            if (!muxerStarted && ready) {
                muxer.start()
                muxerStarted = true
                pendingVideoSamples.forEach { (bytes, info) ->
                    muxer.writeSampleData(videoTrackIndex, ByteBuffer.wrap(bytes), info)
                }
                pendingVideoSamples.clear()
                pendingAudioSamples.forEach { (bytes, info) ->
                    muxer.writeSampleData(audioTrackIndex, ByteBuffer.wrap(bytes), info)
                }
                pendingAudioSamples.clear()
            }
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = secondaryColor }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (height * 0.08f).coerceAtLeast(32f)
        }

        val firstPtsUs = framePtsUs.first()
        val spanPtsUs = (framePtsUs.last() - firstPtsUs).coerceAtLeast(1L)
        val videoInfo = MediaCodec.BufferInfo()
        val audioInfo = MediaCodec.BufferInfo()
        var encodedVideoFrameIndex = 0

        fun handleVideoSample(data: ByteArray, rawInfo: MediaCodec.BufferInfo) {
            val idx = encodedVideoFrameIndex.coerceAtMost(framePtsUs.lastIndex)
            val assignedPtsUs = framePtsUs[idx]
            val normalizedInfo = MediaCodec.BufferInfo().apply {
                set(
                    0,
                    data.size,
                    assignedPtsUs,
                    rawInfo.flags
                )
            }
            encodedVideoFrameIndex++
            if (muxerStarted) {
                muxer.writeSampleData(videoTrackIndex, ByteBuffer.wrap(data), normalizedInfo)
            } else {
                pendingVideoSamples += data to normalizedInfo
            }
        }

        try {
            // Draw all video frames on input Surface
            for (frameIdx in 0 until totalFrames) {
                val canvas: Canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    inputSurface.lockHardwareCanvas()
                } else {
                    inputSurface.lockCanvas(null)
                }
                try {
                    if (customFrameDrawer != null) {
                        customFrameDrawer(canvas, width, height)
                    } else {
                        bgPaint.color = primaryColor
                        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
                        canvas.drawRect(
                            width * 0.1f,
                            height * 0.15f,
                            width * 0.9f,
                            height * 0.85f,
                            accentPaint
                        )
                        if (verticalStripes) {
                            val stripeWidth = (width * 0.025f).coerceAtLeast(8f)
                            var sx = width * 0.14f
                            while (sx < width * 0.84f) {
                                canvas.drawRect(sx, height * 0.22f, sx + stripeWidth * 0.45f, height * 0.78f, stripePaint)
                                sx += stripeWidth * 1.4f
                            }
                        } else if (!duplicateFrames) {
                            val progress = (framePtsUs[frameIdx] - firstPtsUs).toFloat() / spanPtsUs.toFloat()
                            val barX = width * (0.12f + 0.72f * progress.coerceIn(0f, 1f))
                            canvas.drawRect(barX, height * 0.25f, barX + width * 0.04f, height * 0.75f, barPaint)
                            canvas.drawText(
                                "$label #${frameIdx + 1}/$totalFrames (${nominalFps}fps)",
                                width * 0.14f,
                                height * 0.52f,
                                textPaint
                            )
                        } else {
                            canvas.drawRect(width * 0.48f, height * 0.25f, width * 0.52f, height * 0.75f, barPaint)
                            canvas.drawText(
                                "$label STATIC",
                                width * 0.14f,
                                height * 0.52f,
                                textPaint
                            )
                        }
                    }
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                drainEncoder(
                    codec = videoEncoder,
                    info = videoInfo,
                    endOfStream = false,
                    onFormatChanged = { fmt ->
                        videoTrackIndex = muxer.addTrack(fmt)
                        tryStartMuxer()
                    },
                    onSample = { data, copyInfo ->
                        handleVideoSample(data, copyInfo)
                    }
                )
                // Éviter le drop sur Surface BufferQueue tout en conservant le pipeline encodeur fluide (profondeur 4)
                var waitedMs = 0
                while (frameIdx - encodedVideoFrameIndex > 4 && waitedMs < 15) {
                    Thread.sleep(2)
                    waitedMs += 2
                    drainEncoder(
                        codec = videoEncoder,
                        info = videoInfo,
                        endOfStream = false,
                        onFormatChanged = { fmt ->
                            videoTrackIndex = muxer.addTrack(fmt)
                            tryStartMuxer()
                        },
                        onSample = { data, copyInfo ->
                            handleVideoSample(data, copyInfo)
                        }
                    )
                }
            }
            videoEncoder.signalEndOfInputStream()
            drainEncoder(
                codec = videoEncoder,
                info = videoInfo,
                endOfStream = true,
                onFormatChanged = { fmt ->
                    videoTrackIndex = muxer.addTrack(fmt)
                    tryStartMuxer()
                },
                onSample = { data, copyInfo ->
                    handleVideoSample(data, copyInfo)
                }
            )

            if (audioEncoder != null) {
                // Feed matching duration AAC stereo audio
                val totalSamplesPerChannel = ((durationMs * sampleRate) / 1_000L).toInt()
                val samplesPerChunk = 1024
                var fedSamples = 0
                while (fedSamples < totalSamplesPerChannel) {
                    val inputIdx = audioEncoder.dequeueInputBuffer(10_000L)
                    if (inputIdx >= 0) {
                        val buf = audioEncoder.getInputBuffer(inputIdx)!!
                        buf.clear()
                        val count = minOf(samplesPerChunk, totalSamplesPerChannel - fedSamples)
                        for (i in 0 until count) {
                            val t = (fedSamples + i).toDouble() / sampleRate
                            val sample = (sin(2.0 * PI * toneHz * t) * 4_000.0).toInt().toShort()
                            buf.putShort(sample)
                            buf.putShort(sample)
                        }
                        val ptsUs = (fedSamples.toLong() * 1_000_000L) / sampleRate
                        audioEncoder.queueInputBuffer(inputIdx, 0, count * channelCount * 2, ptsUs, 0)
                        fedSamples += count
                    }
                    drainEncoder(
                        codec = audioEncoder,
                        info = audioInfo,
                        endOfStream = false,
                        onFormatChanged = { fmt ->
                            audioTrackIndex = muxer.addTrack(fmt)
                            tryStartMuxer()
                        },
                        onSample = { data, copyInfo ->
                            if (muxerStarted) {
                                muxer.writeSampleData(audioTrackIndex, ByteBuffer.wrap(data), copyInfo)
                            } else {
                                pendingAudioSamples += data to copyInfo
                            }
                        }
                    )
                }
                // Queue audio EOS
                var eosQueued = false
                while (!eosQueued) {
                    val inputIdx = audioEncoder.dequeueInputBuffer(10_000L)
                    if (inputIdx >= 0) {
                        val ptsUs = (fedSamples.toLong() * 1_000_000L) / sampleRate
                        audioEncoder.queueInputBuffer(
                            inputIdx,
                            0,
                            0,
                            ptsUs,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        eosQueued = true
                    }
                }
                drainEncoder(
                    codec = audioEncoder,
                    info = audioInfo,
                    endOfStream = true,
                    onFormatChanged = { fmt ->
                        audioTrackIndex = muxer.addTrack(fmt)
                        tryStartMuxer()
                    },
                    onSample = { data, copyInfo ->
                        if (muxerStarted) {
                            muxer.writeSampleData(audioTrackIndex, ByteBuffer.wrap(data), copyInfo)
                        } else {
                            pendingAudioSamples += data to copyInfo
                        }
                    }
                )
            }
            check(muxerStarted) { "Muxer did not start (videoTrack=$videoTrackIndex, audioTrack=$audioTrackIndex) for $outputFile" }
        } finally {
            runCatching { inputSurface.release() }
            runCatching { videoEncoder.stop(); videoEncoder.release() }
            runCatching { audioEncoder?.stop(); audioEncoder?.release() }
            runCatching {
                if (muxerStarted) muxer.stop()
                muxer.release()
            }
        }
        return outputFile
    }

    private fun drainEncoder(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onFormatChanged: (MediaFormat) -> Unit,
        onSample: (ByteArray, MediaCodec.BufferInfo) -> Unit
    ) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(codec.outputFormat)
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        outBuf.get(bytes)
                        val copyInfo = MediaCodec.BufferInfo().apply {
                            set(0, bytes.size, info.presentationTimeUs, info.flags)
                        }
                        onSample(bytes, copyInfo)
                    }
                    val eosReached = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (eosReached) break
                }
            }
        }
    }
}
