package com.shortfilm.engine.renderer

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.shortfilm.engine.effects.CinemaEffectsFactory
import com.shortfilm.engine.timeline.FilmTimeline
import java.io.File
import java.io.FileOutputStream

@OptIn(UnstableApi::class)
object Media3CompositionFactory {

    fun buildComposition(
        context: Context,
        timeline: FilmTimeline
    ): Composition {
        val editedVideoItems = timeline.clips.mapIndexed { idx, clip ->
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(File(clip.localVideoPath)))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
                .build()

            val (speedAudioProcessors, speedVideoEffects) = CinemaEffectsFactory.createSpeedEffects(
                sourceClipDurationMs = clip.clipDurationMs,
                speedProfile = clip.speedProfile,
                keepOriginalAudio = timeline.keepOriginalAudio
            )

            val videoEffects = mutableListOf<Effect>()
            videoEffects += speedVideoEffects
            videoEffects += CinemaEffectsFactory.createPresentationCropEffect(
                outputWidth = timeline.outputWidth,
                outputHeight = timeline.outputHeight
            )
            videoEffects += CinemaEffectsFactory.createLut3DEffect(timeline.colorGrading)
            CinemaEffectsFactory.createDynamicTransitionGeometryEffect(
                outputDurationMs = clip.outputDurationMs,
                transitionIn = clip.transitionIn,
                transitionOut = clip.transitionOut
            )?.let { videoEffects += it }

            videoEffects += CinemaEffectsFactory.createClipFadeAndTransitionMatrixEffect(
                outputDurationMs = clip.outputDurationMs,
                fadeInMs = clip.fadeInDurationMs,
                fadeOutMs = clip.fadeOutDurationMs,
                transitionOut = clip.transitionOut
            )
            if (idx == 0 && timeline.openingTitle != null) {
                val titleSpec = timeline.openingTitle!!
                videoEffects += CinemaEffectsFactory.createOpeningTitleOverlayEffect(
                    titleText = titleSpec.title,
                    subtitleText = titleSpec.subtitle,
                    visibleEndMs = titleSpec.endMs.coerceAtMost(clip.outputDurationMs)
                )
            }

            EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(speedAudioProcessors, videoEffects))
                .setRemoveAudio(!timeline.keepOriginalAudio)
                .build()
        }

        val videoSequence = EditedMediaItemSequence.Builder(editedVideoItems).build()
        val sequences = mutableListOf(videoSequence)

        val cachedMusicFile = materializeMusicAsset(context, timeline.musicAssetPath)
        if (cachedMusicFile != null && cachedMusicFile.exists()) {
            val musicItem = EditedMediaItem.Builder(
                MediaItem.fromUri(Uri.fromFile(cachedMusicFile))
            ).setRemoveVideo(true).build()
            val musicSequence = EditedMediaItemSequence.Builder(listOf(musicItem))
                .setIsLooping(true)
                .build()
            sequences += musicSequence
        }

        return Composition.Builder(sequences)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .experimentalSetForceAudioTrack(true)
            .build()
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
