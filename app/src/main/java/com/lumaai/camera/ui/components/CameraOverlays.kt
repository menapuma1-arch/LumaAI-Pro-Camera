package com.lumaai.camera.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.lumaai.camera.data.DetectedFaceBox
import com.lumaai.camera.data.GridType
import com.lumaai.camera.ui.theme.LumaColors
import kotlin.math.abs

@Composable
fun CompositionGridOverlay(
    gridType: GridType,
    modifier: Modifier = Modifier
) {
    if (gridType == GridType.NONE) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val color = Color.White.copy(alpha = 0.28f)
        val stroke = 1.dp.toPx()

        when (gridType) {
            GridType.RULE_OF_THIRDS -> {
                for (i in 1..2) {
                    drawLine(color, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), stroke)
                    drawLine(color, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), stroke)
                }
            }
            GridType.GRID_4X4 -> {
                for (i in 1..3) {
                    drawLine(color, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), stroke)
                    drawLine(color, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), stroke)
                }
            }
            GridType.GOLDEN_RATIO -> {
                val phi = 0.382f
                val inv = 1f - phi
                drawLine(color, Offset(w * phi, 0f), Offset(w * phi, h), stroke)
                drawLine(color, Offset(w * inv, 0f), Offset(w * inv, h), stroke)
                drawLine(color, Offset(0f, h * phi), Offset(w, h * phi), stroke)
                drawLine(color, Offset(0f, h * inv), Offset(w, h * inv), stroke)
            }
            GridType.CROSSHAIR -> {
                val cx = w / 2f
                val cy = h / 2f
                val len = 24.dp.toPx()
                drawLine(LumaColors.GoldAccent.copy(alpha = 0.6f), Offset(cx - len, cy), Offset(cx + len, cy), 1.5.dp.toPx())
                drawLine(LumaColors.GoldAccent.copy(alpha = 0.6f), Offset(cx, cy - len), Offset(cx, cy + len), 1.5.dp.toPx())
            }
            GridType.NONE -> Unit
        }
    }
}

@Composable
fun HorizonLevelerOverlay(
    rollAngleDeg: Float,
    modifier: Modifier = Modifier
) {
    val isLevel = abs(rollAngleDeg) < 1.8f
    val color = if (isLevel) LumaColors.AiEmerald else Color.White.copy(alpha = 0.55f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val halfSpan = 72.dp.toPx()
        val gap = 16.dp.toPx()
        val tickStroke = if (isLevel) 2.2.dp.toPx() else 1.4.dp.toPx()

        // Fixed reference side ticks
        drawLine(Color.White.copy(alpha = 0.25f), Offset(cx - halfSpan - 18.dp.toPx(), cy), Offset(cx - halfSpan - 4.dp.toPx(), cy), 1.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.25f), Offset(cx + halfSpan + 4.dp.toPx(), cy), Offset(cx + halfSpan + 18.dp.toPx(), cy), 1.dp.toPx())

        // Rotating horizon line
        rotate(degrees = -rollAngleDeg, pivot = Offset(cx, cy)) {
            drawLine(color, Offset(cx - halfSpan, cy), Offset(cx - gap, cy), tickStroke, cap = StrokeCap.Round)
            drawLine(color, Offset(cx + gap, cy), Offset(cx + halfSpan, cy), tickStroke, cap = StrokeCap.Round)
            if (isLevel) {
                drawCircle(color, radius = 3.5.dp.toPx(), center = Offset(cx, cy))
            } else {
                drawCircle(color, radius = 3.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.2.dp.toPx()))
            }
        }
    }
}

@Composable
fun LiveFaceBoxesOverlay(
    faces: List<DetectedFaceBox>,
    modifier: Modifier = Modifier
) {
    if (faces.isEmpty()) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()

        for (face in faces) {
            val l = face.normalizedLeft * w
            val t = face.normalizedTop * h
            val r = face.normalizedRight * w
            val b = face.normalizedBottom * h
            val boxW = (r - l).coerceAtLeast(18f)
            val boxH = (b - t).coerceAtLeast(18f)
            val corner = (minOf(boxW, boxH) * 0.22f).coerceIn(10f, 34f)
            val smiling = (face.smilingProbability ?: 0f) > 0.65f
            val color = if (smiling) LumaColors.AiEmerald else LumaColors.GoldAccent

            // Draw 4 crisp Pro camera reticle corners
            drawLine(color, Offset(l, t), Offset(l + corner, t), stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(l, t), Offset(l, t + corner), stroke, cap = StrokeCap.Round)

            drawLine(color, Offset(r, t), Offset(r - corner, t), stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(r, t), Offset(r, t + corner), stroke, cap = StrokeCap.Round)

            drawLine(color, Offset(l, b), Offset(l + corner, b), stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(l, b), Offset(l, b - corner), stroke, cap = StrokeCap.Round)

            drawLine(color, Offset(r, b), Offset(r - corner, b), stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(r, b), Offset(r, b - corner), stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun LiveHistogramMini(
    histogram: FloatArray,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(86.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x990A0D14))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (histogram.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            val step = w / (histogram.size - 1).coerceAtLeast(1)

            val path = Path().apply {
                moveTo(0f, h)
                histogram.forEachIndexed { idx, value ->
                    val x = idx * step
                    val y = h - (value.coerceIn(0f, 1f) * h)
                    lineTo(x, y)
                }
                lineTo(w, h)
                close()
            }

            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(LumaColors.CyanAccent.copy(alpha = 0.72f), LumaColors.GoldAccent.copy(alpha = 0.16f))
                )
            )
            // Subtle baseline guides
            drawRect(
                color = Color.White.copy(alpha = 0.10f),
                topLeft = Offset(0f, 0f),
                size = Size(w, h),
                style = Stroke(0.5.dp.toPx())
            )
        }
    }
}

@Composable
fun FocusReticleOverlay(
    focusPoint: Offset?,
    modifier: Modifier = Modifier
) {
    focusPoint ?: return
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 180),
        label = "focusScale"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val half = 30.dp.toPx() * scale
        val c = focusPoint
        val color = LumaColors.GoldAccent
        drawRect(
            color = color,
            topLeft = Offset(c.x - half, c.y - half),
            size = Size(half * 2, half * 2),
            style = Stroke(1.8.dp.toPx())
        )
        drawCircle(color, radius = 3.dp.toPx(), center = c)
        // Small side ticks like Leica AF reticle
        drawLine(color, Offset(c.x - half - 6.dp.toPx(), c.y), Offset(c.x - half + 4.dp.toPx(), c.y), 1.5.dp.toPx())
        drawLine(color, Offset(c.x + half - 4.dp.toPx(), c.y), Offset(c.x + half + 6.dp.toPx(), c.y), 1.5.dp.toPx())
    }
}
