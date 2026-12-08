package com.shortfilm.engine.renderer

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.shortfilm.engine.effects.CinemaEffectsFactory
import com.shortfilm.engine.effects.CrossfadeGainAudioProcessor
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineClip
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToLong
import kotlin.math.sqrt

data class AudioMixGains(
    val sourceMasterGain: Float,
    val musicMasterGain: Float,
    val sfxMasterGain: Float = 0f
)

data class AudioSfxCue(
    val clipIndex: Int,
    val startTimelineMs: Long,
    val playDurationMs: Long
)

sealed interface AudioLaneSegment {
    data class Gap(val durationMs: Long) : AudioLaneSegment
    data class ClipAudio(val clipIndex: Int, val clip: TimelineClip) : AudioLaneSegment
}

/**
 * Pure-Kotlin audio timeline planner that maps source clips onto parallel audio lanes
 * using un-shortened clip bounds (`trimStartMs..trimEndMs`, `outputDurationMs`) and explicit gaps
 * so pre-rendered video transition bridges (`CROSS_DISSOLVE`, `WHIP_PAN`, `GLITCH`, etc.) never interrupt
 * source audio continuity, while placing discreet non-overlapping SFX cues within strict headroom.
 */
object OriginalAudioLanePlanner {

    fun computeMixGains(
        hasOriginalAudioLanes: Boolean,
        hasMusic: Boolean,
        hasSfx: Boolean = false,
        requestedSfxVolume: Float = 0.35f
    ): AudioMixGains {
        val baseSource = when {
            hasOriginalAudioLanes && hasMusic -> 0.50f
            hasOriginalAudioLanes -> 0.70f
            else -> 0f
        }
        val baseMusic = when {
            hasOriginalAudioLanes && hasMusic -> 0.25f
            hasMusic -> 0.90f
            else -> 0f
        }
        if (!hasSfx || requestedSfxVolume <= 0.005f) {
            return AudioMixGains(sourceMasterGain = baseSource, musicMasterGain = baseMusic, sfxMasterGain = 0f)
        }
        val safeSfx = (requestedSfxVolume.coerceIn(0f, 0.75f) * 0.45f)
        val worstCasePeak = baseSource * sqrt(2.0f) + baseMusic + safeSfx
        val scale = if (worstCasePeak > 0.95f) 0.95f / worstCasePeak else 1.0f
        return AudioMixGains(
            sourceMasterGain = baseSource * scale,
            musicMasterGain = baseMusic * scale,
            sfxMasterGain = safeSfx * scale
        )
    }

    fun planSfxCues(
        timeline: FilmTimeline,
        sfxDurationMs: Long
    ): List<AudioSfxCue> {
        if (timeline.clips.size < 2 || sfxDurationMs <= 50L || timeline.totalDurationMs <= 0L) {
            return emptyList()
        }
        val minSpacingMs = maxOf(900L, sfxDurationMs + 150L)
        val cues = mutableListOf<AudioSfxCue>()
        var lastCueStartMs = -minSpacingMs
        var lastCueEndMs = -450L

        for (idx in 0 until timeline.clips.lastIndex) {
            val clip = timeline.clips[idx]
            val eligible = clip.overlapOutMs > 0L || clip.transitionOut.isBridgedTransition || clip.isCutOnStrongBeat
            if (!eligible) continue

            val rawStart = if (clip.overlapOutMs > 0L) {
                clip.timelineEndMs - clip.overlapOutMs - sfxDurationMs / 4L
            } else {
                clip.timelineEndMs - sfxDurationMs / 3L
            }
            val startMs = rawStart.coerceIn(0L, (timeline.totalDurationMs - 120L).coerceAtLeast(0L))
            val playDurMs = minOf(sfxDurationMs, timeline.totalDurationMs - startMs)
            if (playDurMs < 120L) continue
            if (startMs < lastCueEndMs + 450L) continue
            if (startMs - lastCueStartMs < minSpacingMs) continue

            cues += AudioSfxCue(
                clipIndex = idx,
                startTimelineMs = startMs,
                playDurationMs = playDurMs
            )
            lastCueStartMs = startMs
            lastCueEndMs = startMs + playDurMs
        }
        return cues
    }

