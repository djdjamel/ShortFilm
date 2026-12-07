package com.shortfilm.engine.timeline

import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TransitionType
import kotlin.math.abs
import kotlin.math.hypot

data class ShotBoundaryVisualProfile(
    val subjectCenterX: Float?,
    val subjectCenterY: Float?,
    val subjectAreaFraction: Float?,
    val meanLuma: Float
)

data class WhipPanAxis(
    val dirX: Float,
    val dirY: Float
)

data class QualifiedTransition(
    val effectiveType: TransitionType,
    val overlapMs: Long,
    val whipPanAxis: WhipPanAxis = WhipPanAxis(0f, 0f),
    val fallbackReason: String? = null
)

/**
 * Qualifies inter-shot transitions (`CROSS_DISSOLVE`, `WHIP_PAN`, `MATCH_CUT`, `FADE_BLACK`, `CUT`)
 * and deterministically falls back to hard [TransitionType.CUT] whenever temporal reserves or
 * visual/kinematic compatibility criteria are not met.
 */
object TransitionQualifier {

    const val MIN_OVERLAP_MS: Long = 180L
    const val MIN_UI_DURATION_MS: Long = 200L
    const val MAX_UI_DURATION_MS: Long = 700L
    const val MATCH_CUT_MIN_SIMILARITY: Float = 0.65f

