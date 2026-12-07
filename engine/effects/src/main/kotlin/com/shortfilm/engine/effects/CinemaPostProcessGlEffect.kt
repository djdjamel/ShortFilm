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
 * Effet OpenGL ES 2.0 passe unique combinant grain argentique, vignettage cinéma
 * et halo lumineux (halation sur hautes lumières), avec intensités normalisées `[0f..1f]`.
 */
@OptIn(UnstableApi::class)
class CinemaPostProcessGlEffect(
    val grainIntensity: Float = 0f,
    val vignetteIntensity: Float = 0f,
    val glowIntensity: Float = 0f
) : GlEffect {

    private val safeGrain = grainIntensity.coerceIn(0f, 1f)
    private val safeVignette = vignetteIntensity.coerceIn(0f, 1f)
    private val safeGlow = glowIntensity.coerceIn(0f, 1f)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        safeGrain <= 0.005f && safeVignette <= 0.005f && safeGlow <= 0.005f

    @Throws(VideoFrameProcessingException::class)
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        CinemaPostProcessShaderProgram(
            useHdr = useHdr,
            grainIntensity = safeGrain,
            vignetteIntensity = safeVignette,
            glowIntensity = safeGlow
        )
}

@OptIn(UnstableApi::class)
private class CinemaPostProcessShaderProgram(
    useHdr: Boolean,
    private val grainIntensity: Float,
    private val vignetteIntensity: Float,
    private val glowIntensity: Float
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
            varying vec2 vTexSamplingCoord;

            float randNoise(vec2 co) {
                return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
            }

            vec3 highlightContribution(vec2 offset) {
                vec3 s = texture2D(uTexSampler, clamp(vTexSamplingCoord + offset, 0.0, 1.0)).rgb;
                float luma = dot(s, vec3(0.2126, 0.7152, 0.0722));
                float mask = smoothstep(0.60, 0.96, luma);
                return s * mask;
            }

            void main() {
                vec4 baseCol = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 color = baseCol.rgb;

                if (uGlowIntensity > 0.005) {
                    vec2 r1 = uTexelSize * 3.0;
                    vec2 r2 = uTexelSize * 7.0;
                    vec3 bloom = vec3(0.0);
                    bloom += highlightContribution(vec2( r1.x,  0.0));
                    bloom += highlightContribution(vec2(-r1.x,  0.0));
                    bloom += highlightContribution(vec2( 0.0,  r1.y));
                    bloom += highlightContribution(vec2( 0.0, -r1.y));
                    bloom += highlightContribution(vec2( r2.x,  r2.y));
                    bloom += highlightContribution(vec2(-r2.x,  r2.y));
                    bloom += highlightContribution(vec2( r2.x, -r2.y));
                    bloom += highlightContribution(vec2(-r2.x, -r2.y));
                    bloom *= 0.125;
                    // Légère teinte chaude argentique sur le halo (halation)
                    vec3 tintedBloom = bloom * vec3(1.06, 0.98, 0.92);
                    color = clamp(color + tintedBloom * (0.72 * uGlowIntensity), 0.0, 1.0);
                }

                if (uVignetteIntensity > 0.005) {
                    vec2 delta = vTexSamplingCoord - vec2(0.5, 0.5);
                    float dist = length(delta) * 1.41421356;
                    float vig = smoothstep(0.32, 0.98, dist);
                    color *= (1.0 - vig * 0.68 * uVignetteIntensity);
                }

                if (uGrainIntensity > 0.005) {
                    float seedShift = fract(uTimeSec * 24.0) * 19.37;
                    vec2 grainCell = max(uTexelSize * 2.5, vec2(0.0025));
                    float n = randNoise(floor(vTexSamplingCoord / grainCell) + vec2(seedShift, seedShift * 0.71));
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
