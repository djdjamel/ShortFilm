package com.shortfilm.engine.template

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TemplateCategory
import org.junit.Test

class TemplateParserTest {

    private val parser = TemplateParser()

    private val validSampleJson = """
        {
          "schemaVersion": 1,
          "id": "travel_cinematic_test",
          "name": "Travel Cinematic",
          "tagline": "Transformez une escapade en court-métrage",
          "description": "Un récit visuel en trois actes.",
          "category": "travel",
          "difficulty": "beginner",
          "shootingConditions": ["Lumière naturelle", "Extérieur"],
          "defaultAspectRatio": "9:16",
          "supportedAspectRatios": ["9:16", "16:9"],
          "defaultRenderProfile": "cinematic",
          "accentHex": "#E8A838",
          "renderProfiles": {
            "cinematic": {
              "durationScale": 1.0,
              "targetDurationSec": 30,
              "colorGrading": "warm_cinema",
              "defaultTransition": "cross_dissolve",
              "musicTrackId": "travel_ambient_01",
              "musicTitle": "Horizon Drift",
              "musicMood": "Ambiant & contemplatif",
              "musicAssetPath": "audio/travel_ambient_01.wav",
              "titleTypography": "Serif Cinema",
              "supportedRatios": ["16:9", "9:16"]
            },
            "social": {
              "durationScale": 0.65,
              "targetDurationSec": 19,
              "colorGrading": "teal_orange",
              "defaultTransition": "whip_pan",
              "musicTrackId": "commercial_pulse_01",
              "musicTitle": "Pulse Cut",
              "musicMood": "Rythmé & moderne",
              "musicAssetPath": "audio/commercial_pulse_01.wav",
              "titleTypography": "Bold Kinetic",
              "supportedRatios": ["9:16", "1:1"]
            }
          },
          "scenes": [
            {
              "id": "scene_intro",
              "title": "Introduction",
              "narrativeRole": "Poser le décor",
              "shots": [
                {
                  "id": "shot_01",
                  "title": "Establishing Shot",
                  "shotType": "wide",
                  "cameraMovement": "static",
                  "framingGuide": "horizon_level",
                  "instruction": "Filmez le paysage d'ensemble sans bouger.",
                  "lightingOrSetupTip": "Idéal en golden hour.",
                  "targetDurationMs": 3000,
                  "minSourceDurationMs": 5000,
                  "stabilizationRequired": true,
                  "transitionOut": "cross_dissolve",
                  "scoringWeights": { "sharpness": 0.4, "motion": 0.2, "exposure": 0.2, "framing": 0.2 }
                },
                {
                  "id": "shot_02",
                  "title": "Tracking Subject",
                  "shotType": "medium",
                  "cameraMovement": "tracking",
                  "framingGuide": "rule_of_thirds",
                  "instruction": "Suivez latéralement le marcheur.",
                  "targetDurationMs": 4000,
                  "minSourceDurationMs": 6000,
                  "stabilizationRequired": true
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `parseAndValidate succeeds on valid declarative template and scales profile durations`() {
        val result = parser.parseAndValidate(validSampleJson)
        assertThat(result).isInstanceOf(AppResult.Success::class.java)

        val template = (result as AppResult.Success).data
        assertThat(template.id).isEqualTo("travel_cinematic_test")
        assertThat(template.category).isEqualTo(TemplateCategory.TRAVEL)
        assertThat(template.totalShots).isEqualTo(2)
        assertThat(template.allShots[0].cameraMovement).isEqualTo(CameraMovement.STATIC)
        assertThat(template.allShots[1].cameraMovement).isEqualTo(CameraMovement.TRACKING)

        val cinematicSpec = template.profileSpec(RenderProfile.CINEMATIC)
        val socialSpec = template.profileSpec(RenderProfile.SOCIAL)
        assertThat(template.durationSecondsFor(RenderProfile.CINEMATIC)).isEqualTo(30)
        assertThat(template.durationSecondsFor(RenderProfile.SOCIAL)).isEqualTo(19)
        assertThat(template.allShots[1].effectiveDurationMs(cinematicSpec)).isEqualTo(4000L)
        assertThat(template.allShots[1].effectiveDurationMs(socialSpec)).isEqualTo(2600L)
    }

    @Test
    fun `parseAndValidate rejects template when minSourceDurationMs is shorter than targetDurationMs`() {
        val invalidJson = validSampleJson.replace(
            "\"minSourceDurationMs\": 5000",
            "\"minSourceDurationMs\": 2000"
        )
        val result = parser.parseAndValidate(invalidJson)
        assertThat(result).isInstanceOf(AppResult.Error::class.java)
        assertThat((result as AppResult.Error).message).contains("minSourceDurationMs")
    }

    @Test
    fun `parseAndValidate rejects duplicate shot identifiers`() {
        val duplicateIdsJson = validSampleJson.replace("\"id\": \"shot_02\"", "\"id\": \"shot_01\"")
        val result = parser.parseAndValidate(duplicateIdsJson)
        assertThat(result).isInstanceOf(AppResult.Error::class.java)
        assertThat((result as AppResult.Error).message).contains("Duplicate shot id")
    }

    @Test
    fun `computeSha256 is deterministic`() {
        val h1 = parser.computeSha256(validSampleJson)
        val h2 = parser.computeSha256(validSampleJson)
        assertThat(h1).isEqualTo(h2)
        assertThat(h1).hasLength(64)
    }
}
