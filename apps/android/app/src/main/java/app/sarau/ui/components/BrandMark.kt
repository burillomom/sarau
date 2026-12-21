package app.sarau.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal const val SARAU_WORDMARK_WIDTH = 326.97f
internal const val SARAU_WORDMARK_HEIGHT = 64.0f
internal const val SARAU_WORDMARK_BODY_PATH =
    "M 30.36 64.00 Q 16.51 64.00 8.56 58.15 Q 0.62 52.31 0.00 41.85 L 18.15 41.85 Q 18.97 45.95 22.10 47.90 Q 25.23 49.85 31.18 49.85 Q 40.41 49.85 40.41 45.03 Q 40.41 43.08 39.03 41.90 Q 37.64 40.72 34.46 40.10 L 20.72 37.44 Q 1.85 33.74 1.85 19.79 Q 1.85 10.77 9.13 5.38 Q 16.41 0.00 29.23 0.00 Q 42.05 0.00 49.44 5.54 Q 56.82 11.08 57.44 21.13 L 39.28 21.13 Q 38.26 17.13 35.64 15.33 Q 33.03 13.54 28.00 13.54 Q 23.90 13.54 21.69 14.67 Q 19.49 15.79 19.49 18.05 Q 19.49 19.69 20.82 20.82 Q 22.15 21.95 24.82 22.46 L 38.97 25.23 Q 48.82 27.18 53.44 31.59 Q 58.05 36.00 58.05 43.49 Q 58.05 53.13 50.92 58.56 Q 43.79 64.00 30.36 64.00 Z M 83.18 63.90 Q 72.10 63.90 65.90 58.62 Q 59.69 53.33 59.69 44.51 Q 59.69 35.38 66.21 30.41 Q 72.72 25.44 84.82 25.44 L 101.33 25.44 L 101.33 23.18 Q 101.33 14.77 90.67 14.77 Q 81.23 14.77 79.18 21.13 L 60.51 21.13 Q 62.67 10.67 70.26 5.33 Q 77.85 0.00 90.56 0.00 Q 104.62 0.00 112.00 6.21 Q 119.38 12.41 119.38 24.31 L 119.38 44.31 L 128.21 44.31 L 128.21 62.77 L 109.33 62.77 L 109.33 52.51 L 105.03 52.51 Q 101.85 58.05 96.62 60.97 Q 91.38 63.90 83.18 63.90 Z M 86.05 49.74 Q 90.56 49.74 94.00 48.21 Q 97.44 46.67 99.38 44.00 Q 101.33 41.33 101.33 38.05 L 101.33 37.74 L 85.64 37.74 Q 77.74 37.74 77.74 43.59 Q 77.74 46.56 79.95 48.15 Q 82.15 49.74 86.05 49.74 Z M 138.05 62.77 L 138.05 19.69 L 128.82 19.69 L 128.82 1.23 L 147.69 1.23 L 147.69 13.54 L 152.00 13.54 Q 154.36 6.87 159.69 3.64 Q 165.03 0.41 171.59 0.41 L 176.82 0.41 L 176.82 16.82 L 170.77 16.82 Q 163.18 16.82 159.85 21.03 Q 156.51 25.23 156.51 32.00 L 156.51 62.77 Z M 201.74 63.90 Q 190.67 63.90 184.46 58.62 Q 178.26 53.33 178.26 44.51 Q 178.26 35.38 184.77 30.41 Q 191.28 25.44 203.38 25.44 L 219.90 25.44 L 219.90 23.18 Q 219.90 14.77 209.23 14.77 Q 199.79 14.77 197.74 21.13 L 179.08 21.13 Q 181.23 10.67 188.82 5.33 Q 196.41 0.00 209.13 0.00 Q 223.18 0.00 230.56 6.21 Q 237.95 12.41 237.95 24.31 L 237.95 44.31 L 246.77 44.31 L 246.77 62.77 L 227.90 62.77 L 227.90 52.51 L 223.59 52.51 Q 220.41 58.05 215.18 60.97 Q 209.95 63.90 201.74 63.90 Z M 204.62 49.74 Q 209.13 49.74 212.56 48.21 Q 216.00 46.67 217.95 44.00 Q 219.90 41.33 219.90 38.05 L 219.90 37.74 L 204.21 37.74 Q 196.31 37.74 196.31 43.59 Q 196.31 46.56 198.51 48.15 Q 200.72 49.74 204.62 49.74 Z M 277.23 63.90 Q 264.00 63.90 257.13 57.08 Q 250.26 50.26 250.26 38.46 L 250.26 1.23 L 269.13 1.23 L 269.13 34.77 Q 269.13 41.03 272.26 44.05 Q 275.38 47.08 281.74 47.08 Q 288.41 47.08 291.90 43.74 Q 295.38 40.41 295.38 34.15 L 295.38 1.23 L 314.26 1.23 L 314.26 40.41 L 304.62 40.41 L 304.62 52.51 L 300.31 52.51 Q 296.51 58.05 291.28 60.97 Q 286.05 63.90 277.23 63.90 Z"
