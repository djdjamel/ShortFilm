package com.shortfilm.engine.renderer

import com.shortfilm.domain.model.VisualEffectSpec

sealed interface PrePassThermalDecision {
    data class Proceed(
        val effectiveShortEdgePx: Int,
        val downgradedTo1080p: Boolean,
        val thermalWarning: Boolean,
        val disableHeavyGpuEffects: Boolean = false
    ) : PrePassThermalDecision

    data class AbortBeforePass(val reason: String) : PrePassThermalDecision
}

enum class InPassThermalAction {
    CONTINUE,
    WARN_ONLY,
    ABORT_CRITICAL
}

/**
 * Enforces deterministic pre-pass resolution selection and active-pass thermal protection.
 * Media3 `Transformer` resolution cannot be mutated once started; downgrades are locked
 * strictly before the next pass begins.
 */
object ThermalRenderPolicy {

    const val PRE_PASS_CRITICAL_MESSAGE: String =
        "Température critique : laissez refroidir l'appareil quelques minutes avant de relancer l'export."

    const val IN_PASS_CRITICAL_MESSAGE: String =
        "Surchauffe critique détectée pendant l'encodage : export interrompu pour protéger l'appareil. Aucune prise n'a été perdue."

    fun decideBeforePass(
        requestedShortEdgePx: Int,
        level: ThermalLevel
    ): PrePassThermalDecision = when {
        level >= ThermalLevel.CRITICAL -> PrePassThermalDecision.AbortBeforePass(PRE_PASS_CRITICAL_MESSAGE)
        level == ThermalLevel.SEVERE -> {
            val downgraded = requestedShortEdgePx >= 2160
            PrePassThermalDecision.Proceed(
                effectiveShortEdgePx = if (downgraded) 1080 else requestedShortEdgePx,
                downgradedTo1080p = downgraded,
                thermalWarning = true,
                disableHeavyGpuEffects = true
            )
        }
        else -> PrePassThermalDecision.Proceed(
            effectiveShortEdgePx = requestedShortEdgePx,
            downgradedTo1080p = false,
            thermalWarning = false,
            disableHeavyGpuEffects = false
        )
    }

    fun decideDuringActivePass(level: ThermalLevel): InPassThermalAction = when {
        level >= ThermalLevel.CRITICAL -> InPassThermalAction.ABORT_CRITICAL
        level == ThermalLevel.SEVERE -> InPassThermalAction.WARN_ONLY
        else -> InPassThermalAction.CONTINUE
    }

    /**
     * Lorsque la température atteint [ThermalLevel.SEVERE], désactive les post-traitements GPU
     * coûteux (grain animé, halo lumineux multi-tap) tout en préservant l'étalonnage LUT et la vignette.
     */
    fun filterEffectsForThermal(
        effects: List<VisualEffectSpec>,
        level: ThermalLevel
    ): List<VisualEffectSpec> = if (level >= ThermalLevel.SEVERE) {
        effects.filterNot { it.type.isHeavyGpu }
    } else {
        effects
    }
}
