package com.shortfilm.engine.effects

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import com.shortfilm.domain.model.TransitionType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hardware-backed OpenGL ES 2.0 bi-texture transition bridge renderer producing a short H.264 MP4
 * segment (`CROSS_DISSOLVE` or `WHIP_PAN`) cleanly splicable into Media3 `Composition`.
 */
class GlTransitionRenderer(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default
) : TransitionRenderer {

    override suspend fun renderTransition(request: TransitionRequest): TransitionResult =
        withContext(ioDispatcher) {
            if (request.transitionType != TransitionType.CROSS_DISSOLVE &&
                request.transitionType != TransitionType.WHIP_PAN
            ) {
                return@withContext TransitionResult.FallbackToCut(
                    "Type ${request.transitionType.id} non éligible au pont bi-texture"
                )
            }
            if (request.overlapDurationMs < 160L) {
                return@withContext TransitionResult.FallbackToCut(
                    "Chevauchement trop court (${request.overlapDurationMs} ms)"
                )
            }
            val outFileA = File(request.outgoingVideoPath)
            val outFileB = File(request.incomingVideoPath)
            if (!outFileA.exists() || outFileA.length() <= 0L ||
                !outFileB.exists() || outFileB.length() <= 0L
            ) {
                return@withContext TransitionResult.FallbackToCut("Source vidéo absente pour la transition")
            }

            val width = (request.outputWidth / 2) * 2
            val height = (request.outputHeight / 2) * 2
            val fps = request.fps.coerceIn(24, 60)
            val frameCount = max(2, ((request.overlapDurationMs * fps) / 1000.0).roundToInt())

            val tempOut = request.outputFile.apply { parentFile?.mkdirs() }
            if (tempOut.exists()) tempOut.delete()

            val retrieverA = MediaMetadataRetriever()
            val retrieverB = MediaMetadataRetriever()
            var codec: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var inputSurface: Surface? = null
            var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
            var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
            var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
            var program = 0
            val textures = IntArray(2)
            var muxerStarted = false

            try {
                retrieverA.setDataSource(outFileA.absolutePath)
                retrieverB.setDataSource(outFileB.absolutePath)

                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, if (width >= 2160 || height >= 2160) 28_000_000 else 12_000_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }

                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = codec.createInputSurface()
                codec.start()

                muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGL display unavailable" }
                val version = IntArray(2)
                check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "EGL init failed" }

                val configAttribs = intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    0x3142, 1, // EGL_RECORDABLE_ANDROID
                    EGL14.EGL_NONE
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfigs = IntArray(1)
                check(EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)) {
                    "EGL chooseConfig failed"
                }
                val eglConfig = checkNotNull(configs[0])

                eglContext = EGL14.eglCreateContext(
                    eglDisplay,
                    eglConfig,
                    EGL14.EGL_NO_CONTEXT,
                    intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                    0
                )
                check(eglContext != EGL14.EGL_NO_CONTEXT) { "EGL context failed" }

                eglSurface = EGL14.eglCreateWindowSurface(
                    eglDisplay,
                    eglConfig,
                    inputSurface,
                    intArrayOf(EGL14.EGL_NONE),
                    0
                )
                check(eglSurface != EGL14.EGL_NO_SURFACE) { "EGL surface failed" }
                check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                    "EGL makeCurrent failed"
                }

                val fragSrc = if (request.transitionType == TransitionType.WHIP_PAN) {
                    TransitionShaders.WHIP_PAN_FRAGMENT_SHADER
                } else {
                    TransitionShaders.CROSS_DISSOLVE_FRAGMENT_SHADER
                }
                program = buildProgram(TransitionShaders.VERTEX_SHADER, fragSrc)
                GLES20.glUseProgram(program)
                GLES20.glViewport(0, 0, width, height)

                GLES20.glGenTextures(2, textures, 0)
                textures.forEach { texId ->
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                }

                val quadVertices = createQuadBuffer()
                val texCoords = createTexCoordBuffer()
                val aPosition = GLES20.glGetAttribLocation(program, "aPosition")
                val aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
                val uTexA = GLES20.glGetUniformLocation(program, "uTexA")
                val uTexB = GLES20.glGetUniformLocation(program, "uTexB")
                val uProgress = GLES20.glGetUniformLocation(program, "uProgress")
                val uDirX = GLES20.glGetUniformLocation(program, "uDirX")
                val uDirY = GLES20.glGetUniformLocation(program, "uDirY")

                val bufferInfo = MediaCodec.BufferInfo()
                var trackIndex = -1
                val frameStepNs = (1_000_000_000L / fps)

                for (i in 0 until frameCount) {
                    val progress = if (frameCount <= 1) 1f else i.toFloat() / (frameCount - 1).toFloat()
                    val tOutMs = lerpLong(request.outgoingStartMs, request.outgoingEndMs, progress)
                    val tInMs = lerpLong(request.incomingStartMs, request.incomingEndMs, progress)

                    val bmpA = extractCroppedBitmap(retrieverA, tOutMs, width, height)
                    val bmpB = extractCroppedBitmap(retrieverB, tInMs, width, height)
                    try {
                        check(bmpA != null && bmpB != null) { "Frame decode returned null" }

                        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
                        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmpA, 0)
                        GLES20.glUniform1i(uTexA, 0)

                        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[1])
                        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmpB, 0)
                        GLES20.glUniform1i(uTexB, 1)
                    } finally {
                        bmpA?.recycle()
                        bmpB?.recycle()
                    }

                    GLES20.glUniform1f(uProgress, progress)
                    if (uDirX >= 0) GLES20.glUniform1f(uDirX, request.whipPanDirectionX)
                    if (uDirY >= 0) GLES20.glUniform1f(uDirY, request.whipPanDirectionY)

                    GLES20.glEnableVertexAttribArray(aPosition)
                    GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quadVertices)
                    GLES20.glEnableVertexAttribArray(aTexCoord)
                    GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, texCoords)

                    GLES20.glClearColor(0f, 0f, 0f, 1f)
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                    EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, i * frameStepNs)
                    EGL14.eglSwapBuffers(eglDisplay, eglSurface)

                    trackIndex = drainEncoder(codec, muxer, bufferInfo, trackIndex, endOfStream = false) {
                        muxerStarted = true
                    }
                }

                codec.signalEndOfInputStream()
                drainEncoder(codec, muxer, bufferInfo, trackIndex, endOfStream = true) {
                    muxerStarted = true
                }

                if (!tempOut.exists() || tempOut.length() <= 0L) {
                    tempOut.delete()
                    return@withContext TransitionResult.FallbackToCut("Transition MP4 vide générée")
                }

                TransitionResult.Rendered(
                    outputFile = tempOut,
                    durationMs = request.overlapDurationMs,
                    frameCount = frameCount
                )
            } catch (e: Exception) {
                runCatching { tempOut.delete() }
                TransitionResult.FallbackToCut(
                    e.message ?: "Erreur OpenGL TransitionRenderer"
                )
            } finally {
                if (textures.any { it != 0 }) {
                    runCatching { GLES20.glDeleteTextures(2, textures, 0) }
                }
                if (program != 0) runCatching { GLES20.glDeleteProgram(program) }
                if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                    runCatching {
                        EGL14.eglMakeCurrent(
                            eglDisplay,
                            EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_CONTEXT
                        )
                    }
                    if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                        runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
                    }
                    if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                        runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
                    }
                    runCatching { EGL14.eglTerminate(eglDisplay) }
                }
                runCatching { inputSurface?.release() }
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                if (muxerStarted) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
                runCatching { retrieverA.release() }
                runCatching { retrieverB.release() }
            }
        }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        initialTrackIndex: Int,
        endOfStream: Boolean,
        onMuxerStarted: () -> Unit
    ): Int {
        var trackIndex = initialTrackIndex
        while (true) {
            val status = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(trackIndex == -1) { "MediaFormat changed twice" }
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    onMuxerStarted()
                }
                status >= 0 -> {
                    val encodedData = codec.getOutputBuffer(status)
                    if (encodedData != null && bufferInfo.size > 0 &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        trackIndex >= 0
                    ) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    codec.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
        return trackIndex
    }

    private fun extractCroppedBitmap(
        retriever: MediaMetadataRetriever,
        timeMs: Long,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val raw = retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: return null
        if (raw.width == targetWidth && raw.height == targetHeight) return raw

        val scale = max(
            targetWidth.toFloat() / raw.width.coerceAtLeast(1),
            targetHeight.toFloat() / raw.height.coerceAtLeast(1)
        )
        val scaledW = (raw.width * scale).roundToInt().coerceAtLeast(targetWidth)
        val scaledH = (raw.height * scale).roundToInt().coerceAtLeast(targetHeight)
        val scaled = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
        if (scaled !== raw) raw.recycle()
        val cropX = ((scaledW - targetWidth) / 2).coerceAtLeast(0)
        val cropY = ((scaledH - targetHeight) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(scaled, cropX, cropY, targetWidth, targetHeight)
        if (cropped !== scaled) scaled.recycle()
        return cropped
    }

    private fun lerpLong(a: Long, b: Long, t: Float): Long =
        (a + (b - a) * t.coerceIn(0f, 1f)).toLong().coerceAtLeast(0L)

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        check(linked[0] != 0) { "Shader program link failed: ${GLES20.glGetProgramInfoLog(program)}" }
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        check(compiled[0] != 0) { "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}" }
        return shader
    }

    private fun createQuadBuffer(): FloatBuffer {
        val coords = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        return ByteBuffer.allocateDirect(coords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(coords)
                position(0)
            }
    }

    private fun createTexCoordBuffer(): FloatBuffer {
        val coords = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
        return ByteBuffer.allocateDirect(coords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(coords)
                position(0)
            }
    }
}
