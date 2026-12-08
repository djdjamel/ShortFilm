package com.shortfilm.engine.renderer

import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.SpeedProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.VisualEffectSpec
import com.shortfilm.domain.model.VisualEffectType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class VisualEffectOptionDto(
    val typeId: String,
    val intensity: Float = 0.5f
)

@Serializable
private data class RenderRequestOptionsDto(
    val colorGradingId: String? = null,
    val lutIntensityOverride: Float? = null,
    val visualEffectsOverride: List<VisualEffectOptionDto>? = null,
    val speedOverrides: Map<String, String> = emptyMap(),
    val transitionOverrides: Map<String, String> = emptyMap(),
    val transitionDurationOverridesMs: Map<String, Long> = emptyMap(),
    val keepOriginalAudio: Boolean = false,
    val showOpeningTitle: Boolean = true,
    val openingTitleOverride: String? = null,
    val openingSubtitleOverride: String? = null,
    val showClosingTitle: Boolean = false,
    val closingTitleOverride: String? = null,
    val closingSubtitleOverride: String? = null,
    val shortEdgePx: Int = 1080,
    val multiVersion: Boolean = false
)

/**
 * Serializes/deserializes [RenderRequestOptions] into `RenderJob.optionsJson` and Intent/Navigation
 * arguments so interrupted renders and Creator Mode parameters preserve full fidelity.
 */
object RenderRequestOptionsCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(options: RenderRequestOptions): String {
        val dto = RenderRequestOptionsDto(
            colorGradingId = options.colorGradingOverride?.id,
            lutIntensityOverride = options.lutIntensityOverride?.coerceIn(0f, 1f),
            visualEffectsOverride = options.visualEffectsOverride?.map {
                VisualEffectOptionDto(it.type.id, it.clampedIntensity)
            },
            speedOverrides = options.speedOverridesByShotId.mapValues { (_, profile) -> profile.id },
            transitionOverrides = options.transitionOverridesByShotId.mapValues { (_, tr) -> tr.id },
            transitionDurationOverridesMs = options.transitionDurationOverridesMsByShotId,
            keepOriginalAudio = options.keepOriginalAudio,
            showOpeningTitle = options.showOpeningTitle,
            openingTitleOverride = options.openingTitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            openingSubtitleOverride = options.openingSubtitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            showClosingTitle = options.showClosingTitle,
            closingTitleOverride = options.closingTitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            closingSubtitleOverride = options.closingSubtitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            shortEdgePx = options.shortEdgePx,
            multiVersion = options.multiVersion
        )
        return json.encodeToString(dto)
    }

    fun decodeOrDefault(rawJson: String?): RenderRequestOptions {
        if (rawJson.isNullOrBlank()) return RenderRequestOptions()
        val dto = runCatching {
            json.decodeFromString<RenderRequestOptionsDto>(rawJson)
        }.getOrNull() ?: return RenderRequestOptions()
        return RenderRequestOptions(
            colorGradingOverride = dto.colorGradingId?.takeIf { it.isNotBlank() }?.let(ColorGradingProfile::fromId),
            lutIntensityOverride = dto.lutIntensityOverride?.coerceIn(0f, 1f),
            visualEffectsOverride = dto.visualEffectsOverride?.mapNotNull { item ->
                val type = VisualEffectType.fromIdStrict(item.typeId) ?: return@mapNotNull null
                VisualEffectSpec(type = type, intensity = item.intensity.coerceIn(0f, 1f))
            },
            speedOverridesByShotId = dto.speedOverrides
                .filterKeys { it.isNotBlank() }
                .mapValues { (_, id) -> SpeedProfile.fromId(id) },
            transitionOverridesByShotId = dto.transitionOverrides
                .filterKeys { it.isNotBlank() }
                .mapNotNull { (k, id) ->
                    TransitionType.fromIdStrict(id)?.let { k to it }
                }
                .toMap(),
            transitionDurationOverridesMsByShotId = dto.transitionDurationOverridesMs
                .filterKeys { it.isNotBlank() },
            keepOriginalAudio = dto.keepOriginalAudio,
            showOpeningTitle = dto.showOpeningTitle,
            openingTitleOverride = dto.openingTitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            openingSubtitleOverride = dto.openingSubtitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            showClosingTitle = dto.showClosingTitle,
            closingTitleOverride = dto.closingTitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            closingSubtitleOverride = dto.closingSubtitleOverride?.trim()?.takeIf { it.isNotEmpty() },
            shortEdgePx = dto.shortEdgePx,
            multiVersion = dto.multiVersion
        )
    }
}