    fun planAudioLanes(
        timeline: FilmTimeline,
        clipHasAudio: (TimelineClip) -> Boolean = { true }
    ): List<List<AudioLaneSegment>> {
        if (!timeline.keepOriginalAudio || timeline.clips.isEmpty()) return emptyList()

        val lanes = mutableListOf<MutableList<AudioLaneSegment>>()
        val laneCursorsMs = mutableListOf<Long>()

        timeline.clips.forEachIndexed { idx, clip ->
            if (!clipHasAudio(clip) || clip.outputDurationMs <= 0L) return@forEachIndexed

            val clipStartMs = clip.timelineStartMs.coerceAtLeast(0L)
            var targetLaneIdx = -1
            for (l in laneCursorsMs.indices) {
                if (laneCursorsMs[l] <= clipStartMs) {
                    targetLaneIdx = l
                    break
                }
            }
            if (targetLaneIdx < 0) {
                lanes += mutableListOf<AudioLaneSegment>()
                laneCursorsMs += 0L
                targetLaneIdx = lanes.lastIndex
            }

            val gapMs = clipStartMs - laneCursorsMs[targetLaneIdx]
            if (gapMs > 0L) {
                lanes[targetLaneIdx] += AudioLaneSegment.Gap(gapMs)
            }
            lanes[targetLaneIdx] += AudioLaneSegment.ClipAudio(clipIndex = idx, clip = clip)
            laneCursorsMs[targetLaneIdx] = clipStartMs + clip.outputDurationMs
        }

        return lanes.filter { lane -> lane.any { it is AudioLaneSegment.ClipAudio } }
    }
}

@OptIn(UnstableApi::class)
object Media3CompositionFactory {

