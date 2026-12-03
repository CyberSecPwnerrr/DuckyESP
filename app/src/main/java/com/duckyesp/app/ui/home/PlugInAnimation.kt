package com.duckyesp.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.duckyesp.app.R
import com.duckyesp.app.data.prefs.TargetDevice
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

object PlugInTiming {
    const val DURATION_MS = 3000
}

private fun segment(value: Float, from: Float, to: Float): Float =
    ((value - from) / (to - from)).coerceIn(0f, 1f)

private fun easeInOut(t: Float): Float = t * t * (3f - 2f * t)

@Composable
fun PlugInOverlay(scriptName: String, target: TargetDevice = TargetDevice.COMPUTER, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(PlugInTiming.DURATION_MS, easing = LinearEasing))
    }
    val p = progress.value
    val fade = 1f - easeInOut(segment(p, 0.78f, 1f))
    val labelAlpha = easeInOut(segment(p, 0.05f, 0.25f)) * fade
    val label = if (p < 0.62f) "Getting ready to plug in" else "Connected. Starting…"

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade }
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PlugInScene(progress = p, target = target)
            Spacer(Modifier.height(24.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.graphicsLayer { alpha = labelAlpha }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                scriptName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { alpha = labelAlpha }
            )
        }
    }
}

@Composable
fun PlugInScene(progress: Float, target: TargetDevice = TargetDevice.COMPUTER, modifier: Modifier = Modifier) {
    val sceneWidth: Dp = 300.dp
    val sceneHeight: Dp = 150.dp
    val duckSize: Dp = 92.dp
    val plugLength: Dp = 34.dp
    val monitorWidth: Dp = 104.dp
    val portInset: Dp = 6.dp
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val density = LocalDensity.current

    val approach = easeInOut(segment(progress, 0.08f, 0.58f))
    val insert = easeInOut(segment(progress, 0.6f, 0.74f))
    val glow = easeInOut(segment(progress, 0.72f, 0.82f))
    val bob = sin(approach * 6f * PI.toFloat()) * (1f - insert) * 3f

    val sceneW = with(density) { sceneWidth.toPx() }
    val duckPx = with(density) { duckSize.toPx() }
    val plugPx = with(density) { plugLength.toPx() }
    val monitorPx = with(density) { monitorWidth.toPx() }
    val insertPx = with(density) { (plugLength - portInset).toPx() }
    val gapPx = with(density) { 22.dp.toPx() }
    val portX = sceneW - monitorPx
    val duckEndX = portX - gapPx - plugPx - duckPx
    val duckX = duckEndX * approach + insertPx * insert
    val bobPx = with(density) { bob.dp.toPx() }

    Box(modifier = modifier.size(sceneWidth, sceneHeight)) {
        Canvas(modifier = Modifier.size(sceneWidth, sceneHeight)) {
            val screenH = size.height * 0.62f
            val screenTop = (size.height - screenH) / 2f - 6.dp.toPx()
            val portY = screenTop + screenH / 2f
            if (target == TargetDevice.PHONE) {
                val phoneH = 64.dp.toPx()
                val phoneTop = portY - phoneH / 2f
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(portX, phoneTop),
                    size = Size(monitorPx, phoneH),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.12f + 0.35f * glow),
                    topLeft = Offset(portX + 8.dp.toPx(), phoneTop + 6.dp.toPx()),
                    size = Size(monitorPx - 24.dp.toPx(), phoneH - 12.dp.toPx()),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
                drawCircle(
                    color = outline,
                    radius = 2.5.dp.toPx(),
                    center = Offset(portX + monitorPx - 8.dp.toPx(), portY)
                )
            } else {
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(portX, screenTop),
                    size = Size(monitorPx, screenH),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.12f + 0.35f * glow),
                    topLeft = Offset(portX + 6.dp.toPx(), screenTop + 6.dp.toPx()),
                    size = Size(monitorPx - 12.dp.toPx(), screenH - 12.dp.toPx()),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(portX + monitorPx * 0.35f, screenTop + screenH),
                    size = Size(monitorPx * 0.3f, 12.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(portX + monitorPx * 0.2f, screenTop + screenH + 12.dp.toPx()),
                    size = Size(monitorPx * 0.6f, 5.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }
            drawRoundRect(
                color = ink,
                topLeft = Offset(portX - 4.dp.toPx(), portY - 9.dp.toPx()),
                size = Size(8.dp.toPx(), 18.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
            val plugTipX = duckX + duckPx + plugPx
            val plugY = portY
            drawLine(
                color = outline,
                start = Offset(duckX + duckPx - 6.dp.toPx(), plugY + 2.dp.toPx()),
                end = Offset(duckX + duckPx + 6.dp.toPx(), plugY),
                strokeWidth = 5.dp.toPx()
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(duckX + duckPx + 4.dp.toPx(), plugY - 9.dp.toPx() + bobPx),
                size = Size(plugPx - 4.dp.toPx(), 18.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            drawRoundRect(
                color = ink.copy(alpha = 0.7f),
                topLeft = Offset(plugTipX - 12.dp.toPx(), plugY - 5.dp.toPx() + bobPx),
                size = Size(12.dp.toPx(), 4.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
            drawRoundRect(
                color = ink.copy(alpha = 0.7f),
                topLeft = Offset(plugTipX - 12.dp.toPx(), plugY + 1.dp.toPx() + bobPx),
                size = Size(12.dp.toPx(), 4.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }
        Image(
            painter = painterResource(R.drawable.duck_mark),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ink),
            modifier = Modifier
                .size(duckSize)
                .align(Alignment.CenterStart)
                .offset { IntOffset(duckX.roundToInt(), (bobPx - 6.dp.toPx()).roundToInt()) }
        )
    }
}
