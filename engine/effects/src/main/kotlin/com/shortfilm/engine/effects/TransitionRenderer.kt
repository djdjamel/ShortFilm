package com.shortfilm.engine.effects

import com.shortfilm.domain.model.TransitionType
import java.io.File

data class TransitionRequest(
    val transitionType: TransitionType,
    val outgoingVideoPath: String,
    val outgoingStartMs: Long,
    val outgoingEndMs: Long,
    val incomingVideoPath: String,
    val incomingStartMs: Long,
    val incomingEndMs: Long,
    val overlapDurationMs: Long,
    val outputWidth: Int,
    val outputHeight: Int,
    val outputFile: File,
    val fps: Int = 30,
    val whipPanDirectionX: Float = 1f,
    val whipPanDirectionY: Float = 0f
)

sealed interface TransitionResult {
    data class Rendered(
        val outputFile: File,
        val durationMs: Long,
        val frameCount: Int
    ) : TransitionResult

    data class FallbackToCut(val reason: String) : TransitionResult
}

/**
 * Decoupled transition bridge renderer allowing independent validation of GPU bi-texture
 * transitions (`CROSS_DISSOLVE`, `WHIP_PAN`) with deterministic fallback to hard `CUT`.
 */
interface TransitionRenderer {
    suspend fun renderTransition(request: TransitionRequest): TransitionResult
}