    fun qualifyTransition(
        requestedType: TransitionType,
        renderProfile: RenderProfile,
        outgoingMovement: CameraMovement,
        incomingMovement: CameraMovement,
        outgoingVisual: ShotBoundaryVisualProfile?,
        incomingVisual: ShotBoundaryVisualProfile?,
        maxAllowedOverlapMs: Long,
        requestedDurationMs: Long? = null
    ): QualifiedTransition = when (requestedType) {
        TransitionType.CUT -> QualifiedTransition(TransitionType.CUT, overlapMs = 0L)
        TransitionType.FADE_BLACK -> QualifiedTransition(TransitionType.FADE_BLACK, overlapMs = 0L)
        TransitionType.CROSS_DISSOLVE -> qualifyTimedBridge(
            type = TransitionType.CROSS_DISSOLVE,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 420L else 300L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.FADE_WHITE -> qualifyTimedBridge(
            type = TransitionType.FADE_WHITE,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 340L else 280L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.SLIDE_LEFT -> qualifyTimedBridge(
            type = TransitionType.SLIDE_LEFT,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 380L else 300L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.SLIDE_RIGHT -> qualifyTimedBridge(
            type = TransitionType.SLIDE_RIGHT,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 380L else 300L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.ZOOM_BLUR -> qualifyTimedBridge(
            type = TransitionType.ZOOM_BLUR,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 360L else 280L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.LUMA_WIPE -> qualifyTimedBridge(
            type = TransitionType.LUMA_WIPE,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 440L else 340L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.GLITCH -> qualifyTimedBridge(
            type = TransitionType.GLITCH,
            defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 300L else 240L,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.WHIP_PAN -> qualifyWhipPan(
            outgoingMovement = outgoingMovement,
            incomingMovement = incomingMovement,
            maxAllowedOverlapMs = maxAllowedOverlapMs,
            requestedDurationMs = requestedDurationMs
        )
        TransitionType.MATCH_CUT -> qualifyMatchCut(outgoingVisual, incomingVisual)
    }

    fun qualifyCrossDissolve(
        renderProfile: RenderProfile,
        maxAllowedOverlapMs: Long,
        requestedDurationMs: Long? = null
    ): QualifiedTransition = qualifyTimedBridge(
        type = TransitionType.CROSS_DISSOLVE,
        defaultDurationMs = if (renderProfile == RenderProfile.CINEMATIC) 420L else 300L,
        maxAllowedOverlapMs = maxAllowedOverlapMs,
        requestedDurationMs = requestedDurationMs
    )

    private fun qualifyTimedBridge(
        type: TransitionType,
        defaultDurationMs: Long,
        maxAllowedOverlapMs: Long,
        requestedDurationMs: Long?
    ): QualifiedTransition {
        val target = requestedDurationMs?.coerceIn(MIN_UI_DURATION_MS, MAX_UI_DURATION_MS)
            ?: defaultDurationMs
        val overlap = target.coerceAtMost(maxAllowedOverlapMs)
        return if (overlap < MIN_OVERLAP_MS) {
            QualifiedTransition(
                effectiveType = TransitionType.CUT,
                overlapMs = 0L,
                fallbackReason = "Réserve temporelle insuffisante pour ${type.labelFr} ($maxAllowedOverlapMs ms)"
            )
        } else {
            QualifiedTransition(effectiveType = type, overlapMs = overlap)
        }
    }

    fun qualifyWhipPan(
        outgoingMovement: CameraMovement,
        incomingMovement: CameraMovement,
        maxAllowedOverlapMs: Long,
        requestedDurationMs: Long? = null
    ): QualifiedTransition {
        val outVec = movementVector(outgoingMovement)
        val inVec = movementVector(incomingMovement)
        if (outVec == null && inVec == null) {
            return QualifiedTransition(
                effectiveType = TransitionType.CUT,
                overlapMs = 0L,
                fallbackReason = "Whip Pan ignoré : les deux plans sont statiques"
            )
        }
        if (outVec != null && inVec != null) {
            val dot = outVec.dirX * inVec.dirX + outVec.dirY * inVec.dirY
            if (dot < 0.25f) {
                return QualifiedTransition(
                    effectiveType = TransitionType.CUT,
                    overlapMs = 0L,
                    fallbackReason = "Whip Pan incompatible entre ${outgoingMovement.id} et ${incomingMovement.id}"
                )
            }
        }

        val chosen = outVec ?: inVec!!
        val preferred = requestedDurationMs?.coerceIn(MIN_UI_DURATION_MS, MAX_UI_DURATION_MS) ?: 240L
        val overlap = preferred.coerceAtMost(maxAllowedOverlapMs)
        return if (overlap < MIN_OVERLAP_MS) {
            QualifiedTransition(
                effectiveType = TransitionType.CUT,
                overlapMs = 0L,
                fallbackReason = "Réserve temporelle insuffisante pour Whip Pan"
            )
        } else {
            QualifiedTransition(
                effectiveType = TransitionType.WHIP_PAN,
                overlapMs = overlap,
                whipPanAxis = chosen
            )
        }
    }

    fun qualifyMatchCut(
        outgoingVisual: ShotBoundaryVisualProfile?,
        incomingVisual: ShotBoundaryVisualProfile?
    ): QualifiedTransition {
        if (outgoingVisual == null || incomingVisual == null) {
            return QualifiedTransition(
                effectiveType = TransitionType.CUT,
                overlapMs = 0L,
                fallbackReason = "Match Cut ignoré : profils visuels indisponibles -> fallback CUT"
            )
        }

        val ox = outgoingVisual.subjectCenterX
        val oy = outgoingVisual.subjectCenterY
        val ix = incomingVisual.subjectCenterX
        val iy = incomingVisual.subjectCenterY

        if (ox == null || oy == null || ix == null || iy == null) {
            return QualifiedTransition(
                effectiveType = TransitionType.CUT,
                overlapMs = 0L,
                fallbackReason = "Match Cut ignoré : sujet absent aux bornes -> fallback CUT"
            )
        }

        val centerDist = hypot(ox - ix, oy - iy)
        val posScore = (1f - (centerDist / 0.55f)).coerceIn(0f, 1f)

        val oa = outgoingVisual.subjectAreaFraction ?: 0.2f
        val ia = incomingVisual.subjectAreaFraction ?: 0.2f
        val maxArea = maxOf(oa, ia, 0.01f)
        val areaScore = (1f - abs(oa - ia) / maxArea).coerceIn(0f, 1f)

        val lumaScore = (1f - abs(outgoingVisual.meanLuma - incomingVisual.meanLuma) / 255f).coerceIn(0f, 1f)
        val totalSimilarity = posScore * 0.50f + areaScore * 0.25f + lumaScore * 0.25f

        return if (totalSimilarity >= MATCH_CUT_MIN_SIMILARITY) {
            QualifiedTransition(effectiveType = TransitionType.MATCH_CUT, overlapMs = 0L)
        } else {
            QualifiedTransition(
                effectiveType = TransitionType.CUT,
                overlapMs = 0L,
                fallbackReason = "Similarité Match Cut insuffisante (${(totalSimilarity * 100).toInt()}%) -> fallback CUT"
            )
        }
    }

    private fun movementVector(movement: CameraMovement): WhipPanAxis? = when (movement) {
        CameraMovement.PAN_LEFT, CameraMovement.ORBIT -> WhipPanAxis(-1f, 0f)
        CameraMovement.PAN_RIGHT, CameraMovement.TRACKING, CameraMovement.REVEAL -> WhipPanAxis(1f, 0f)
        CameraMovement.TILT_UP -> WhipPanAxis(0f, -1f)
        CameraMovement.TILT_DOWN -> WhipPanAxis(0f, 1f)
        CameraMovement.STATIC, CameraMovement.PUSH_IN, CameraMovement.PULL_OUT -> null
    }
}
