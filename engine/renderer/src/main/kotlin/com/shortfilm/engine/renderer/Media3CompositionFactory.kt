package com.shortfilm.engine.renderer

import android.content.Context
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

            val (speedAudioProcessors, speedVideoEffects) = CinemaEffectsFactory.createSpeedEffects(
                sourceClipDurationMs = effectiveClipDurMs,
                speedProfile = clip.speedProfile,
                keepOriginalAudio = timeline.keepOriginalAudio
            )

            val effectiveClipOutputMs = (clip.outputDurationMs -
                (if (hasBridgedIn) clip.overlapInMs else 0L) -
                (if (hasBridgedOut) clip.overlapOutMs else 0L)).coerceAtLeast(250L)

            val clipAudioProcessors = buildList<AudioProcessor> {
                addAll(speedAudioProcessors)
                if (timeline.keepOriginalAudio) {
                    add(
                        CrossfadeGainAudioProcessor(
                            totalDurationMs = effectiveClipOutputMs,
                            fadeInMs = clip.audioFadeInMs,
                            fadeOutMs = clip.audioFadeOutMs,
                            masterGain = 0.65f
                        )
                    )
                }
            }

            val videoEffects = mutableListOf<Effect>()
            videoEffects += speedVideoEffects
            videoEffects += CinemaEffectsFactory.createPresentationCropEffect(
                outputWidth = timeline.outputWidth,
                outputHeight = timeline.outputHeight
            )
            videoEffects += CinemaEffectsFactory.createLut3DEffect(timeline.colorGrading)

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
                    visibleEndMs = titleSpec.endMs.coerceAtMost(clip.outputDurationMs)
                )
            }

            editedVideoItems += EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(clipAudioProcessors, videoEffects))
                .setRemoveAudio(!timeline.keepOriginalAudio)
                .build()

            if (hasBridgedOut) {
                val bridgeFile = preRenderedTransitions.getValue(idx)
                val bridgeEffects = listOf(
                    CinemaEffectsFactory.createPresentationCropEffect(
                        outputWidth = timeline.outputWidth,
                        outputHeight = timeline.outputHeight
                    ),
                    CinemaEffectsFactory.createLut3DEffect(timeline.colorGrading)
                )
                editedVideoItems += EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(bridgeFile)))
                    .setEffects(Effects(emptyList(), bridgeEffects))
                    .setRemoveAudio(true)
                    .build()
            }
        }

        val videoTrackTypes = if (timeline.keepOriginalAudio) {
            setOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO)
        } else {
            setOf(C.TRACK_TYPE_VIDEO)
        }
        val videoSequence = EditedMediaItemSequence.Builder(videoTrackTypes)
            .addItems(editedVideoItems)
            .build()
        val sequences = mutableListOf(videoSequence)

        val cachedMusicFile = materializeMusicAsset(context, timeline.musicAssetPath)
        if (cachedMusicFile != null && cachedMusicFile.exists() && timeline.totalDurationMs > 0L) {
            val trackDurationMs = readAudioDurationMs(cachedMusicFile).coerceAtLeast(1_000L)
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
                    masterGain = 1.0f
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

        return Composition.Builder(sequences)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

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

    fun materializeMusicAsset(context: Context, assetPath: String): File? {
        if (assetPath.isBlank()) return null
        return runCatching {
            val cacheAudioDir = File(context.cacheDir, "audio_tracks").apply { mkdirs() }
            val safeName = assetPath.substringAfterLast('/')
            val outFile = File(cacheAudioDir, safeName)
            if (!outFile.exists() || outFile.length() == 0L) {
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