    fun buildComposition(
        context: Context,
        timeline: FilmTimeline,
        preRenderedTransitions: Map<Int, File> = emptyMap()
    ): Composition {
        val editedVideoItems = mutableListOf<EditedMediaItem>()

        timeline.clips.forEachIndexed { idx, clip ->
            val hasBridgedIn = idx > 0 && preRenderedTransitions.containsKey(idx - 1) && clip.overlapInMs > 0L
            val hasBridgedOut = preRenderedTransitions.containsKey(idx) && clip.overlapOutMs > 0L

            val trimInDeltaSourceMs = if (hasBridgedIn) {
                estimateSourceDurationForOutputOverlap(clip, clip.overlapInMs)
            } else 0L
            val trimOutDeltaSourceMs = if (hasBridgedOut) {
                estimateSourceDurationForOutputOverlap(clip, clip.overlapOutMs)
            } else 0L

            val clippedStartMs = clip.trimStartMs + trimInDeltaSourceMs
            val clippedEndMs = (clip.trimEndMs - trimOutDeltaSourceMs).coerceAtLeast(clippedStartMs + 250L)
            val effectiveClipDurMs = (clippedEndMs - clippedStartMs).coerceAtLeast(250L)

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(File(clip.localVideoPath)))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clippedStartMs)
                        .setEndPositionMs(clippedEndMs)
                        .build()
                )
                .build()

            val (_, speedVideoEffects) = CinemaEffectsFactory.createSpeedEffects(
                sourceClipDurationMs = effectiveClipDurMs,
                speedProfile = clip.speedProfile,
                keepOriginalAudio = false
            )

            val effectiveClipOutputMs = (clip.outputDurationMs -
                (if (hasBridgedIn) clip.overlapInMs else 0L) -
                (if (hasBridgedOut) clip.overlapOutMs else 0L)).coerceAtLeast(250L)

            val lutEffect = CinemaEffectsFactory.createLut3DEffect(
                profile = timeline.colorGrading,
                intensity = timeline.lutIntensity
            )
            val postProcessEffect = CinemaEffectsFactory.createPostProcessEffect(timeline.visualEffects)

            val videoEffects = mutableListOf<Effect>()
            videoEffects += speedVideoEffects
            videoEffects += CinemaEffectsFactory.createPresentationCropEffect(
                outputWidth = timeline.outputWidth,
                outputHeight = timeline.outputHeight
            )
            lutEffect?.let { videoEffects += it }
            postProcessEffect?.let { videoEffects += it }

            val effectiveTransitionIn = if (hasBridgedIn || clip.overlapInMs <= 0L) {
                com.shortfilm.domain.model.TransitionType.CUT
            } else clip.transitionIn
            val effectiveTransitionOut = if (hasBridgedOut || clip.overlapOutMs <= 0L) {
                if (clip.transitionOut == com.shortfilm.domain.model.TransitionType.FADE_BLACK) {
                    com.shortfilm.domain.model.TransitionType.FADE_BLACK
                } else {
                    com.shortfilm.domain.model.TransitionType.CUT
                }
            } else clip.transitionOut
            CinemaEffectsFactory.createDynamicTransitionGeometryEffect(
                outputDurationMs = effectiveClipOutputMs,
                transitionIn = effectiveTransitionIn,
                transitionOut = effectiveTransitionOut,
                whipPanAxisX = clip.whipPanAxisX,
                whipPanAxisY = clip.whipPanAxisY
            )?.let { videoEffects += it }

            videoEffects += CinemaEffectsFactory.createClipFadeAndTransitionMatrixEffect(
                outputDurationMs = effectiveClipOutputMs,
                fadeInMs = if (hasBridgedIn) 0L else clip.fadeInDurationMs,
                fadeOutMs = if (hasBridgedOut) 0L else clip.fadeOutDurationMs,
                transitionOut = effectiveTransitionOut
            )
            if (idx == 0 && timeline.openingTitle != null) {
                val titleSpec = timeline.openingTitle!!
                videoEffects += CinemaEffectsFactory.createOpeningTitleOverlayEffect(
                    titleText = titleSpec.title,
                    subtitleText = titleSpec.subtitle,
                    visibleEndMs = titleSpec.endMs.coerceAtMost(clip.outputDurationMs),
                    titleTypography = timeline.titleTypography
                )
            }
            if (idx == timeline.clips.lastIndex && timeline.showClosingTitle && timeline.closingTitle != null) {
                val endSpec = timeline.closingTitle!!
                videoEffects += CinemaEffectsFactory.createClosingTitleOverlayEffect(
                    titleText = endSpec.title,
                    subtitleText = endSpec.subtitle,
                    clipDurationMs = effectiveClipOutputMs,
                    titleTypography = timeline.titleTypography
                )
            }

            // Video track carries visuals only; original source audio runs on continuous overlapping audio lanes below.
            editedVideoItems += EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(emptyList(), videoEffects))
                .setRemoveAudio(true)
                .build()

            if (hasBridgedOut) {
                val bridgeFile = preRenderedTransitions.getValue(idx)
                val bridgeEffects = buildList {
                    add(
                        CinemaEffectsFactory.createPresentationCropEffect(
                            outputWidth = timeline.outputWidth,
                            outputHeight = timeline.outputHeight
                        )
                    )
                    lutEffect?.let { add(it) }
                    postProcessEffect?.let { add(it) }
                }
                editedVideoItems += EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(bridgeFile)))
                    .setEffects(Effects(emptyList(), bridgeEffects))
                    .setRemoveAudio(true)
                    .build()
            }
        }

        val videoSequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO))
            .addItems(editedVideoItems)
            .build()
        val sequences = mutableListOf(videoSequence)

        val audioPathCache = mutableMapOf<String, Boolean>()
        val plannedAudioLanes = OriginalAudioLanePlanner.planAudioLanes(timeline) { clip ->
            audioPathCache.getOrPut(clip.localVideoPath) { hasAudioTrack(File(clip.localVideoPath)) }
        }
        val cachedMusicFile = materializeMusicAsset(context, timeline.musicAssetPath)
        val hasMusic = cachedMusicFile != null && cachedMusicFile.exists() && timeline.totalDurationMs > 0L
        val cachedSfxFile = timeline.transitionSfxAssetPath?.let { materializeAssetFile(context, it, "audio_sfx") }
        val sfxDurationMs = if (cachedSfxFile != null && cachedSfxFile.exists()) {
            readAudioDurationMs(cachedSfxFile).coerceIn(150L, 1_500L)
        } else 0L
        val sfxCues = if (sfxDurationMs > 0L) {
            OriginalAudioLanePlanner.planSfxCues(timeline, sfxDurationMs)
        } else emptyList()

        val mixGains = OriginalAudioLanePlanner.computeMixGains(
            hasOriginalAudioLanes = plannedAudioLanes.isNotEmpty(),
            hasMusic = hasMusic,
            hasSfx = sfxCues.isNotEmpty(),
            requestedSfxVolume = timeline.sfxVolume
        )

        plannedAudioLanes.forEach { laneSegments ->
            val seqBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
            laneSegments.forEach { segment ->
                when (segment) {
                    is AudioLaneSegment.Gap -> {
                        if (segment.durationMs > 0L) {
                            seqBuilder.addGap(segment.durationMs * 1_000L)
                        }
                    }
                    is AudioLaneSegment.ClipAudio -> {
                        val clip = segment.clip
                        val audioMediaItem = MediaItem.Builder()
                            .setUri(Uri.fromFile(File(clip.localVideoPath)))
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(clip.trimStartMs)
                                    .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 250L))
                                    .build()
                            )
                            .build()
                        val (speedAudioProcessors, _) = CinemaEffectsFactory.createSpeedEffects(
                            sourceClipDurationMs = clip.clipDurationMs,
                            speedProfile = clip.speedProfile,
                            keepOriginalAudio = true
                        )
                        val laneAudioProcessors = buildList<AudioProcessor> {
                            addAll(speedAudioProcessors)
                            add(
                                CrossfadeGainAudioProcessor(
                                    totalDurationMs = clip.outputDurationMs,
                                    fadeInMs = clip.audioFadeInMs,
                                    fadeOutMs = clip.audioFadeOutMs,
                                    masterGain = mixGains.sourceMasterGain
                                )
                            )
                        }
                        seqBuilder.addItem(
                            EditedMediaItem.Builder(audioMediaItem)
                                .setEffects(Effects(laneAudioProcessors, emptyList()))
                                .setRemoveVideo(true)
                                .build()
                        )
                    }
                }
            }
            sequences += seqBuilder.build()
        }

        if (hasMusic) {
            val musicFile = checkNotNull(cachedMusicFile)
            val trackDurationMs = readAudioDurationMs(musicFile).coerceAtLeast(1_000L)
            val musicFadeOutMs = timeline.clips.lastOrNull()?.audioFadeOutMs?.coerceAtLeast(450L) ?: 650L
            val musicItems = mutableListOf<EditedMediaItem>()
            var cursorMs = 0L
            while (cursorMs < timeline.totalDurationMs) {
                val tileDurMs = minOf(trackDurationMs, timeline.totalDurationMs - cursorMs).coerceAtLeast(100L)
                val isFirst = cursorMs == 0L
                val isLast = cursorMs + tileDurMs >= timeline.totalDurationMs
                val tileGain = CrossfadeGainAudioProcessor(
                    totalDurationMs = tileDurMs,
                    fadeInMs = if (isFirst) 350L.coerceAtMost(tileDurMs / 2L) else 0L,
                    fadeOutMs = if (isLast) musicFadeOutMs.coerceAtMost(tileDurMs / 2L) else 0L,
                    masterGain = mixGains.musicMasterGain
                )
                val itemBuilder = MediaItem.Builder().setUri(Uri.fromFile(cachedMusicFile))
                if (tileDurMs < trackDurationMs) {
                    itemBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L)
                            .setEndPositionMs(tileDurMs)
                            .build()
                    )
                }
                musicItems += EditedMediaItem.Builder(itemBuilder.build())
                    .setEffects(Effects(listOf(tileGain), emptyList()))
                    .setRemoveVideo(true)
                    .build()
                cursorMs += tileDurMs
            }
            if (musicItems.isNotEmpty()) {
                val musicSequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
                    .addItems(musicItems)
                    .build()
                sequences += musicSequence
            }
        }

        if (cachedSfxFile != null && sfxCues.isNotEmpty() && mixGains.sfxMasterGain > 0.005f) {
            val sfxSeqBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
            var cursorMs = 0L
            sfxCues.forEach { cue ->
                val gapMs = cue.startTimelineMs - cursorMs
                if (gapMs > 0L) {
                    sfxSeqBuilder.addGap(gapMs * 1_000L)
                }
                val sfxGain = CrossfadeGainAudioProcessor(
                    totalDurationMs = cue.playDurationMs,
                    fadeInMs = 25L.coerceAtMost(cue.playDurationMs / 4L),
                    fadeOutMs = 80L.coerceAtMost(cue.playDurationMs / 3L),
                    masterGain = mixGains.sfxMasterGain
                )
                val sfxBuilder = MediaItem.Builder().setUri(Uri.fromFile(cachedSfxFile))
                if (cue.playDurationMs < sfxDurationMs) {
                    sfxBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L)
                            .setEndPositionMs(cue.playDurationMs)
                            .build()
                    )
                }
                sfxSeqBuilder.addItem(
                    EditedMediaItem.Builder(sfxBuilder.build())
                        .setEffects(Effects(listOf(sfxGain), emptyList()))
                        .setRemoveVideo(true)
                        .build()
                )
                cursorMs = cue.startTimelineMs + cue.playDurationMs
            }
            sequences += sfxSeqBuilder.build()
        }

        return Composition.Builder(sequences)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    private fun hasAudioTrack(file: File): Boolean = runCatching {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return@runCatching false
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) return@runCatching true
            }
            false
        } finally {
            runCatching { extractor.release() }
        }
    }.getOrDefault(false)

    private fun readAudioDurationMs(file: File): Long = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5_000L
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrDefault(5_000L)

    private fun estimateSourceDurationForOutputOverlap(
        clip: TimelineClip,
        overlapOutputMs: Long
    ): Long {
        if (overlapOutputMs <= 0L) return 0L
        val ratio = clip.clipDurationMs.toDouble() / clip.outputDurationMs.coerceAtLeast(1L).toDouble()
        return (overlapOutputMs * ratio).roundToLong().coerceAtLeast(50L)
    }

    fun resolveAudioAssetPath(context: Context, requestedPath: String): String? {
        if (requestedPath.isBlank()) return null
        if (assetExists(context, requestedPath)) return requestedPath
        val basePath = requestedPath.substringBeforeLast('.', requestedPath)
        val candidates = listOf("$basePath.m4a", "$basePath.ogg", "$basePath.wav")
        return candidates.firstOrNull { candidate ->
            candidate != requestedPath && assetExists(context, candidate)
        }
    }

    private fun assetExists(context: Context, assetPath: String): Boolean =
        runCatching {
            context.assets.open(assetPath).use { true }
        }.getOrDefault(false)

    fun materializeMusicAsset(context: Context, assetPath: String): File? {
        val resolvedPath = resolveAudioAssetPath(context, assetPath) ?: return null
        return materializeAssetFile(context, resolvedPath, "audio_tracks")
    }

    fun materializeAssetFile(context: Context, assetPath: String, cacheSubDir: String): File? {
        if (assetPath.isBlank()) return null
        return runCatching {
            val cacheDir = File(context.cacheDir, cacheSubDir).apply { mkdirs() }
            val safeName = assetPath.substringAfterLast('/')
            val outFile = File(cacheDir, safeName)
            val expectedBytes = runCatching {
                context.assets.openFd(assetPath).use { afd -> afd.length }
            }.getOrNull()?.takeIf { it > 0L }
            val needsCopy = !outFile.exists() ||
                outFile.length() == 0L ||
                (expectedBytes != null && outFile.length() != expectedBytes)
            if (needsCopy) {
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            outFile
        }.getOrNull()
    }
}