internal const val SARAU_WORDMARK_SQUARE_PATH =
    "M 308.51 44.31 L 326.97 44.31 L 326.97 62.77 L 308.51 62.77 Z"

/** Parsed once at process load — zero per-recomposition allocation. */
private object SarauBrandPaths {
    val iconTopOuter: Path = PathParser().parsePathString(
        "M 148.00 236.00 A 138.00 138.00 0 0 1 424.00 236.00 L 382.00 236.00 A 96.00 96.00 0 0 0 190.00 236.00 Z",
    ).toPath()
    val iconTopInner: Path = PathParser().parsePathString(
        "M 212.00 236.00 A 74.00 74.00 0 0 1 360.00 236.00 L 322.00 236.00 A 36.00 36.00 0 0 0 250.00 236.00 Z",
    ).toPath()
    val iconBotOuter: Path = PathParser().parsePathString(
        "M 364.00 276.00 A 138.00 138.00 0 0 1 88.00 276.00 L 130.00 276.00 A 96.00 96.00 0 0 0 322.00 276.00 Z",
    ).toPath()
    val iconBotInner: Path = PathParser().parsePathString(
        "M 300.00 276.00 A 74.00 74.00 0 0 1 152.00 276.00 L 190.00 276.00 A 36.00 36.00 0 0 0 262.00 276.00 Z",
    ).toPath()
    val iconPin: Path = PathParser().parsePathString(
        "M 270.50 256.00 A 14.50 14.50 0 1 0 241.50 256.00 A 14.50 14.50 0 1 0 270.50 256.00 Z",
    ).toPath()

    const val WORDMARK_WIDTH = SARAU_WORDMARK_WIDTH
    const val WORDMARK_HEIGHT = SARAU_WORDMARK_HEIGHT
    val wordmarkBody: Path = PathParser().parsePathString(SARAU_WORDMARK_BODY_PATH).toPath()
    val wordmarkSquare: Path = PathParser().parsePathString(SARAU_WORDMARK_SQUARE_PATH).toPath()
}

@Composable
fun SarauBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    accentColor: Color,
    inkColor: Color,
    tileColor: Color,
    borderColor: Color = Color.White.copy(alpha = 0.08f),
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.width / 512f
        val radius = 112f * s
        drawRoundRect(
            color = tileColor,
            topLeft = Offset.Zero,
            size = Size(this.size.width, this.size.height),
            cornerRadius = CornerRadius(radius, radius),
        )
        val strokePx = 8f * s
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(this.size.width - strokePx, this.size.height - strokePx),
            cornerRadius = CornerRadius(radius - strokePx / 2f, radius - strokePx / 2f),
            style = Stroke(width = strokePx),
        )
        withTransform({
            scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
        }) {
            drawPath(path = SarauBrandPaths.iconTopOuter, color = inkColor)
            drawPath(path = SarauBrandPaths.iconTopInner, color = inkColor)
            drawPath(path = SarauBrandPaths.iconBotOuter, color = accentColor)
            drawPath(path = SarauBrandPaths.iconBotInner, color = accentColor)
            drawPath(path = SarauBrandPaths.iconPin, color = accentColor)
        }
    }
}

@Composable
fun SarauWordmark(
    modifier: Modifier = Modifier,
    height: Dp = 18.dp,
    inkColor: Color,
    accentColor: Color,
) {
    val ratio = SarauBrandPaths.WORDMARK_WIDTH / SarauBrandPaths.WORDMARK_HEIGHT
    val width = height * ratio
    Canvas(
        modifier = modifier
            .size(width = width, height = height)
            .semantics { contentDescription = "Sarau" },
    ) {
        val scale = this.size.height / SarauBrandPaths.WORDMARK_HEIGHT
        withTransform({
            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        }) {
            drawPath(path = SarauBrandPaths.wordmarkBody, color = inkColor)
            drawPath(path = SarauBrandPaths.wordmarkSquare, color = accentColor)
        }
    }
}

@Composable
fun SarauBrandLockup(
    modifier: Modifier = Modifier,
    iconSize: Dp = 26.dp,
    wordmarkHeight: Dp = 17.dp,
    spacing: Dp = 9.dp,
    inkColor: Color,
    accentColor: Color,
    tileColor: Color,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        SarauBrandMark(
            size = iconSize,
            accentColor = accentColor,
            inkColor = inkColor,
            tileColor = tileColor,
        )
        SarauWordmark(
            height = wordmarkHeight,
            inkColor = inkColor,
            accentColor = accentColor,
        )
    }
}
