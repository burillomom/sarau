package app.sarau.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import app.sarau.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class VisualizerStyle(val labelRes: Int) {
    AURORA(R.string.vis_aurora),
    BARS(R.string.vis_bars),
    VINYL(R.string.vis_vinyl),
    CLEAN(R.string.vis_clean);

    fun next(): VisualizerStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

@Composable
fun AudioVisualizerCanvas(
    bands: FloatArray,
    isPlaying: Boolean,
    isLocalAudio: Boolean,
    style: VisualizerStyle,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    if (style == VisualizerStyle.CLEAN) return

    var phase by remember { mutableFloatStateOf(0f) }
    val displayBands = remember { FloatArray(28) }

    LaunchedEffect(isPlaying, style) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase += dt * if (isPlaying) 2.1f else 0.55f
                }
                lastNanos = nanos
            }
        }
    }

    Canvas(modifier = modifier) {
        val count = displayBands.size
        val hasLive = isPlaying && isLocalAudio && bands.isNotEmpty()
        var energy = 0f
        for (i in 0 until count) {
            val target = when {
                hasLive -> bands[i % bands.size].coerceIn(0f, 1f)
                isPlaying -> {
                    val wave = 0.28f +
                        0.22f * sin(phase * 1.4f + i * 0.42f) +
                        0.15f * cos(phase * 0.9f - i * 0.28f)
                    wave.coerceIn(0.08f, 0.85f)
                }
                else -> 0.07f + 0.035f * sin(phase * 1.1f + i * 0.35f)
            }
            displayBands[i] = displayBands[i] + (target - displayBands[i]) * 0.24f
            energy += displayBands[i]
        }
        energy /= count

        when (style) {
            VisualizerStyle.AURORA -> {
                val layers = 4
                val steps = 40
                for (l in 0 until layers) {
                    val amp = (24f + l * 14f) * (0.45f + energy * 1.65f)
                    val baseY = size.height * (0.60f + l * 0.07f)
                    val path = Path().apply {
                        moveTo(0f, size.height)
                        for (s in 0..steps) {
                            val t = s.toFloat() / steps
                            val x = t * size.width
                            val bIdx = (t * (count - 1)).toInt().coerceIn(0, count - 1)
                            val boost = displayBands[bIdx] * size.height * 0.14f
                            val y = baseY +
                                sin(t * PI * 3.0 + phase * (1.0 + l * 0.25) + l * 1.4).toFloat() * amp +
                                cos(t * PI * 2.0 - phase * 0.75 + l).toFloat() * (amp * 0.4f) -
                                boost
                            lineTo(x, y)
                        }
                        lineTo(size.width, size.height)
                        close()
                    }
                    val topCol = if (l % 2 == 0) secondaryColor else primaryColor
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            colors = listOf(topCol.copy(alpha = 0.24f - l * 0.04f), Color.Transparent),
                            startY = (baseY - amp - 80f).coerceAtLeast(0f),
                            endY = size.height,
                        ),
                    )
                }
            }

            VisualizerStyle.BARS -> {
                val totalW = size.width * 0.86f
                val gap = totalW * 0.012f
                val barW = ((totalW - gap * (count - 1)) / count).coerceAtLeast(4f)
                val startX = (size.width - (barW * count + gap * (count - 1))) / 2f
                val baseY = size.height * 0.90f
                val maxH = size.height * 0.36f
                val radius = CornerRadius(barW / 2f, barW / 2f)

                for (i in 0 until count) {
                    val v = displayBands[i]
                    val h = (v * maxH).coerceAtLeast(6f)
                    val x = startX + i * (barW + gap)
                    val y = baseY - h
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                secondaryColor.copy(alpha = 0.34f + v * 0.56f),
                                primaryColor.copy(alpha = 0.20f + v * 0.45f),
                            ),
                            startY = y,
                            endY = baseY,
                        ),
                        topLeft = Offset(x, y),
                        size = Size(barW, h),
                        cornerRadius = radius,
                    )
                }
            }

            VisualizerStyle.VINYL -> {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val minDim = min(size.width, size.height)
                val baseR = minDim * 0.34f

                for (ring in 0..2) {
                    val r = baseR + ring * (minDim * 0.042f) + energy * (minDim * 0.055f)
                    drawCircle(
                        color = (if (ring == 0) secondaryColor else primaryColor).copy(
                            alpha = (0.34f - ring * 0.08f + energy * 0.16f).coerceIn(0.08f, 0.55f),
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (ring == 0) 3.5f else 1.8f),
                    )
                }

                val rays = 44
                for (i in 0 until rays) {
                    val angle = (i.toFloat() / rays) * (PI * 2.0) + phase * 0.16
                    val b = displayBands[i % count]
                    val inner = baseR + minDim * 0.015f
                    val outer = inner + 10f + b * (minDim * 0.12f)
                    drawLine(
                        color = (if (i % 2 == 0) secondaryColor else primaryColor).copy(
                            alpha = 0.20f + b * 0.55f,
                        ),
                        start = Offset(
                            cx + (cos(angle) * inner).toFloat(),
                            cy + (sin(angle) * inner).toFloat(),
                        ),
                        end = Offset(
                            cx + (cos(angle) * outer).toFloat(),
                            cy + (sin(angle) * outer).toFloat(),
                        ),
                        strokeWidth = 3f,
                        cap = StrokeCap.Round,
                    )
                }
            }

            VisualizerStyle.CLEAN -> Unit
        }
    }
}
