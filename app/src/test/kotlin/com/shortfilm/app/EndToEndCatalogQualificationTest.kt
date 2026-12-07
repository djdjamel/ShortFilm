package com.shortfilm.app

import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.camera.ImageProxyLease
import com.shortfilm.core.camera.SensorAxisRemapper
import com.shortfilm.core.common.AppResult
import com.shortfilm.data.sync.PackArchiveException
import com.shortfilm.data.sync.PackArchiveInstaller
import com.shortfilm.data.sync.SafePackArchiveExtractor
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.ExportResolution
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ProjectStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.ScoringWeights
import com.shortfilm.domain.model.ShotCaptureStatus
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.model.UserSettings
import com.shortfilm.domain.model.VideoTake
import com.shortfilm.engine.analyzer.FrameSampleMetrics
import com.shortfilm.engine.analyzer.OptimalWindowSelector
import com.shortfilm.engine.effects.CinemaLut3DGenerator
import com.shortfilm.engine.renderer.ForegroundServiceTypeSelector
import com.shortfilm.engine.renderer.PrePassThermalDecision
import com.shortfilm.engine.renderer.ThermalLevel
import com.shortfilm.engine.renderer.ThermalRenderPolicy
import com.shortfilm.engine.template.TemplateParser
import com.shortfilm.engine.timeline.BeatGridGenerator
import com.shortfilm.engine.timeline.ShotBoundaryVisualProfile
import com.shortfilm.engine.timeline.TimelineGenerator
import com.shortfilm.engine.timeline.TransitionQualifier
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Qualification croisée automatisée (Phase 7 : tâches 7.1, 7.2 et 7.3) :
 * - 7.1 : scénario de référence complet `travel_cinematic_001` (multi-prises, 16:9 + 9:16, 1080p/4K)
 * - 7.2 : généralisation aux 11 templates initiaux + 2 packs d'extension
 * - 7.3 : 7 scénarios de dégradation et résilience (Beat Grid, INSUFFICIENT_DATA, capteurs/bail,
 *         sécurité ZIP/SHA-256, fallback MATCH_CUT->CUT, thermique/FGS API 34-36, gratuité + purge).
 */
class EndToEndCatalogQualificationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val parser = TemplateParser()
    private val timelineGenerator = TimelineGenerator()

    private fun resolveAssetsRoot(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/assets from ${File(".").absolutePath}")
    }

    private fun buildSyntheticMultiTakeProject(
        template: FilmTemplate,
        renderProfile: RenderProfile,
        aspectRatio: AspectRatio
    ): FilmProject {
        val projectShots = template.allShots.mapIndexed { idx, shot ->
            val pShotId = "ps_${template.id}_$idx"
            val sourceDurMs = shot.minSourceDurationMs + 2_000L
            val fps = if (shot.allowSlowMotion || idx % 3 == 0) 60f else 30f
            val takePrimary = VideoTake(
                id = "take_${template.id}_${idx}_1",
                projectShotId = pShotId,
                takeNumber = 1,
                localUri = "/tmp/fake_${template.id}_${idx}_1.mp4",
                thumbnailUri = "/tmp/fake_${template.id}_${idx}_1.jpg",
                proxyUri = null,
                durationMs = sourceDurMs,
                width = 1920,
                height = 1080,
                fps = fps,
                rotationDegrees = 0,
                qualityScore = 0.88f,
                isPreferred = true,
                createdAtEpochMs = 1_000L + idx
            )
            // Multi-prises sur au moins 3 plans pour valider la rétention et la sélection préférée
            val takes = if (idx < 3) {
                listOf(
                    takePrimary.copy(
                        id = "take_${template.id}_${idx}_0",
                        takeNumber = 0,
                        qualityScore = 0.62f,
                        isPreferred = false
                    ),
                    takePrimary
                )
            } else {
                listOf(takePrimary)
            }
            ProjectShot(
                id = pShotId,
                projectId = "proj_${template.id}",
                templateShot = shot,
                selectedTakeId = takePrimary.id,
                customTrimStartMs = null,
                customTrimEndMs = null,
                status = ShotCaptureStatus.CAPTURED,
                takes = takes
            )
        }
        return FilmProject(
            id = "proj_${template.id}",
            title = template.name,
            template = template,
            experienceMode = ExperienceMode.CREATOR,
            renderProfile = renderProfile,
            aspectRatio = aspectRatio,
            status = ProjectStatus.READY_TO_RENDER,
            currentShotIndex = 0,
            shots = projectShots,
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 2_000L
        )
    }

    @Test
    fun `7_1 travel_cinematic_001 reference qualification passes multi-take 16_9 and 9_16 in 1080p and 4K`() {
        val assets = resolveAssetsRoot()
        val index = (parser.parseIndex(File(assets, "templates/index.json").readText()) as AppResult.Success).data
        val bpmById = index.musicTracks.associate { it.id to it.bpm }
        val rawJson = File(assets, "templates/travel_cinematic_001.json").readText()
        val template = (parser.parseAndValidate(rawJson, bpmById.keys) as AppResult.Success).data

        assertThat(template.totalShots).isEqualTo(8)

        val variants = listOf(
            Triple(RenderProfile.CINEMATIC, AspectRatio.HORIZONTAL_16_9, 2160),
            Triple(RenderProfile.CINEMATIC, AspectRatio.HORIZONTAL_16_9, 1080),
            Triple(RenderProfile.SOCIAL, AspectRatio.VERTICAL_9_16, 1080),
            Triple(RenderProfile.SOCIAL, AspectRatio.VERTICAL_9_16, 2160)
        )

        variants.forEach { (profile, ratio, shortEdge) ->
            val project = buildSyntheticMultiTakeProject(template, profile, ratio)
            val multiTakeShotsCount = project.shots.count { it.takes.size >= 2 }
            assertThat(multiTakeShotsCount).isAtLeast(3)

            val trackBpm = bpmById.getValue(template.profileSpec(profile).musicTrackId)
            val beatGrid = BeatGridGenerator.generateFromBpm(trackBpm, 60_000L)

            val tl1 = timelineGenerator.generate(project = project, shortEdgePx = shortEdge, beatGrid = beatGrid)
            val tl2 = timelineGenerator.generate(project = project, shortEdgePx = shortEdge, beatGrid = beatGrid)
            assertThat(tl1).isEqualTo(tl2)
            assertThat(tl1.clips).hasSize(8)
            assertThat(tl1.totalDurationMs).isGreaterThan(5_000L)
            assertThat(tl1.musicBpm).isEqualTo(trackBpm)
            assertThat(tl1.beatGridMs).isNotEmpty()
            if (profile == RenderProfile.SOCIAL) {
                assertThat(tl1.beatSyncApplied).isTrue()
            }

            val expectedShort = shortEdge
            val actualShort = minOf(tl1.outputWidth, tl1.outputHeight)
            assertThat(actualShort).isEqualTo(expectedShort)

            val lut = CinemaLut3DGenerator.getOrBuildCube(tl1.colorGrading)
            assertThat(lut.size).isEqualTo(CinemaLut3DGenerator.CUBE_SIZE)
        }
    }

    @Test
    fun `7_2 all 16 initial and enriched templates plus 2 extension packs qualify cleanly across both render profiles`() {
        val assets = resolveAssetsRoot()
        val index = (parser.parseIndex(File(assets, "templates/index.json").readText()) as AppResult.Success).data
        assertThat(index.templateFiles).hasSize(16)
        val bpmById = index.musicTracks.associate { it.id to it.bpm }

        val packFiles = listOf("packs/alpine_roadtrip_001.json", "packs/film_noir_001.json")
        val allPaths = index.templateFiles + packFiles
        val qualifiedIds = mutableSetOf<String>()
        val categories = mutableSetOf<TemplateCategory>()

        allPaths.forEach { relPath ->
            val tplRes = parser.parseAndValidate(File(assets, relPath).readText(), bpmById.keys)
            assertThat(tplRes).isInstanceOf(AppResult.Success::class.java)
            val tpl = (tplRes as AppResult.Success).data
            qualifiedIds += tpl.id
            categories += tpl.category

            assertThat(File(assets, tpl.thumbnailUri!!).isFile).isTrue()
            assertThat(File(assets, tpl.previewVideoUri!!).isFile).isTrue()

            RenderProfile.entries.forEach { profile ->
                val project = buildSyntheticMultiTakeProject(tpl, profile, tpl.defaultAspectRatio)
                val bpm = bpmById[tpl.profileSpec(profile).musicTrackId] ?: 0
                val beatGrid = bpm.takeIf { BeatGridGenerator.isValidBpm(it) }
                    ?.let { BeatGridGenerator.generateFromBpm(it, 60_000L) }

                val timeline = timelineGenerator.generate(project = project, beatGrid = beatGrid)
                assertThat(timeline.clips).hasSize(tpl.totalShots)
                assertThat(timeline.totalDurationMs).isGreaterThan(3_000L)

                timeline.clips.forEachIndexed { i, clip ->
                    val takeDur = project.shots[i].selectedTake!!.durationMs
                    assertThat(clip.trimStartMs).isAtLeast(0L)
                    assertThat(clip.trimEndMs).isGreaterThan(clip.trimStartMs)
                    assertThat(clip.trimEndMs).isAtMost(takeDur)
                    assertThat(clip.outputDurationMs).isAtLeast(500L)
                }

                val cube = CinemaLut3DGenerator.getOrBuildCube(timeline.colorGrading)
                assertThat(cube.size).isEqualTo(17)
            }
        }

        assertThat(qualifiedIds).containsAtLeast(
            "travel_cinematic_001",
            "baby_memories_001",
            "product_showcase_001",
            "food_commercial_001",
            "gym_motivation_001",
            "birthday_memories_001",
            "cinematic_portrait_001",
            "velocity_flow_001",
            "glitch_hype_001",
            "vintage_vlog_001",
            "couple_memories_001",
            "cinematic_trailer_001",
            "alpine_roadtrip_001",
            "film_noir_001"
        )
        assertThat(qualifiedIds).hasSize(18)
        assertThat(categories).containsExactlyElementsIn(TemplateCategory.entries)
    }

    @Test
    fun `7_3 degraded and resilience scenarios behave deterministically across all modules`() = runTest {
        // 1. Beat Grid determinism
        val gridA = BeatGridGenerator.generateFromBpm(118, 20_000L)
        val gridB = BeatGridGenerator.generateFromBpm(118, 20_000L)
        assertThat(gridA.beatTimestampsMs).isEqualTo(gridB.beatTimestampsMs)
        assertThat(gridA.beatTimestampsMs).isNotEmpty()

        // 2. INSUFFICIENT_DATA analyzer fallback on short/dark/sparse takes
        val darkSample = FrameSampleMetrics(100L, 0.5f, 0.1f, 0.2f, 0.5f, meanLuma = 3f)
        val sparseRes = OptimalWindowSelector.selectBestWindow(
            sourceDurationMs = 900L,
            targetDurationMs = 700L,
            weights = ScoringWeights(),
            expectedMovement = com.shortfilm.domain.model.CameraMovement.STATIC,
            samples = listOf(darkSample)
        )
        assertThat(sparseRes.confidence).isEqualTo(AnalysisConfidence.INSUFFICIENT_DATA)

        // 3. Sensor remapping & single-close ImageProxyLease
        val remappedFront = SensorAxisRemapper.remapGyroscopeToDisplay(
            wx = 0.2f,
            wy = 0.8f,
            wz = 0f,
            displayRotation = SensorAxisRemapper.ROTATION_90,
            isFrontCamera = true
        )
        assertThat(remappedFront.yawRadPerSec).isLessThan(0f)

        var closeCount = 0
        val lease = ImageProxyLease { closeCount++ }
        assertThat(lease.retain()).isTrue()
        lease.release()
        assertThat(closeCount).isEqualTo(0)
        lease.release()
        lease.release()
        assertThat(closeCount).isEqualTo(1)

        // 4. Pack security: Zip Slip & invalid JSON rollback leaving existing pack untouched
        val existingPack = File(tmp.root, "packs/pack_noir_drama").apply { mkdirs() }
        val existingSentinel = File(existingPack, "film_noir_001.json").apply { writeText("v1-intact") }
        val installer = PackArchiveInstaller(parser)
        val badArchive = tmp.newFile("bad.zip").apply {
            val bos = ByteArrayOutputStream()
            ZipOutputStream(bos).use { z ->
                z.putNextEntry(ZipEntry("../../evil.txt"))
                z.write("pwn".toByteArray())
                z.closeEntry()
            }
            writeBytes(bos.toByteArray())
        }
        val installRes = installer.stageValidateAndSwapZipArchive(
            packId = "pack_noir_drama",
            archiveFile = badArchive,
            expectedSizeBytes = badArchive.length(),
            expectedSha256 = SafePackArchiveExtractor.sha256Of(badArchive),
            stagingRootDir = File(tmp.root, "staging"),
            packsRootDir = File(tmp.root, "packs")
        ) {}
        assertThat(installRes).isInstanceOf(AppResult.Error::class.java)
        assertThat(existingSentinel.readText()).isEqualTo("v1-intact")
        try {
            installer.validateHttpsUrl("http://insecure.example.com/pack.zip")
            org.junit.Assert.fail("Expected HTTP URL rejection")
        } catch (_: PackArchiveException) {
        }

        // 5. Transitions: Match Cut incompatible -> hard CUT fallback
        val mismatchTransition = TransitionQualifier.qualifyTransition(
            requestedType = TransitionType.MATCH_CUT,
            renderProfile = RenderProfile.CINEMATIC,
            outgoingMovement = com.shortfilm.domain.model.CameraMovement.STATIC,
            incomingMovement = com.shortfilm.domain.model.CameraMovement.STATIC,
            outgoingVisual = ShotBoundaryVisualProfile(0.2f, 0.2f, 0.05f, 180f),
            incomingVisual = ShotBoundaryVisualProfile(0.85f, 0.85f, 0.45f, 25f),
            maxAllowedOverlapMs = 420L
        )
        assertThat(mismatchTransition.effectiveType).isEqualTo(TransitionType.CUT)

        // 6. Thermal downgrade & FGS selection API 34/35/36
        val thermalSevere = ThermalRenderPolicy.decideBeforePass(2160, ThermalLevel.SEVERE)
        assertThat(thermalSevere).isInstanceOf(PrePassThermalDecision.Proceed::class.java)
        assertThat((thermalSevere as PrePassThermalDecision.Proceed).effectiveShortEdgePx).isEqualTo(1080)
        assertThat(ThermalRenderPolicy.decideBeforePass(1080, ThermalLevel.CRITICAL))
            .isInstanceOf(PrePassThermalDecision.AbortBeforePass::class.java)
        assertThat(ForegroundServiceTypeSelector.resolveForegroundServiceType(34))
            .isEqualTo(ForegroundServiceTypeSelector.TYPE_DATA_SYNC)
        assertThat(ForegroundServiceTypeSelector.resolveForegroundServiceType(35))
            .isEqualTo(ForegroundServiceTypeSelector.TYPE_MEDIA_PROCESSING)
        assertThat(ForegroundServiceTypeSelector.resolveForegroundServiceType(36))
            .isEqualTo(ForegroundServiceTypeSelector.TYPE_MEDIA_PROCESSING)

        // 7. 100% free model (all 8 LUTs & 4K unlocked) + take retention preference & selection
        assertThat(ColorGradingProfile.entries).hasSize(8)
        assertThat(ExportResolution.entries).contains(ExportResolution.UHD_4K)
        val retentionOff = UserSettings(keepUnusedTakes = false)
        assertThat(retentionOff.keepUnusedTakes).isFalse()
    }
}
