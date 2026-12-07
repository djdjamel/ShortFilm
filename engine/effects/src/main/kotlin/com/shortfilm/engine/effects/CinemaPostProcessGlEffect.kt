package com.shortfilm.engine.effects

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Effet OpenGL ES 2.0 passe unique combinant grain argentique, vignettage cinéma,
 * halo lumineux, fuite de lumière, secousse légère, aberration RGB et scintillement,
 * avec intensités normalisées `[0f..1f]`.
 */
@OptIn(UnstableApi::class)
class CinemaPostProcessGlEffect(
    val grainIntensity: Float = 0f,
    val vignetteIntensity: Float = 0f,
    val glowIntensity: Float = 0f,
    val lightLeakIntensity: Float = 0f,
    val cameraShakeIntensity: Float = 0f,
    val rgbSplitIntensity: Float = 0f,
    val flickerIntensity: Float = 0f
) : GlEffect {

    private val safeGrain = grainIntensity.coerceIn(0f, 1f)
    private val safeVignette = vignetteIntensity.coerceIn(0f, 1f)
    private val safeGlow = glowIntensity.coerceIn(0f, 1f)
    private val safeLightLeak = lightLeakIntensity.coerceIn(0f, 1f)
    private val safeCameraShake = cameraShakeIntensity.coerceIn(0f, 1f)
    private val safeRgbSplit = rgbSplitIntensity.coerceIn(0f, 1f)
    private val safeFlicker = flickerIntensity.coerceIn(0f, 1f)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        safeGrain <= 0.005f &&
            safeVignette <= 0.005f &&
            safeGlow <= 0.005f &&
            safeLightLeak <= 0.005f &&
            safeCameraShake <= 0.005f &&
            safeRgbSplit <= 0.005f &&
            safeFlicker <= 0.005f

    @Throws(VideoFrameProcessingException::class)
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        CinemaPostProcessShaderProgram(
            useHdr = useHdr,
            grainIntensity = safeGrain,
            vignetteIntensity = safeVignette,
            glowIntensity = safeGlow,
            lightLeakIntensity = safeLightLeak,
            cameraShakeIntensity = safeCameraShake,
            rgbSplitIntensity = safeRgbSplit,
            flickerIntensity = safeFlicker
        )
}

