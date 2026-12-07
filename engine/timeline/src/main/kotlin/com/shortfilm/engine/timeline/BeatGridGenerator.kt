package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.RhythmStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class BeatGridSource {
    ANALYTICAL_BPM,
    AUDIO_ONSET_DETECTION,
    NONE
}

data class BeatGrid(
    val bpm: Int,
    val beatTimestampsMs: List<Long>,
    val strongBeatTimestampsMs: List<Long>,
    val source: BeatGridSource
)

/**
 * Generates deterministic musical beat grids from declared BPM (`45..220`) or detected PCM
 * onset peaks, and snaps cut boundaries within profile-specific narrative tolerance windows.
 */
object BeatGridGenerator {

    const val MIN_VALID_BPM = 45
    const val MAX_VALID_BPM = 220
    const val SOCIAL_SNAP_WINDOW_MS = 280L
    const val CINEMATIC_SNAP_WINDOW_MS = 180L
    const val BEAT_LOCKED_SNAP_WINDOW_MS = 340L

    fun isValidBpm(bpm: Int): Boolean = bpm in MIN_VALID_BPM..MAX_VALID_BPM

    fun generateFromBpm(
        bpm: Int,
        totalDurationMs: Long,
        firstOnsetMs: Long = 0L,
        beatsPerBar: Int = 4
    ): BeatGrid {
        if (!isValidBpm(bpm) || totalDurationMs <= 0L) {
            return BeatGrid(0, emptyList(), emptyList(), BeatGridSource.NONE)
        }
        val beatIntervalMs = 60_000.0 / bpm.toDouble()
        val safeFirst = firstOnsetMs.coerceIn(0L, totalDurationMs)
        val safeBar = beatsPerBar.coerceAtLeast(1)

        val beats = mutableListOf<Long>()
        val strongBeats = mutableListOf<Long>()
        var idx = 0
        while (true) {
            val tMs = (safeFirst + idx * beatIntervalMs).roundToLong()
            if (tMs > totalDurationMs) break
            beats += tMs
            if (idx % safeBar == 0) {
                strongBeats += tMs
            }
            idx++
        }
        return BeatGrid(
            bpm = bpm,
            beatTimestampsMs = beats,
            strongBeatTimestampsMs = strongBeats,
            source = BeatGridSource.ANALYTICAL_BPM
        )
    }

    fun generateFromOnsets(
        onsetTimestampsMs: List<Long>,
        totalDurationMs: Long
    ): BeatGrid {
        val cleaned = mutableListOf<Long>()
        for (ts in onsetTimestampsMs.sorted()) {
            if (ts < 0L || (totalDurationMs > 0L && ts > totalDurationMs)) continue
            if (cleaned.isEmpty() || ts - cleaned.last() >= 200L) {
                cleaned += ts
            }
        }
        if (cleaned.isEmpty()) {
            return BeatGrid(0, emptyList(), emptyList(), BeatGridSource.NONE)
        }
        val estimatedBpm = if (cleaned.size >= 2) {
            val intervals = cleaned.zipWithNext { a, b -> (b - a).toDouble() }
                .filter { it in 270.0..1_350.0 }
                .sorted()
            if (intervals.isNotEmpty()) {
                val medianInterval = intervals[intervals.size / 2]
                (60_000.0 / medianInterval).roundToInt().coerceIn(MIN_VALID_BPM, MAX_VALID_BPM)
            } else 0
        } else 0

        val strong = cleaned.filterIndexed { index, _ -> index % 2 == 0 }
        return BeatGrid(
            bpm = estimatedBpm,
            beatTimestampsMs = cleaned,
            strongBeatTimestampsMs = if (strong.isNotEmpty()) strong else cleaned,
            source = BeatGridSource.AUDIO_ONSET_DETECTION
        )
    }

    /**
     * Adjusts [targetCutMs] toward the closest musical beat inside narrative limits:
     * - [RenderProfile.SOCIAL]: `±280 ms` (prefers strong beats, falls back to any beat).
     * - [RenderProfile.CINEMATIC]: `±180 ms` on **strong beats only** to keep narrative breathing room.
     */
    fun snapCutTimestampMs(
        targetCutMs: Long,
        beatGrid: BeatGrid,
        renderProfile: RenderProfile,
        minCutMs: Long,
        maxCutMs: Long,
        rhythmStyle: RhythmStyle = RhythmStyle.STEADY
    ): Long {
        if (beatGrid.source == BeatGridSource.NONE || minCutMs >= maxCutMs) {
            return targetCutMs.coerceIn(minOf(minCutMs, maxCutMs), maxOf(minCutMs, maxCutMs))
        }

        val maxWindow = when {
            rhythmStyle == RhythmStyle.BEAT_LOCKED -> BEAT_LOCKED_SNAP_WINDOW_MS
            renderProfile == RenderProfile.SOCIAL -> SOCIAL_SNAP_WINDOW_MS
            else -> CINEMATIC_SNAP_WINDOW_MS
        }

        val strongCandidates = beatGrid.strongBeatTimestampsMs
            .filter { it in minCutMs..maxCutMs && abs(it - targetCutMs) <= maxWindow }
        val chosenStrong = strongCandidates.minByOrNull { abs(it - targetCutMs) }
        if (chosenStrong != null) return chosenStrong

        if (renderProfile == RenderProfile.SOCIAL || rhythmStyle == RhythmStyle.BEAT_LOCKED) {
            val beatCandidates = beatGrid.beatTimestampsMs
                .filter { it in minCutMs..maxCutMs && abs(it - targetCutMs) <= maxWindow }
            val chosenBeat = beatCandidates.minByOrNull { abs(it - targetCutMs) }
            if (chosenBeat != null) return chosenBeat
        }

        return targetCutMs.coerceIn(minCutMs, maxCutMs)
    }
}
