package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ThermalRenderPolicyAndCancellationTest {

    @Test
    fun `pre-pass SEVERE downgrades 4K to 1080p with thermal warning`() {
        val decision = ThermalRenderPolicy.decideBeforePass(
            requestedShortEdgePx = 2160,
            level = ThermalLevel.SEVERE
        )
        assertThat(decision).isEqualTo(
            PrePassThermalDecision.Proceed(
                effectiveShortEdgePx = 1080,
                downgradedTo1080p = true,
                thermalWarning = true,
                disableHeavyGpuEffects = true
            )
        )
    }

    @Test
    fun `multi-version pass 1 ignores live SEVERE mutation then pass 2 starts at 1080p`() {
        val pass1Start = ThermalRenderPolicy.decideBeforePass(2160, ThermalLevel.MODERATE)
        assertThat(pass1Start).isEqualTo(
            PrePassThermalDecision.Proceed(
                effectiveShortEdgePx = 2160,
                downgradedTo1080p = false,
                thermalWarning = false,
                disableHeavyGpuEffects = false
            )
        )

        // Mid-pass 1 becomes SEVERE: active Transformer resolution is NOT mutated
        val duringPass1 = ThermalRenderPolicy.decideDuringActivePass(ThermalLevel.SEVERE)
        assertThat(duringPass1).isEqualTo(InPassThermalAction.WARN_ONLY)

        // Before pass 2 starts, policy evaluates SEVERE and locks pass 2 at 1080p
        val pass2Start = ThermalRenderPolicy.decideBeforePass(2160, ThermalLevel.SEVERE)
        assertThat(pass2Start).isEqualTo(
            PrePassThermalDecision.Proceed(
                effectiveShortEdgePx = 1080,
                downgradedTo1080p = true,
                thermalWarning = true,
                disableHeavyGpuEffects = true
            )
        )
    }

    @Test
    fun `CRITICAL aborts before pass and aborts active pass`() {
        val prePass = ThermalRenderPolicy.decideBeforePass(1080, ThermalLevel.CRITICAL)
        assertThat(prePass).isInstanceOf(PrePassThermalDecision.AbortBeforePass::class.java)

        val duringPass = ThermalRenderPolicy.decideDuringActivePass(ThermalLevel.CRITICAL)
        assertThat(duringPass).isEqualTo(InPassThermalAction.ABORT_CRITICAL)

        val emergencyDuringPass = ThermalRenderPolicy.decideDuringActivePass(ThermalLevel.EMERGENCY)
        assertThat(emergencyDuringPass).isEqualTo(InPassThermalAction.ABORT_CRITICAL)
    }

    @Test
    fun `RenderCancellationGate allows strictly one claim per job`() {
        val gate = RenderCancellationGate()
        assertThat(gate.isCancelled()).isFalse()
        assertThat(gate.tryClaimCancel()).isTrue()
        assertThat(gate.isCancelled()).isTrue()
        assertThat(gate.tryClaimCancel()).isFalse()
        assertThat(gate.tryClaimCancel()).isFalse()
    }

    @Test
    fun `RenderRequestOptionsCodec round-trips options cleanly and handles corrupt input`() {
        val original = RenderRequestOptions(
            colorGradingOverride = ColorGradingProfile.SEPIA,
            lutIntensityOverride = 0.72f,
            visualEffectsOverride = listOf(
                VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.45f),
                VisualEffectSpec(VisualEffectType.VIGNETTE, 0.8f)
            ),
            speedOverridesByShotId = mapOf("ps1" to SpeedProfile.SLOW_MO, "ps2" to SpeedProfile.SPEED_RAMP),
            transitionOverridesByShotId = mapOf("ps1" to TransitionType.SLIDE_LEFT, "ps2" to TransitionType.ZOOM_BLUR),
            transitionDurationOverridesMsByShotId = mapOf("ps1" to 480L),
            keepOriginalAudio = true,
            showOpeningTitle = false,
            shortEdgePx = 2160,
            multiVersion = true
        )
        val encoded = RenderRequestOptionsCodec.encode(original)
        val decoded = RenderRequestOptionsCodec.decodeOrDefault(encoded)
        assertThat(decoded).isEqualTo(original)

        assertThat(RenderRequestOptionsCodec.decodeOrDefault("{not valid json")).isEqualTo(RenderRequestOptions())
    }

    @Test
    fun `filterEffectsForThermal disables heavy GPU grain glow and rgb_split at SEVERE while keeping lightweight effects`() {
        val effects = listOf(
            VisualEffectSpec(VisualEffectType.FILM_GRAIN, 0.7f),
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.6f),
            VisualEffectSpec(VisualEffectType.GLOW_HALATION, 0.8f),
            VisualEffectSpec(VisualEffectType.LIGHT_LEAK, 0.5f),
            VisualEffectSpec(VisualEffectType.CAMERA_SHAKE, 0.4f),
            VisualEffectSpec(VisualEffectType.RGB_SPLIT, 0.7f),
            VisualEffectSpec(VisualEffectType.FLICKER, 0.3f)
        )
        assertThat(ThermalRenderPolicy.filterEffectsForThermal(effects, ThermalLevel.MODERATE))
            .isEqualTo(effects)
        val severeFiltered = ThermalRenderPolicy.filterEffectsForThermal(effects, ThermalLevel.SEVERE)
        assertThat(severeFiltered).containsExactly(
            VisualEffectSpec(VisualEffectType.VIGNETTE, 0.6f),
            VisualEffectSpec(VisualEffectType.LIGHT_LEAK, 0.5f),
            VisualEffectSpec(VisualEffectType.CAMERA_SHAKE, 0.4f),
            VisualEffectSpec(VisualEffectType.FLICKER, 0.3f)
        )
    }

    @Test
    fun `RenderRequestOptionsCodec preserves null overrides so template defaults remain intact`() {
        val autoOptions = RenderRequestOptions(shortEdgePx = 1080)
        val decoded = RenderRequestOptionsCodec.decodeOrDefault(RenderRequestOptionsCodec.encode(autoOptions))
        assertThat(decoded.lutIntensityOverride).isNull()
        assertThat(decoded.visualEffectsOverride).isNull()
        assertThat(decoded.colorGradingOverride).isNull()
        assertThat(decoded).isEqualTo(autoOptions)
    }

    @Test
    fun `cleanupStaleTempArtifacts deletes stale tmp files and transitions dirs while preserving valid mp4s`() {
        val dir = createTempDirectory("render_cleanup_test").toFile()
        try {
            val validFinal = File(dir, "render_final_123.mp4").apply { writeText("valid") }
            val staleTmp = File(dir, "render_aborted.mp4.tmp").apply { writeText("partial") }
            val staleBridgeDir = File(dir, "transitions_job_0").apply { mkdirs() }
            File(staleBridgeDir, "bridge_0.mp4").apply { writeText("bridge") }

            FilmRenderEngine.cleanupStaleTempArtifacts(dir)

            assertThat(validFinal.exists()).isTrue()
            assertThat(staleTmp.exists()).isFalse()
            assertThat(staleBridgeDir.exists()).isFalse()
        } finally {
            dir.deleteRecursively()
        }
    }
}