@OptIn(UnstableApi::class)
private class CinemaPostProcessShaderProgram(
    useHdr: Boolean,
    private val grainIntensity: Float,
    private val vignetteIntensity: Float,
    private val glowIntensity: Float,
    private val lightLeakIntensity: Float,
    private val cameraShakeIntensity: Float,
    private val rgbSplitIntensity: Float,
    private val flickerIntensity: Float
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram = try {
        GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
            setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
        }
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException.from(e)
    }

    private var texelWidth = 1f / 1080f
    private var texelHeight = 1f / 1920f

    @Throws(VideoFrameProcessingException::class)
    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texelWidth = 1f / inputWidth.coerceAtLeast(1).toFloat()
        texelHeight = 1f / inputHeight.coerceAtLeast(1).toFloat()
        return Size(inputWidth, inputHeight)
    }

    @Throws(VideoFrameProcessingException::class)
    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setFloatsUniform("uTexelSize", floatArrayOf(texelWidth, texelHeight))
            glProgram.setFloatUniform("uTimeSec", (presentationTimeUs / 1_000_000.0).toFloat())
            glProgram.setFloatUniform("uGrainIntensity", grainIntensity)
            glProgram.setFloatUniform("uVignetteIntensity", vignetteIntensity)
            glProgram.setFloatUniform("uGlowIntensity", glowIntensity)
            glProgram.setFloatUniform("uLightLeakIntensity", lightLeakIntensity)
            glProgram.setFloatUniform("uCameraShakeIntensity", cameraShakeIntensity)
            glProgram.setFloatUniform("uRgbSplitIntensity", rgbSplitIntensity)
            glProgram.setFloatUniform("uFlickerIntensity", flickerIntensity)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException.from(e)
        }
    }

    @Throws(VideoFrameProcessingException::class)
    override fun release() {
        super.release()
        try {
            glProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException.from(e)
        }
    }

    private companion object {
        const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uTexelSize;
            uniform float uTimeSec;
            uniform float uGrainIntensity;
            uniform float uVignetteIntensity;
            uniform float uGlowIntensity;
            uniform float uLightLeakIntensity;
            uniform float uCameraShakeIntensity;
            uniform float uRgbSplitIntensity;
            uniform float uFlickerIntensity;
            varying vec2 vTexSamplingCoord;

            float randNoise(vec2 co) {
                return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
            }

            vec3 highlightContribution(vec2 baseUv, vec2 offset) {
                vec3 s = texture2D(uTexSampler, clamp(baseUv + offset, 0.0, 1.0)).rgb;
                float luma = dot(s, vec3(0.2126, 0.7152, 0.0722));
                float mask = smoothstep(0.60, 0.96, luma);
                return s * mask;
            }

            void main() {
                vec2 uv = vTexSamplingCoord;
                if (uCameraShakeIntensity > 0.005) {
                    float sx = sin(uTimeSec * 23.0) * 0.6 + sin(uTimeSec * 41.0) * 0.4;
                    float sy = cos(uTimeSec * 19.0) * 0.6 + cos(uTimeSec * 37.0) * 0.4;
                    float zoom = 1.0 + 0.05 * uCameraShakeIntensity;
                    vec2 shift = vec2(sx, sy) * (0.012 * uCameraShakeIntensity);
                    uv = clamp((uv - vec2(0.5)) / zoom + vec2(0.5) + shift, 0.0, 1.0);
                }

                vec4 baseCol = texture2D(uTexSampler, uv);
                vec3 color = baseCol.rgb;

                if (uRgbSplitIntensity > 0.005) {
                    float splitDx = (0.0045 + 0.0030 * sin(uTimeSec * 16.0)) * uRgbSplitIntensity;
                    float rShift = texture2D(uTexSampler, clamp(uv + vec2(splitDx, 0.0), 0.0, 1.0)).r;
                    float bShift = texture2D(uTexSampler, clamp(uv - vec2(splitDx, 0.0), 0.0, 1.0)).b;
                    color = vec3(rShift, color.g, bShift);
                }

                if (uGlowIntensity > 0.005) {
                    vec2 r1 = uTexelSize * 3.0;
                    vec2 r2 = uTexelSize * 7.0;
                    vec3 bloom = vec3(0.0);
                    bloom += highlightContribution(uv, vec2( r1.x,  0.0));
                    bloom += highlightContribution(uv, vec2(-r1.x,  0.0));
                    bloom += highlightContribution(uv, vec2( 0.0,  r1.y));
                    bloom += highlightContribution(uv, vec2( 0.0, -r1.y));
                    bloom += highlightContribution(uv, vec2( r2.x,  r2.y));
                    bloom += highlightContribution(uv, vec2(-r2.x,  r2.y));
                    bloom += highlightContribution(uv, vec2( r2.x, -r2.y));
                    bloom += highlightContribution(uv, vec2(-r2.x, -r2.y));
                    bloom *= 0.125;
                    vec3 tintedBloom = bloom * vec3(1.06, 0.98, 0.92);
                    color = clamp(color + tintedBloom * (0.72 * uGlowIntensity), 0.0, 1.0);
                }

                if (uLightLeakIntensity > 0.005) {
                    vec2 leakCenter = vec2(0.86 + 0.06 * sin(uTimeSec * 1.4), 0.84);
                    float distLeak = length(uv - leakCenter);
                    float pulse = 0.72 + 0.28 * sin(uTimeSec * 2.1);
                    float leakMask = smoothstep(0.92, 0.05, distLeak) * pulse;
                    color = clamp(color + vec3(1.0, 0.50, 0.16) * (leakMask * 0.52 * uLightLeakIntensity), 0.0, 1.0);
                }

                if (uFlickerIntensity > 0.005) {
                    float gate = 0.6 * sin(uTimeSec * 31.4) + 0.4 * sin(uTimeSec * 53.7);
                    color = clamp(color * (1.0 + gate * 0.16 * uFlickerIntensity), 0.0, 1.0);
                }

                if (uVignetteIntensity > 0.005) {
                    vec2 delta = vTexSamplingCoord - vec2(0.5, 0.5);
                    float dist = length(delta) * 1.41421356;
                    float vig = smoothstep(0.32, 0.98, dist);
                    color *= (1.0 - vig * 0.68 * uVignetteIntensity);
                }

                if (uGrainIntensity > 0.005) {
                    float frameIdx = floor(uTimeSec * 24.0 + 0.5);
                    vec2 seedOffset = vec2(
                        fract(sin(frameIdx * 12.9898) * 437.5453),
                        fract(sin(frameIdx * 78.233) * 293.173)
                    ) * 37.13;
                    vec2 grainCell = max(uTexelSize * 2.5, vec2(0.0025));
                    float n = randNoise(floor(vTexSamplingCoord / grainCell) + seedOffset);
                    float grainSigned = (n - 0.5) * 2.0;
                    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
                    float midtoneWeight = 0.65 + 0.35 * (1.0 - abs(luma - 0.5) * 2.0);
                    color = clamp(color + vec3(grainSigned * 0.22 * uGrainIntensity * midtoneWeight), 0.0, 1.0);
                }

                gl_FragColor = vec4(color, baseCol.a);
            }
        """
    }
}
