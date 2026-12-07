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
        assertThat(template.allShots[0].transitionOut).isEqualTo(com.shortfilm.domain.model.TransitionType.CROSS_DISSOLVE)
        // v1 sans transitionOut : préservation historique en CUT
        assertThat(template.allShots[1].transitionOut).isEqualTo(com.shortfilm.domain.model.TransitionType.CUT)
        assertThat(template.allShots[1].effectiveTransitionOut(socialSpec))
            .isEqualTo(com.shortfilm.domain.model.TransitionType.CUT)
        assertThat(template.allShots[1].effectiveDurationMs(cinematicSpec)).isEqualTo(4000L)
        assertThat(template.allShots[1].effectiveDurationMs(socialSpec)).isEqualTo(2600L)
    }

    @Test
    fun `migration preserves CUT on v1 and v2 omitted transitionOut, keeps explicit transitions, and inherits on v3`() {
        // 1. v1 sans transitionOut -> CUT (et migration idempotente)
        val v1OmittedDto = TemplateJsonDto(
            schemaVersion = 1,
            id = "legacy_v1",
            name = "Legacy v1",
            tagline = "t",
            description = "d",
            category = "travel",
            renderProfiles = mapOf(
                "cinematic" to RenderProfileJsonDto(
                    targetDurationSec = 10,
                    colorGrading = "warm_cinema",
                    defaultTransition = "cross_dissolve",
                    musicTrackId = "m1",
                    musicTitle = "m",
                    musicMood = "m",
                    musicAssetPath = "a.wav",
                    titleTypography = "Serif"
                )
            ),
            scenes = listOf(
                SceneJsonDto(
                    id = "sc1",
                    title = "Sc1",
                    narrativeRole = "Intro",
                    shots = listOf(
                        ShotJsonDto(
                            id = "s1",
                            title = "Shot 1",
                            shotType = "wide",
                            cameraMovement = "static",
                            instruction = "i",
                            targetDurationMs = 3000,
                            minSourceDurationMs = 5000,
                            transitionOut = null
                        )
                    )
                )
            )
        )
        val migratedOnce = (TemplateSchemaMigrator.migrateToLatest(v1OmittedDto) as AppResult.Success).data
        val migratedTwice = (TemplateSchemaMigrator.migrateToLatest(migratedOnce) as AppResult.Success).data
        assertThat(migratedOnce.schemaVersion).isEqualTo(3)
        assertThat(migratedOnce.scenes[0].shots[0].transitionOut).isEqualTo("cut")
        assertThat(migratedTwice).isEqualTo(migratedOnce)

        // 2. v2 sans transitionOut -> CUT après migration
        val v2OmittedJson = validSampleJson.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2")
        val v2OmittedTpl = (parser.parseAndValidate(v2OmittedJson) as AppResult.Success).data
        assertThat(v2OmittedTpl.allShots[1].transitionOut)
            .isEqualTo(com.shortfilm.domain.model.TransitionType.CUT)
        assertThat(v2OmittedTpl.allShots[1].effectiveTransitionOut(v2OmittedTpl.profileSpec(RenderProfile.SOCIAL)))
            .isEqualTo(com.shortfilm.domain.model.TransitionType.CUT)

        // 3. v2 avec transitionOut explicite "fade_black" -> FADE_BLACK préservée
        val v2ExplicitJson = v2OmittedJson.replace(
            "\"targetDurationMs\": 4000,",
            "\"transitionOut\": \"fade_black\", \"targetDurationMs\": 4000,"
        )
        val v2ExplicitTpl = (parser.parseAndValidate(v2ExplicitJson) as AppResult.Success).data
        assertThat(v2ExplicitTpl.allShots[1].transitionOut)
            .isEqualTo(com.shortfilm.domain.model.TransitionType.FADE_BLACK)

        // 4. v3 sans transitionOut -> null -> hérite defaultTransition selon profil
        val v3InheritedJson = validSampleJson.replace("\"schemaVersion\": 1", "\"schemaVersion\": 3")
        val v3InheritedTpl = (parser.parseAndValidate(v3InheritedJson) as AppResult.Success).data
        assertThat(v3InheritedTpl.allShots[1].transitionOut).isNull()
        assertThat(v3InheritedTpl.allShots[1].effectiveTransitionOut(v3InheritedTpl.profileSpec(RenderProfile.CINEMATIC)))
            .isEqualTo(com.shortfilm.domain.model.TransitionType.CROSS_DISSOLVE)
        assertThat(v3InheritedTpl.allShots[1].effectiveTransitionOut(v3InheritedTpl.profileSpec(RenderProfile.SOCIAL)))
            .isEqualTo(com.shortfilm.domain.model.TransitionType.WHIP_PAN)

        // 5. v3 avec transitionOut explicite "slide_left" -> conservée
        val v3ExplicitJson = v3InheritedJson.replace(
            "\"targetDurationMs\": 4000,",
            "\"transitionOut\": \"slide_left\", \"targetDurationMs\": 4000,"
        )
        val v3ExplicitTpl = (parser.parseAndValidate(v3ExplicitJson) as AppResult.Success).data
        assertThat(v3ExplicitTpl.allShots[1].transitionOut)
            .isEqualTo(com.shortfilm.domain.model.TransitionType.SLIDE_LEFT)
        assertThat(v3ExplicitTpl.allShots[1].effectiveTransitionOut(v3ExplicitTpl.profileSpec(RenderProfile.SOCIAL)))
            .isEqualTo(com.shortfilm.domain.model.TransitionType.SLIDE_LEFT)
    }

    @Test
    fun `parseAndValidate supports schemaVersion 3 with profile effects lutIntensity and transitionDurationMs`() {
        val v3Json = """
            {
              "schemaVersion": 3,
              "id": "v3_noir",
              "name": "V3 Noir",
              "tagline": "Test v3",
              "description": "Test v3",
              "category": "cinematic",
              "renderProfiles": {
                "cinematic": {
                  "durationScale": 1.0,
                  "targetDurationSec": 12,
                  "colorGrading": "black_and_white",
                  "lutIntensity": 0.85,
                  "defaultTransition": "slide_left",
                  "transitionDurationMs": 420,
                  "visualEffects": [
                    { "type": "film_grain", "intensity": 0.4 },
                    { "type": "vignette", "intensity": 0.6 }
                  ],
                  "musicTrackId": "travel_ambient_01",
                  "musicTitle": "Horizon",
                  "musicMood": "Dark",
                  "musicAssetPath": "audio/travel_ambient_01.wav",
                  "titleTypography": "Noir Classique"
                }
              },
              "scenes": [
                {
                  "id": "sc1",
                  "title": "Scène 1",
                  "narrativeRole": "Ouverture",
                  "shots": [
                    {
                      "id": "s1",
                      "title": "Ombre",
                      "shotType": "wide",
                      "cameraMovement": "static",
                      "instruction": "Fixe",
                      "targetDurationMs": 3000,
                      "minSourceDurationMs": 5000
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val result = parser.parseAndValidate(v3Json)
        assertThat(result).isInstanceOf(AppResult.Success::class.java)
        val tpl = (result as AppResult.Success).data
        val spec = tpl.profileSpec(RenderProfile.CINEMATIC)
        assertThat(tpl.schemaVersion).isEqualTo(3)
        assertThat(spec.lutIntensity).isWithin(0.001f).of(0.85f)
        assertThat(spec.transitionDurationMs).isEqualTo(420L)
        assertThat(spec.visualEffects).hasSize(2)
        assertThat(tpl.allShots[0].effectiveTransitionOut(spec))
            .isEqualTo(com.shortfilm.domain.model.TransitionType.SLIDE_LEFT)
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

    @Test
    fun `parseAndValidate resolves rhythmStyle sfx and merged shotSpeedProfiles without bumping schemaVersion`() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "v3_rhythm_sfx",
              "name": "Trailer Hype",
              "tagline": "Rythme et SFX",
              "description": "Test",
              "category": "cinematic",
              "renderProfiles": {
                "cinematic": {
                  "durationScale": 1.0,
                  "targetDurationSec": 12,
                  "colorGrading": "moody_dark",
                  "defaultTransition": "glitch",
                  "rhythmStyle": "progressive_build",
                  "transitionSfxAssetPath": "audio/sfx/sfx_impact.wav",
                  "sfxVolume": 0.42,
                  "shotSpeedProfiles": { "s1": "ramp_fast_out" },
                  "visualEffects": [
                    { "type": "light_leak", "intensity": 0.45 },
                    { "type": "rgb_split", "intensity": 0.35 }
                  ],
                  "musicTrackId": "travel_ambient_01",
                  "musicTitle": "Horizon",
                  "musicMood": "Epic",
                  "musicAssetPath": "audio/travel_ambient_01.wav",
                  "titleTypography": "Serif"
                }
              },
              "scenes": [
                {
                  "id": "sc1",
                  "title": "Scène 1",
                  "narrativeRole": "Ouverture",
                  "shots": [
                    {
                      "id": "s1",
                      "title": "Plan 1",
                      "shotType": "wide",
                      "cameraMovement": "push_in",
                      "speedProfile": "ramp_slow_in",
                      "instruction": "Avancez",
                      "targetDurationMs": 3000,
                      "minSourceDurationMs": 5000
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = parser.parseAndValidate(json)
        assertThat(parsed).isInstanceOf(AppResult.Success::class.java)
        val tpl = (parsed as AppResult.Success).data
        val spec = tpl.profileSpec(RenderProfile.CINEMATIC)
        assertThat(tpl.schemaVersion).isEqualTo(3)
        assertThat(spec.rhythmStyle).isEqualTo(com.shortfilm.domain.model.RhythmStyle.PROGRESSIVE_BUILD)
        assertThat(spec.transitionSfxAssetPath).isEqualTo("audio/sfx/sfx_impact.wav")
        assertThat(spec.sfxVolume).isWithin(0.001f).of(0.42f)
        // Profile shotSpeedProfiles overrides shot-level speedProfile cleanly
        assertThat(spec.shotSpeedProfiles["s1"]).isEqualTo(com.shortfilm.domain.model.SpeedProfile.RAMP_FAST_OUT)
        assertThat(spec.visualEffects).hasSize(2)
    }
}
