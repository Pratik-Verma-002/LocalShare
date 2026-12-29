package app.cwp.localshare.core.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun LocalShareLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val grad = Brush.linearGradient(
            colors = listOf(
                LocalShareColors.ElectricBlue,
                LocalShareColors.Cyan,
                LocalShareColors.Violet
            ),
            start = Offset.Zero,
            end = Offset(w, h)
        )
        drawRoundRect(
            brush = grad,
            cornerRadius = CornerRadius(w * 0.28f, h * 0.28f),
            size = Size(w, h)
        )
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
        drawArc(
            color = Color.White,
            startAngle = -140f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(w * 0.18f, h * 0.18f),
            size = Size(w * 0.64f, h * 0.64f),
            style = stroke
        )
        drawArc(
            color = Color.White.copy(alpha = 0.85f),
            startAngle = 40f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(w * 0.28f, h * 0.28f),
            size = Size(w * 0.44f, h * 0.44f),
            style = stroke
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.09f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
    }
}

/**
 * Animated two-device wireless file transfer illustration for the main dashboard.
 */
@Composable
fun TwoDeviceTransferIllustration(
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "transferAnim")
    val packetProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 1100 else 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "packetFlow"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
        label = "devicePulse"
    )

    val primary = MaterialTheme.colorScheme.primary
    val cyan = LocalShareColors.Cyan
    val violet = LocalShareColors.Violet

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        val w = size.width
        val h = size.height
        val phoneW = 38.dp.toPx()
        val phoneH = 66.dp.toPx()
        val leftX = w * 0.14f
        val rightX = w * 0.86f - phoneW
        val topY = (h - phoneH) / 2f

        // Left device glow
        drawCircle(
            color = primary.copy(alpha = 0.12f * pulse),
            radius = 36.dp.toPx(),
            center = Offset(leftX + phoneW / 2f, h / 2f)
        )
        // Right device glow
        drawCircle(
            color = cyan.copy(alpha = 0.12f * pulse),
            radius = 36.dp.toPx(),
            center = Offset(rightX + phoneW / 2f, h / 2f)
        )

        // Left device
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(primary, violet)),
            topLeft = Offset(leftX, topY),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.18f),
            topLeft = Offset(leftX + 4.dp.toPx(), topY + 6.dp.toPx()),
            size = Size(phoneW - 8.dp.toPx(), phoneH - 12.dp.toPx()),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )

        // Right device
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(cyan, primary)),
            topLeft = Offset(rightX, topY),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.18f),
            topLeft = Offset(rightX + 4.dp.toPx(), topY + 6.dp.toPx()),
            size = Size(phoneW - 8.dp.toPx(), phoneH - 12.dp.toPx()),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )

        // Transfer path & 3 flowing packets
        val startX = leftX + phoneW + 10.dp.toPx()
        val endX = rightX - 10.dp.toPx()
        val midY = h / 2f
        drawLine(
            brush = Brush.horizontalGradient(listOf(primary.copy(alpha = 0.35f), cyan.copy(alpha = 0.55f))),
            start = Offset(startX, midY),
            end = Offset(endX, midY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )

        for (i in 0 until 3) {
            val t = (packetProgress + i / 3f) % 1f
            val x = startX + (endX - startX) * t
            val yOffset = kotlin.math.sin(t * Math.PI).toFloat() * (-10.dp.toPx())
            drawCircle(
                color = if (i % 2 == 0) cyan else violet,
                radius = 5.dp.toPx(),
                center = Offset(x, midY + yOffset)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.8f),
                radius = 2.2.dp.toPx(),
                center = Offset(x, midY + yOffset)
            )
        }
    }
}

@Composable
fun PulsingRadarView(
    isActive: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 150.dp
) {
    val transition = rememberInfiniteTransition(label = "radar")
    val r1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "r1"
    )
    val r2 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, delayMillis = 900, easing = LinearEasing)),
        label = "r2"
    )
    val primary = MaterialTheme.colorScheme.primary
    val cyan = LocalShareColors.Cyan

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = this.size.minDimension / 2f
            if (isActive) {
                drawCircle(
                    color = primary.copy(alpha = (1f - r1) * 0.35f),
                    radius = maxR * r1
                )
                drawCircle(
                    color = cyan.copy(alpha = (1f - r2) * 0.30f),
                    radius = maxR * r2
                )
            }
            drawCircle(
                color = primary.copy(alpha = 0.14f),
                radius = maxR * 0.32f
            )
        }
        Icon(
            imageVector = Icons.Rounded.WifiTethering,
            contentDescription = "Discovery Radar",
            tint = if (isActive) cyan else primary,
            modifier = Modifier.size(size * 0.28f)
        )
    }
}
