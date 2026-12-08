package com.shortfilm.engine.renderer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.ColorGradingProfile
import org.junit.Test

class RenderRequestOptionsTitleCodecTest {

    @Test
    fun `encode and decode round-trips opening and closing title overrides`() {
        val original = RenderRequestOptions(
            colorGradingOverride = ColorGradingProfile.TEAL_AND_ORANGE,
            showOpeningTitle = true,
            openingTitleOverride = "  Mon Court Métrage  ",
            openingSubtitleOverride = "Édition Automne",
            showClosingTitle = true,
            closingTitleOverride = "FIN",
            closingSubtitleOverride = "Réalisé par Amine",
            shortEdgePx = 1080
        )

        val json = RenderRequestOptionsCodec.encode(original)
        val decoded = RenderRequestOptionsCodec.decodeOrDefault(json)

        assertThat(decoded.showOpeningTitle).isTrue()
        assertThat(decoded.openingTitleOverride).isEqualTo("Mon Court Métrage")
        assertThat(decoded.openingSubtitleOverride).isEqualTo("Édition Automne")
        assertThat(decoded.showClosingTitle).isTrue()
        assertThat(decoded.closingTitleOverride).isEqualTo("FIN")
        assertThat(decoded.closingSubtitleOverride).isEqualTo("Réalisé par Amine")
    }

    @Test
    fun `legacy json without closing title fields decodes safely with defaults`() {
        val legacyJson = """{"colorGradingId":"warm_cinema","keepOriginalAudio":true,"showOpeningTitle":false,"shortEdgePx":1080,"multiVersion":false}"""

        val decoded = RenderRequestOptionsCodec.decodeOrDefault(legacyJson)

        assertThat(decoded.colorGradingOverride).isEqualTo(ColorGradingProfile.WARM_CINEMA)
        assertThat(decoded.keepOriginalAudio).isTrue()
        assertThat(decoded.showOpeningTitle).isFalse()
        assertThat(decoded.openingTitleOverride).isNull()
        assertThat(decoded.showClosingTitle).isFalse()
        assertThat(decoded.closingTitleOverride).isNull()
    }
}
