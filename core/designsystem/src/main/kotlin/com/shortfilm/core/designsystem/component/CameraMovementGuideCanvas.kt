package com.shortfilm.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaSurfaceVariant
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Superposition dédiée aux repères de cadrage (tiers, centre, horizon, lignes de fuite, macro),
 * indépendante de toute animation de mouvement afin de pouvoir s'afficher par-dessus une vidéo réelle.
 */
@Composable
fun FramingGuideOverlayCanvas(
    framingGuide: FramingGuide,
    modifier: Modifier = Modifier,
    lineColor: Color = Color.White.copy(alpha = 0.22f)
) {
    Canvas(modifier = modifier) {
        drawFramingOverlay(framingGuide, lineColor)
    }
}

/**
 * Guide vectoriel synthétique animé servant uniquement de repli visuel lorsque la ressource vidéo
 * réelle du mouvement (`guides/movements/{id}.mp4`) n'est pas encore intégrée dans les assets.
 */
@Composable
fun CameraMovementGuideCanvas(
    movement: CameraMovement,
    framingGuide: FramingGuide,
    modifier: Modifier = Modifier,
    accentColor: Color = CinemaGold,
    showLabelOverlay: Boolean = true,
    showFramingOverlay: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "camera_movement_guide")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "movement_progress"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "steady_pulse"
    )

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF0E131C))
            .border(1.dp, CinemaSurfaceVariant, shape)
    ) {
        if (showFramingOverlay) {
            FramingGuideOverlayCanvas(
                framingGuide = framingGuide,
                modifier = Modifier.fillMaxSize()
            )
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawMovementAnimation(movement, progress, pulse, accentColor)
        }

        if (showLabelOverlay) {
            Text(
                text = movement.labelFr,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color(0xAA0A0C10), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

private fun DrawScope.drawFramingOverlay(guide: FramingGuide, gridColor: Color) {
    val dashed = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
    when (guide) {
        FramingGuide.RULE_OF_THIRDS -> {
            val w3 = size.width / 3f
            val h3 = size.height / 3f
            drawLine(gridColor, Offset(w3, 0f), Offset(w3, size.height), strokeWidth = 1.2f)
            drawLine(gridColor, Offset(w3 * 2f, 0f), Offset(w3 * 2f, size.height), strokeWidth = 1.2f)
            drawLine(gridColor, Offset(0f, h3), Offset(size.width, h3), strokeWidth = 1.2f)
            drawLine(gridColor, Offset(0f, h3 * 2f), Offset(size.width, h3 * 2f), strokeWidth = 1.2f)
        }
        FramingGuide.CENTER_SUBJECT -> {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                color = gridColor,
                radius = size.minDimension * 0.24f,
                center = center,
                style = Stroke(width = 1.5f, pathEffect = dashed)
            )
        }
        FramingGuide.HORIZON_LEVEL -> {
            val y = size.height * 0.42f
            drawLine(
                color = CinemaTeal.copy(alpha = 0.35f),
                start = Offset(size.width * 0.08f, y),
                end = Offset(size.width * 0.92f, y),
                strokeWidth = 2f,
                pathEffect = dashed
            )
        }
        FramingGuide.CLOSE_DETAIL -> {
            val marginX = size.width * 0.22f
            val marginY = size.height * 0.20f
            drawRoundRect(
                color = gridColor,
                topLeft = Offset(marginX, marginY),
                size = Size(size.width - 2 * marginX, size.height - 2 * marginY),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 1.8f, pathEffect = dashed)
            )
        }
        FramingGuide.LEADING_LINES -> {
            val vanish = Offset(size.width * 0.5f, size.height * 0.38f)
            drawLine(gridColor, Offset(0f, size.height), vanish, strokeWidth = 1.4f, pathEffect = dashed)
            drawLine(gridColor, Offset(size.width, size.height), vanish, strokeWidth = 1.4f, pathEffect = dashed)
        }
    }
}

private fun DrawScope.drawMovementAnimation(
    movement: CameraMovement,
    progress: Float,
    pulse: Float,
    accent: Color
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val frameW = size.width * 0.36f
    val frameH = size.height * 0.42f

    when (movement) {
        CameraMovement.STATIC -> {
            drawViewfinderRect(Offset(cx, cy), frameW, frameH, accent)
            drawCircle(accent, radius = 6f * pulse, center = Offset(cx, cy))
        }
        CameraMovement.PAN_RIGHT -> {
            val x = size.width * (0.28f + 0.44f * progress)
            drawViewfinderRect(Offset(x, cy), frameW, frameH, accent)
            drawDirectionalArrow(Offset(size.width * 0.22f, cy), Offset(size.width * 0.78f, cy), accent)
        }
        CameraMovement.PAN_LEFT -> {
            val x = size.width * (0.72f - 0.44f * progress)
            drawViewfinderRect(Offset(x, cy), frameW, frameH, accent)
            drawDirectionalArrow(Offset(size.width * 0.78f, cy), Offset(size.width * 0.22f, cy), accent)
        }
        CameraMovement.TILT_UP -> {
            val y = size.height * (0.70f - 0.40f * progress)
            drawViewfinderRect(Offset(cx, y), frameW, frameH * 0.85f, accent)
            drawDirectionalArrow(Offset(cx, size.height * 0.78f), Offset(cx, size.height * 0.22f), accent)
        }
        CameraMovement.TILT_DOWN -> {
            val y = size.height * (0.30f + 0.40f * progress)
            drawViewfinderRect(Offset(cx, y), frameW, frameH * 0.85f, accent)
            drawDirectionalArrow(Offset(cx, size.height * 0.22f), Offset(cx, size.height * 0.78f), accent)
        }
        CameraMovement.TRACKING -> {
            val x = size.width * (0.25f + 0.50f * progress)
            drawViewfinderRect(Offset(x, cy), frameW, frameH, accent)
            drawCircle(CinemaTeal, radius = 9f, center = Offset(x, cy))
            drawDirectionalArrow(
                Offset(size.width * 0.20f, size.height * 0.80f),
                Offset(size.width * 0.80f, size.height * 0.80f),
                CinemaTeal
            )
        }
        CameraMovement.PUSH_IN -> {
            val scale = 0.65f + 0.55f * progress
            drawViewfinderRect(Offset(cx, cy), frameW * scale, frameH * scale, accent)
            drawCircle(CinemaTeal, radius = 6f + 6f * progress, center = Offset(cx, cy))
        }
        CameraMovement.PULL_OUT -> {
            val scale = 1.20f - 0.55f * progress
            drawViewfinderRect(Offset(cx, cy), frameW * scale, frameH * scale, accent)
            drawCircle(CinemaTeal, radius = 12f - 6f * progress, center = Offset(cx, cy))
        }
        CameraMovement.REVEAL -> {
            drawCircle(CinemaTeal, radius = 12f, center = Offset(cx, cy))
            drawViewfinderRect(Offset(cx, cy), frameW * 1.1f, frameH * 1.1f, accent)
            val maskWidth = size.width * 0.48f * (1f - progress)
            if (maskWidth > 2f) {
                drawRoundRect(
                    color = Color(0xCC252D3F),
                    topLeft = Offset(size.width * 0.18f, size.height * 0.16f),
                    size = Size(maskWidth, size.height * 0.68f),
                    cornerRadius = CornerRadius(8f, 8f)
                )
            }
        }
        CameraMovement.ORBIT -> {
            val angle = (-PI * 0.75 + PI * 0.9 * progress).toFloat()
            val radius = size.minDimension * 0.28f
            val camPos = Offset(cx + cos(angle) * radius, cy + sin(angle) * radius * 0.65f)
            drawCircle(
                color = accent.copy(alpha = 0.3f),
                radius = radius * 0.85f,
                center = Offset(cx, cy),
                style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            )
            drawCircle(CinemaTeal, radius = 9f, center = Offset(cx, cy))
            drawCircle(accent, radius = 7f, center = camPos)
            drawLine(accent.copy(alpha = 0.6f), camPos, Offset(cx, cy), strokeWidth = 2f)
        }
    }
}

private fun DrawScope.drawViewfinderRect(
    center: Offset,
    width: Float,
    height: Float,
    color: Color
) {
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - width / 2f, center.y - height / 2f),
        size = Size(width, height),
        cornerRadius = CornerRadius(10f, 10f),
        style = Stroke(width = 2.6f)
    )
}

private fun DrawScope.drawDirectionalArrow(
    start: Offset,
    end: Offset,
    color: Color
) {
    drawLine(
        color = color.copy(alpha = 0.75f),
        start = start,
        end = end,
        strokeWidth = 3f,
        cap = StrokeCap.Round
    )
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    val head = 12f
    val path = Path().apply {
        moveTo(end.x, end.y)
        lineTo(end.x - ux * head - uy * head * 0.6f, end.y - uy * head + ux * head * 0.6f)
        lineTo(end.x - ux * head + uy * head * 0.6f, end.y - uy * head - ux * head * 0.6f)
        close()
    }
    drawPath(path, color = color)
}
