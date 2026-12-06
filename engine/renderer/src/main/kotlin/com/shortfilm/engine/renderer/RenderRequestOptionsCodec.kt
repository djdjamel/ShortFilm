package com.shortfilm.engine.renderer

import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.SpeedProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class RenderRequestOptionsDto(
    val colorGradingId: String? = null,
    val speedOverrides: Map<String, String> = emptyMap(),
    val keepOriginalAudio: Boolean = false,
    val showOpeningTitle: Boolean = true,
    val shortEdgePx: Int = 1080,
    val multiVersion: Boolean = false
)

/**
 * Serializes/deserializes [RenderRequestOptions] into `RenderJob.optionsJson` so
 * interrupted renders can be relaunched with identical settings.
 */
object RenderRequestOptionsCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(options: RenderRequestOptions): String {
        val dto = RenderRequestOptionsDto(
            colorGradingId = options.colorGradingOverride?.id,
            speedOverrides = options.speedOverridesByShotId.mapValues { (_, profile) -> profile.id },
            keepOriginalAudio = options.keepOriginalAudio,
            showOpeningTitle = options.showOpeningTitle,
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
            speedOverridesByShotId = dto.speedOverrides
                .filterKeys { it.isNotBlank() }
                .mapValues { (_, id) -> SpeedProfile.fromId(id) },
            keepOriginalAudio = dto.keepOriginalAudio,
            showOpeningTitle = dto.showOpeningTitle,
            shortEdgePx = dto.shortEdgePx,
            multiVersion = dto.multiVersion
        )
    }
}
