package app.sarau.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.graphics.PathParser
import app.sarau.data.SarauApi
import app.sarau.data.SarauConfig
import app.sarau.model.AlbumDetail
import app.sarau.model.Track
import app.sarau.ui.theme.LocalSarauColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class StoryStyle(val label: String) {
    VINYL("Vinil"),
    POSTER("Poster"),
    GLASS("Vidro"),
    OBI("OBI"),
}

enum class StoryTheme {
    DARK,
    LIGHT,
}

data class StoryCardOptions(
    val style: StoryStyle = StoryStyle.VINYL,
    val theme: StoryTheme = StoryTheme.DARK,
    val featuredTrackId: String? = null,
    val showTracklist: Boolean = true,
    val showQuality: Boolean = true,
)

data class StoryPalette(
    val accent: Int,
    val swatches: List<Int>,
)

internal data class VisibleStoryTrack(
    val track: Track,
    val displayIndex: Int,
    val isFeatured: Boolean,
)

internal const val STORY_W = 1080f
internal const val STORY_H = 1920f

internal const val FALLBACK_ACCENT = 0xFFE6A856.toInt()
internal val FALLBACK_SWATCHES = listOf(
    0xFFE6A856.toInt(),
    0xFF845240.toInt(),
    0xFF3E4C60.toInt(),
    0xFFD6CCC0.toInt(),
)

internal fun defaultStoryThemeForStyle(style: StoryStyle): StoryTheme =
    if (style == StoryStyle.POSTER) StoryTheme.LIGHT else StoryTheme.DARK

internal fun pickVisibleTracks(
    tracks: List<Track>,
    featuredTrackId: String?,
    maxCount: Int,
): List<VisibleStoryTrack> {
    if (tracks.isEmpty() || maxCount <= 0) return emptyList()
    val indexed = tracks.mapIndexed { idx, track ->
        VisibleStoryTrack(
            track = track,
            displayIndex = idx + 1,
            isFeatured = featuredTrackId != null && track.id == featuredTrackId,
        )
    }
    if (indexed.size <= maxCount) return indexed

    val featuredIdx = if (featuredTrackId != null) {
        indexed.indexOfFirst { it.track.id == featuredTrackId }
    } else {
        -1
    }
    if (featuredIdx < 0 || featuredIdx < maxCount) {
        return indexed.take(maxCount)
    }
    val idealStart = featuredIdx - (maxCount / 2)
    val start = idealStart.coerceIn(0, indexed.size - maxCount)
    return indexed.subList(start, start + maxCount)
}

internal fun formatStoryQuality(tracks: List<Track>, albumFormat: String? = null): String {
    val codec = tracks
        .mapNotNull { it.suffix?.trim()?.takeIf { s -> s.isNotEmpty() }?.uppercase(Locale.US) }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
        ?: albumFormat?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
        ?: return ""

    val depth = tracks
        .mapNotNull { it.bitDepth?.takeIf { d -> d > 0 } }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key

    val rate = tracks
        .mapNotNull { it.samplingRate?.takeIf { r -> r > 0 } }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key

    return when {
        depth != null && rate != null -> {
            val khz = if (rate >= 1000) {
                if (rate % 1000 == 0) "${rate / 1000}" else String.format(Locale.US, "%.1f", rate / 1000.0)
            } else {
                rate.toString()
            }
            "$codec $depth/$khz"
        }
        depth != null -> "$codec ${depth}-BIT"
        codec == "MP3" -> {
            val bitRates = tracks.mapNotNull { it.bitRate?.takeIf { br -> br > 0 } }
            if (bitRates.isNotEmpty()) "MP3 ${bitRates.average().roundToInt()}" else "MP3"
        }
        else -> codec
    }
}

internal fun luminance(color: Int): Double =
    0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)

internal fun withAlpha(color: Int, alpha: Float): Int =
    Color.argb((alpha.coerceIn(0f, 1f) * 255f).roundToInt(), Color.red(color), Color.green(color), Color.blue(color))

internal fun contrastInk(bgColor: Int): Int =
    if (luminance(bgColor) > 138.0) Color.rgb(16, 14, 14) else Color.rgb(250, 246, 240)

internal fun darkenForLight(color: Int, maxLum: Double = 134.0): Int {
    val lum = luminance(color)
    if (lum <= maxLum || lum <= 0.0) return color
    val s = maxLum / lum
    return Color.rgb(
        (Color.red(color) * s).roundToInt().coerceIn(0, 255),
        (Color.green(color) * s).roundToInt().coerceIn(0, 255),
        (Color.blue(color) * s).roundToInt().coerceIn(0, 255),
    )
}

private fun colorDistSq(a: Int, b: Int): Int {
    val dr = Color.red(a) - Color.red(b)
    val dg = Color.green(a) - Color.green(b)
    val db = Color.blue(a) - Color.blue(b)
    return dr * dr + dg * dg + db * db
}

fun extractStoryPalette(bitmap: Bitmap?): StoryPalette {
    if (bitmap == null) return StoryPalette(FALLBACK_ACCENT, FALLBACK_SWATCHES)
    return runCatching {
        val size = 40
        val tiny = Bitmap.createScaledBitmap(bitmap, size, size, true)
        val counts = HashMap<Int, IntArray>()
        for (y in 0 until size) {
            for (x in 0 until size) {
                val px = tiny.getPixel(x, y)
                if (Color.alpha(px) < 200) continue
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                val acc = counts.getOrPut(key) { IntArray(4) }
                acc[0] += r
                acc[1] += g
                acc[2] += b
                acc[3] += 1
            }
        }
        tiny.recycle()

        val sorted = counts.values
            .sortedByDescending { it[3] }
            .map { Color.rgb(it[0] / it[3], it[1] / it[3], it[2] / it[3]) }

        val picked = mutableListOf<Int>()
        for (c in sorted) {
            if (picked.all { colorDistSq(c, it) > 1500 }) {
                picked.add(c)
            }
            if (picked.size == 6) break
        }
        while (picked.size < 4) {
            picked.add(FALLBACK_SWATCHES[picked.size % FALLBACK_SWATCHES.size])
        }

        fun satScore(c: Int): Double {
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val sat = if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
            val avg = (r + g + b) / 3.0
            val lumOk = if (avg in 55.0..215.0) 1.0 else 0.25
            return sat * lumOk
        }

        var accent = picked.maxByOrNull { satScore(it) } ?: FALLBACK_ACCENT
        val mx = max(Color.red(accent), max(Color.green(accent), Color.blue(accent))).coerceAtLeast(1)
        if (mx < 185) {
            val scale = 200.0 / mx
            accent = Color.rgb(
                min(255, (Color.red(accent) * scale).roundToInt()),
                min(255, (Color.green(accent) * scale).roundToInt()),
                min(255, (Color.blue(accent) * scale).roundToInt()),
            )
        }
        StoryPalette(accent = accent, swatches = picked.take(4))
    }.getOrDefault(StoryPalette(FALLBACK_ACCENT, FALLBACK_SWATCHES))
}

internal fun fastBlurBitmap(src: Bitmap, outW: Int = 135, outH: Int = 240, radius: Int = 9): Bitmap {
    // Center-crop source to 9:16 before downscaling for natural bokeh aspect ratio.
    val targetRatio = outW.toFloat() / outH.toFloat()
    val srcRatio = src.width.toFloat() / src.height.toFloat()
    val cropRect = if (srcRatio > targetRatio) {
        val cw = (src.height * targetRatio).toInt().coerceAtLeast(1)
        val cx = (src.width - cw) / 2
        Rect(cx, 0, cx + cw, src.height)
    } else {
        val ch = (src.width / targetRatio).toInt().coerceAtLeast(1)
        val cy = (src.height - ch) / 2
        Rect(0, cy, src.width, cy + ch)
    }
    val small = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    Canvas(small).drawBitmap(src, cropRect, Rect(0, 0, outW, outH), Paint(Paint.FILTER_BITMAP_FLAG))

    val pix = IntArray(outW * outH)
    small.getPixels(pix, 0, outW, 0, 0, outW, outH)
    val tmp = IntArray(outW * outH)

    repeat(2) {
        // Horizontal box pass
        for (y in 0 until outH) {
            val rowOff = y * outW
            for (x in 0 until outW) {
                var r = 0
                var g = 0
                var b = 0
                var c = 0
                val x0 = max(0, x - radius)
                val x1 = min(outW - 1, x + radius)
                for (kx in x0..x1) {
                    val p = pix[rowOff + kx]
                    r += Color.red(p)
                    g += Color.green(p)
                    b += Color.blue(p)
                    c++
                }
                tmp[rowOff + x] = Color.rgb(r / c, g / c, b / c)
            }
        }
        // Vertical box pass
        for (x in 0 until outW) {
            for (y in 0 until outH) {
                var r = 0
                var g = 0
                var b = 0
                var c = 0
                val y0 = max(0, y - radius)
                val y1 = min(outH - 1, y + radius)
                for (ky in y0..y1) {
                    val p = tmp[ky * outW + x]
                    r += Color.red(p)
                    g += Color.green(p)
                    b += Color.blue(p)
                    c++
                }
                pix[y * outW + x] = Color.rgb(r / c, g / c, b / c)
            }
        }
    }
    small.setPixels(pix, 0, outW, 0, 0, outW, outH)
    return small
}

private val wordmarkBodyPathAndroid: Path? by lazy {
    runCatching { PathParser.createPathFromPathData(SARAU_WORDMARK_BODY_PATH) }.getOrNull()
}
private val wordmarkSquarePathAndroid: Path? by lazy {
    runCatching { PathParser.createPathFromPathData(SARAU_WORDMARK_SQUARE_PATH) }.getOrNull()
}

internal val fontDisplayBold: Typeface by lazy { Typeface.create("sans-serif", Typeface.BOLD) }
internal val fontBodyReg: Typeface by lazy { Typeface.create("sans-serif", Typeface.NORMAL) }
internal val fontBodyMed: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
internal val fontBodyBold: Typeface by lazy { Typeface.create("sans-serif", Typeface.BOLD) }
internal val fontMono: Typeface by lazy { Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL) }
internal val fontMonoBold: Typeface by lazy { Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }

internal fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var s = text
    while (s.length > 1 && paint.measureText("$s…") > maxWidth) {
        s = s.dropLast(1)
    }
    return "$s…"
}

internal fun wrapLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return listOf("")
    val lines = mutableListOf<String>()
    var current = ""
    for (i in words.indices) {
        val word = words[i]
        val candidate = if (current.isEmpty()) word else "$current $word"
        if (paint.measureText(candidate) <= maxWidth) {
            current = candidate
        } else if (current.isEmpty()) {
            lines.add(ellipsize(word, paint, maxWidth))
            current = ""
        } else {
            lines.add(current)
            current = word
        }
        if (lines.size == maxLines - 1 && i < words.lastIndex) {
            val rest = if (current.isEmpty()) {
                words.subList(i + 1, words.size).joinToString(" ")
            } else {
                "$current ${words.subList(i + 1, words.size).joinToString(" ")}"
            }
            lines.add(ellipsize(rest, paint, maxWidth))
            return lines
        }
    }
    if (current.isNotEmpty()) lines.add(ellipsize(current, paint, maxWidth))
    return lines.take(maxLines)
}

internal fun drawSarauWordmarkCanvas(
    canvas: Canvas,
    x: Float,
    yTop: Float,
    height: Float,
    inkColor: Int,
    accentColor: Int,
    align: String = "left",
) {
    val width = height * (SARAU_WORDMARK_WIDTH / SARAU_WORDMARK_HEIGHT)
    val drawX = when (align) {
        "center" -> x - width / 2f
        "right" -> x - width
        else -> x
    }
    val body = wordmarkBodyPathAndroid
    val sq = wordmarkSquarePathAndroid
    if (body != null && sq != null) {
        val scale = height / SARAU_WORDMARK_HEIGHT
        canvas.save()
        canvas.translate(drawX, yTop)
        val matrix = Matrix().apply { setScale(scale, scale) }
        val pBody = Path(body).apply { transform(matrix) }
        val pSq = Path(sq).apply { transform(matrix) }
        canvas.drawPath(pBody, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkColor })
        canvas.drawPath(pSq, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        canvas.restore()
    } else {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            typeface = fontDisplayBold
            textSize = height * 0.92f
        }
        canvas.drawText("sarau", drawX, yTop + height * 0.85f, paint)
        val tw = paint.measureText("sarau")
        val sqSize = height * 0.24f
        canvas.drawRect(
            drawX + tw + 4f,
            yTop + height * 0.85f - sqSize,
            drawX + tw + 4f + sqSize,
            yTop + height * 0.85f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor },
        )
    }
}

internal fun drawRadialGlow(
    canvas: Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Int,
    peakAlpha: Float,
) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(
                withAlpha(color, peakAlpha),
                withAlpha(color, peakAlpha * 0.25f),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, STORY_W, STORY_H, p)
}

internal fun drawCoverWithShadow(
    canvas: Canvas,
    cover: Bitmap?,
    x: Float,
    y: Float,
    size: Float,
    radius: Float,
    palette: StoryPalette,
    shadowAlpha: Float = 0.55f,
    shadowRadius: Float = 40f,
    shadowDy: Float = 24f,
    borderColor: Int = withAlpha(Color.WHITE, 0.16f),
) {
    val rect = RectF(x, y, x + size, y + size)

    // Soft stacked shadow rings (hardware-independent, works on software Canvas).
    val steps = 4
    for (i in steps downTo 1) {
        val f = i.toFloat() / steps
        val pad = shadowRadius * f * 0.45f
        val sr = RectF(x - pad * 0.6f, y + shadowDy * f - pad * 0.2f, x + size + pad * 0.6f, y + size + shadowDy * f + pad)
        canvas.drawRoundRect(
            sr,
            radius + pad * 0.4f,
            radius + pad * 0.4f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, shadowAlpha * 0.16f) },
        )
    }

    if (cover != null) {
        val side = min(cover.width, cover.height)
        val sx = (cover.width - side) / 2
        val sy = (cover.height - side) / 2
        val cropped = if (sx == 0 && sy == 0 && cover.width == cover.height) {
            cover
        } else {
            Bitmap.createBitmap(cover, sx, sy, side, side)
        }
        val scaled = Bitmap.createScaledBitmap(cropped, size.toInt().coerceAtLeast(1), size.toInt().coerceAtLeast(1), true)
        val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.drawRoundRect(RectF(0f, 0f, size, size), radius, radius, shaderPaint)
        canvas.restore()
        if (scaled !== cropped) scaled.recycle()
        if (cropped !== cover) cropped.recycle()
    } else {
        val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                x, y, x + size, y + size,
                withAlpha(palette.accent, 0.55f),
                palette.swatches.getOrElse(1) { FALLBACK_SWATCHES[1] },
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, grad)
    }

    if (Color.alpha(borderColor) > 0) {
        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = borderColor
                style = Paint.Style.STROKE
                strokeWidth = 2f
            },
        )
    }
}

private fun formatMinutesLabel(ms: Long): String {
    val mins = (ms / 60_000L).coerceAtLeast(1L)
    if (mins < 60L) return "$mins MIN"
    val h = mins / 60L
    val m = mins % 60L
    return if (m > 0L) "${h}H ${m}M" else "${h}H"
}

private fun albumGenreLabel(detail: AlbumDetail): String {
    val raw = if (detail.album.genres.isNotEmpty()) {
        detail.album.genres.take(2).joinToString(" · ")
    } else {
        detail.album.genre.orEmpty()
    }
    return raw.ifBlank { "ÁLBUM" }.uppercase(Locale.getDefault())
}

private fun primaryGenreShort(detail: AlbumDetail): String =
    (detail.album.genres.firstOrNull() ?: detail.album.genre ?: "ÁLBUM").uppercase(Locale.getDefault())

private fun trackCount(detail: AlbumDetail): Int =
    if (detail.tracks.isNotEmpty()) detail.tracks.size else detail.album.songCount

private fun totalDurationMs(detail: AlbumDetail): Long =
    if (detail.album.durationMs > 0L) detail.album.durationMs else detail.tracks.sumOf { it.durationMs }

private fun findFeaturedTrack(detail: AlbumDetail, featuredId: String?): Track? =
    if (featuredId == null) null else detail.tracks.firstOrNull { it.id == featuredId }

// Top-aligned text helper matching Canvas textBaseline = "top".
internal fun drawTextTop(canvas: Canvas, text: String, x: Float, yTop: Float, paint: Paint) {
    val fm = paint.fontMetrics
    canvas.drawText(text, x, yTop - fm.ascent, paint)
}

internal fun drawTextMidY(canvas: Canvas, text: String, x: Float, yMid: Float, paint: Paint) {
    val fm = paint.fontMetrics
    canvas.drawText(text, x, yMid - (fm.ascent + fm.descent) / 2f, paint)
}

fun renderAlbumStoryBitmap(
    detail: AlbumDetail,
    coverBitmap: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
    previewScale: Float = 1f,
): Bitmap {
    val scale = previewScale.coerceIn(0.25f, 1f)
    val outW = (STORY_W * scale).roundToInt().coerceAtLeast(1)
    val outH = (STORY_H * scale).roundToInt().coerceAtLeast(1)
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.scale(scale, scale)

    when (opts.style) {
        StoryStyle.VINYL -> renderVinyl(canvas, detail, coverBitmap, palette, opts)
        StoryStyle.POSTER -> renderPoster(canvas, detail, coverBitmap, palette, opts)
        StoryStyle.GLASS -> renderGlass(canvas, detail, coverBitmap, palette, opts)
        StoryStyle.OBI -> renderObi(canvas, detail, coverBitmap, palette, opts)
    }
    return out
}

// ============================================================================
// 1. VINIL & LUZ
// ============================================================================
private fun renderVinyl(
    canvas: Canvas,
    detail: AlbumDetail,
    cover: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent
    val bg = if (isLight) Color.rgb(244, 239, 230) else Color.rgb(14, 12, 13)
    val ink = if (isLight) Color.rgb(21, 19, 20) else Color.rgb(252, 248, 242)
    val muted = if (isLight) withAlpha(ink, 0.62f) else withAlpha(Color.rgb(242, 236, 228), 0.72f)
    val subtle = if (isLight) withAlpha(ink, 0.45f) else withAlpha(Color.rgb(242, 236, 228), 0.48f)
    val line = if (isLight) withAlpha(ink, 0.14f) else withAlpha(Color.WHITE, 0.16f)

    canvas.drawColor(bg)
    drawRadialGlow(canvas, 480f, 620f, 820f, palette.accent, if (isLight) 0.24f else 0.48f)
    drawRadialGlow(canvas, 220f, 1520f, 640f, palette.swatches.getOrElse(1) { palette.accent }, if (isLight) 0.12f else 0.22f)

    val pMicro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = subtle
        typeface = fontMonoBold
        textSize = 22f
    }
    drawTextTop(canvas, "OUVINDO NO SARAU", 88f, 210f, pMicro)

    val quality = if (opts.showQuality) formatStoryQuality(detail.tracks, detail.album.audioFormat) else ""
    if (quality.isNotEmpty()) {
        drawTextTop(
            canvas,
            quality,
            STORY_W - 88f,
            210f,
            Paint(pMicro).apply {
                color = withAlpha(accentSafe, 0.96f)
                textAlign = Paint.Align.RIGHT
            },
        )
    }

    // Vinyl disc peeking out behind sleeve
    val sleeveSize = 640f
    val sleeveX = 88f
    val sleeveY = 335f
    val discR = 306f
    val discCx = sleeveX + sleeveSize - 24f
    val discCy = sleeveY + sleeveSize / 2f

    // Shadow
    for (i in 3 downTo 1) {
        val f = i / 3f
        canvas.drawCircle(
            discCx,
            discCy + 22f * f,
            discR + 12f * f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, if (isLight) 0.10f else 0.22f) },
        )
    }
    canvas.drawCircle(discCx, discCy, discR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 17, 19) })
    canvas.drawCircle(
        discCx,
        discCy,
        discR,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(80, 76, 74)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        },
    )
    var r = 126f
    val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    while (r < discR - 12f) {
        groovePaint.color = withAlpha(Color.rgb(255, 248, 240), if ((r.toInt() / 10) % 2 == 0) 0.13f else 0.05f)
        canvas.drawCircle(discCx, discCy, r, groovePaint)
        r += 10f
    }
    canvas.drawArc(
        RectF(discCx - (discR - 22f), discCy - (discR - 22f), discCx + (discR - 22f), discCy + (discR - 22f)),
        -64f,
        48f,
        false,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(Color.rgb(255, 250, 244), 0.20f)
            style = Paint.Style.STROKE
            strokeWidth = 18f
        },
    )
    canvas.drawCircle(discCx, discCy, 104f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent })
    canvas.drawCircle(
        discCx,
        discCy,
        88f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(Color.WHITE, if (isLight) 0.45f else 0.28f)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        },
    )
    canvas.drawCircle(discCx, discCy, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })

    drawCoverWithShadow(
        canvas,
        cover,
        sleeveX,
        sleeveY,
        sleeveSize,
        22f,
        palette,
        shadowAlpha = if (isLight) 0.30f else 0.65f,
        shadowRadius = 46f,
        shadowDy = 28f,
        borderColor = if (isLight) withAlpha(ink, 0.10f) else withAlpha(Color.WHITE, 0.18f),
    )

    var ty = sleeveY + sleeveSize + 68f
    val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        typeface = fontDisplayBold
        textSize = 72f
    }
    wrapLines(detail.album.name, pTitle, STORY_W - 176f, 2).forEach { ln ->
        drawTextTop(canvas, ln, 88f, ty, pTitle)
        ty += 80f
    }
    val pArtist = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = muted
        typeface = fontBodyMed
        textSize = 40f
    }
    drawTextTop(canvas, ellipsize(detail.album.artist, pArtist, STORY_W - 176f), 88f, ty + 14f, pArtist)

    val ly = max(ty + 96f, sleeveY + sleeveSize + 266f)
    canvas.drawLine(88f, ly, STORY_W - 88f, ly, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })

    val cols = listOf(
        "ANO" to (detail.album.year?.toString() ?: "—"),
        "GÊNERO" to primaryGenreShort(detail),
        "FAIXAS" to trackCount(detail).toString(),
        "DURAÇÃO" to formatMinutesLabel(totalDurationMs(detail)),
    )
    val colW = (STORY_W - 176f) / 4f
    val pK = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMono; textSize = 19f }
    val pV = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontBodyBold; textSize = 26f }
    cols.forEachIndexed { idx, (k, v) ->
        val cx = 88f + idx * colW
        drawTextTop(canvas, k, cx, ly + 28f, pK)
        drawTextTop(canvas, ellipsize(v, pV, colW - 14f), cx, ly + 60f, pV)
    }

    val featured = findFeaturedTrack(detail, opts.featuredTrackId)
    val py = ly + 138f
    if (featured != null) {
        val pillRect = RectF(88f, py, STORY_W - 88f, py + 86f)
        canvas.drawRoundRect(
            pillRect,
            22f,
            22f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(if (isLight) ink else Color.WHITE, if (isLight) 0.06f else 0.08f) },
        )
        canvas.drawRoundRect(
            pillRect,
            22f,
            22f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(if (isLight) ink else Color.WHITE, if (isLight) 0.12f else 0.14f)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            },
        )
        canvas.drawCircle(134f, py + 43f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe })
        val pPill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontBodyMed; textSize = 29f }
        drawTextMidY(canvas, ellipsize("Destaque · ${featured.title}", pPill, STORY_W - 176f - 104f), 168f, py + 43f, pPill)
    } else if (opts.showTracklist && detail.tracks.isNotEmpty()) {
        val teaser = detail.tracks.take(3).joinToString("  ·  ") { it.title }
        val pTeaser = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMono; textSize = 22f }
        drawTextTop(canvas, ellipsize(teaser, pTeaser, STORY_W - 176f), 88f, py + 24f, pTeaser)
    }

    drawSarauWordmarkCanvas(canvas, STORY_W / 2f, STORY_H - 220f, 46f, ink, accentSafe, "center")
}

// ============================================================================
// 2. POSTER EDITORIAL SUÍÇO (Light & Dark!)
// ============================================================================
private fun renderPoster(
    canvas: Canvas,
    detail: AlbumDetail,
    cover: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val paper = if (isLight) Color.rgb(243, 238, 229) else Color.rgb(17, 16, 18)
    val ink = if (isLight) Color.rgb(20, 18, 19) else Color.rgb(245, 241, 234)
    val muted = if (isLight) Color.rgb(96, 89, 82) else withAlpha(ink, 0.62f)
    val line = withAlpha(ink, 0.19f)
    val border = withAlpha(ink, 0.24f)
    val strongLine = withAlpha(ink, 0.74f)
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent

    canvas.drawColor(paper)

    val mx = 68f
    val myTop = 185f
    val myBot = 1735f
    canvas.drawRect(
        mx, myTop, STORY_W - mx, myBot,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = border; style = Paint.Style.STROKE; strokeWidth = 2f },
    )

    val quality = if (opts.showQuality) formatStoryQuality(detail.tracks, detail.album.audioFormat) else ""
    val catNo = trackCount(detail).coerceAtLeast(1).toString().padStart(3, '0')
    val pHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMonoBold; textSize = 20f }
    drawTextTop(canvas, "CATÁLOGO DE ESCUTA · NO. $catNo", mx + 34f, myTop + 26f, pHeader)

    val headerRight = listOfNotNull(detail.album.year?.toString(), quality.takeIf { it.isNotEmpty() }).joinToString(" · ")
    if (headerRight.isNotEmpty()) {
        drawTextTop(
            canvas,
            headerRight,
            STORY_W - mx - 34f,
            myTop + 26f,
            Paint(pHeader).apply { color = ink; textAlign = Paint.Align.RIGHT },
        )
    }

    canvas.drawLine(mx, myTop + 72f, STORY_W - mx, myTop + 72f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })

    val covSize = STORY_W - (mx + 34f) * 2f
    drawCoverWithShadow(
        canvas,
        cover,
        mx + 34f,
        myTop + 102f,
        covSize,
        4f,
        palette,
        shadowAlpha = if (isLight) 0.14f else 0.45f,
        shadowRadius = 24f,
        shadowDy = 10f,
        borderColor = withAlpha(ink, 0.12f),
    )

    val ty = myTop + 102f + covSize + 30f
    val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 48f }
    drawTextTop(canvas, ellipsize(detail.album.name.uppercase(Locale.getDefault()), pTitle, covSize), mx + 34f, ty, pTitle)

    val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyBold; textSize = 25f }
    drawTextTop(
        canvas,
        ellipsize("${detail.album.artist}  /  ${albumGenreLabel(detail)}", pSub, covSize - 160f),
        mx + 34f,
        ty + 66f,
        pSub,
    )

    val swY = ty + 66f
    val swStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(ink, 0.22f)
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    palette.swatches.forEachIndexed { i, sw ->
        val sx = STORY_W - mx - 34f - (4 - i) * 34f + 6f
        canvas.drawRect(sx, swY, sx + 26f, swY + 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sw })
        if (isLight && luminance(sw) > 225.0) {
            canvas.drawRect(sx, swY, sx + 26f, swY + 26f, swStroke)
        }
    }

    val tly = ty + 122f
    canvas.drawLine(mx + 34f, tly, STORY_W - mx - 34f, tly, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = strongLine; strokeWidth = 3f })

    if (opts.showTracklist && detail.tracks.isNotEmpty()) {
        val visible = pickVisibleTracks(detail.tracks, opts.featuredTrackId, 8)
        val colW = (covSize - 24f) / 2f
        val pNum = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontMonoBold; textSize = 20f }
        val pTrk = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontBodyMed; textSize = 22f }
        val pTrkBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontBodyBold; textSize = 22f }

        visible.forEachIndexed { i, item ->
            val col = i / 4
            val row = i % 4
            val tx = mx + 34f + col * (colW + 24f)
            val ry = tly + 28f + row * 50f
            pNum.color = if (item.isFeatured) accentSafe else muted
            drawTextTop(canvas, item.displayIndex.toString().padStart(2, '0'), tx, ry + 3f, pNum)
            val tp = if (item.isFeatured) pTrkBold else pTrk
            tp.color = if (item.isFeatured) ink else withAlpha(ink, 0.86f)
            drawTextTop(canvas, ellipsize(item.track.title, tp, colW - 46f), tx + 42f, ry, tp)
        }
    } else {
        val featured = findFeaturedTrack(detail, opts.featuredTrackId)
        if (featured != null) {
            drawTextTop(
                canvas,
                "FAIXA DESTAQUE",
                mx + 34f,
                tly + 42f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe; typeface = fontMonoBold; textSize = 20f },
            )
            val pFt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 38f }
            drawTextTop(canvas, ellipsize(featured.title, pFt, covSize), mx + 34f, tly + 76f, pFt)
        } else {
            drawTextTop(
                canvas,
                "${trackCount(detail)} FAIXAS  ·  ${formatMinutesLabel(totalDurationMs(detail))}",
                mx + 34f,
                tly + 80f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMono; textSize = 22f },
            )
        }
    }

    val fy = myBot - 84f
    canvas.drawLine(mx, fy, STORY_W - mx, fy, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })
    drawSarauWordmarkCanvas(canvas, mx + 34f, fy + 22f, 36f, ink, accentSafe, "left")

    val footerSpec = listOfNotNull(
        "${trackCount(detail)} FAIXAS",
        formatMinutesLabel(totalDurationMs(detail)),
        quality.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    drawTextMidY(
        canvas,
        footerSpec,
        STORY_W - mx - 34f,
        fy + 41f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            typeface = fontMono
            textSize = 19f
            textAlign = Paint.Align.RIGHT
        },
    )
}

// ============================================================================
// 3. VIDRO ATMOSFÉRICO
// ============================================================================
private fun renderGlass(
    canvas: Canvas,
    detail: AlbumDetail,
    cover: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent
    val ink = if (isLight) Color.rgb(21, 19, 20) else Color.rgb(252, 249, 244)
    val muted = if (isLight) withAlpha(ink, 0.70f) else withAlpha(Color.rgb(245, 238, 230), 0.82f)

    if (cover != null) {
        val blurred = fastBlurBitmap(cover, 135, 240, 10)
        canvas.drawBitmap(blurred, Rect(0, 0, blurred.width, blurred.height), RectF(0f, 0f, STORY_W, STORY_H), Paint(Paint.FILTER_BITMAP_FLAG))
        blurred.recycle()
    } else {
        canvas.drawRect(
            0f, 0f, STORY_W, STORY_H,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, STORY_W, STORY_H,
                    withAlpha(palette.accent, 0.7f),
                    palette.swatches.getOrElse(1) { FALLBACK_SWATCHES[1] },
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    canvas.drawColor(
        if (isLight) withAlpha(Color.rgb(246, 241, 234), 0.44f)
        else withAlpha(Color.rgb(10, 8, 10), 0.46f),
    )

    val vig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            STORY_W / 2f,
            STORY_H * 0.48f,
            1120f,
            intArrayOf(
                if (isLight) withAlpha(Color.rgb(255, 252, 248), 0.12f) else Color.TRANSPARENT,
                if (isLight) withAlpha(Color.rgb(220, 210, 198), 0.52f) else withAlpha(Color.rgb(8, 7, 9), 0.58f),
            ),
            floatArrayOf(0.18f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, STORY_W, STORY_H, vig)

    val cardX = 84f
    val cardY = 265f
    val cardW = STORY_W - 168f
    val cardH = 1310f
    val cardRect = RectF(cardX, cardY, cardX + cardW, cardY + cardH)

    // Drop shadow
    for (i in 4 downTo 1) {
        val f = i / 4f
        val sr = RectF(cardX - 18f * f, cardY + 28f * f, cardX + cardW + 18f * f, cardY + cardH + 34f * f)
        canvas.drawRoundRect(
            sr, 52f + 10f * f, 52f + 10f * f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, if (isLight) 0.05f else 0.14f) },
        )
    }

    canvas.drawRoundRect(
        cardRect, 52f, 52f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) withAlpha(Color.rgb(250, 246, 240), 0.66f) else withAlpha(Color.rgb(18, 15, 16), 0.56f)
        },
    )
    canvas.drawRoundRect(
        cardRect, 52f, 52f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) withAlpha(ink, 0.16f) else withAlpha(Color.WHITE, 0.28f)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        },
    )

    val pad = 54f
    val covSize = cardW - pad * 2f
    drawCoverWithShadow(
        canvas,
        cover,
        cardX + pad,
        cardY + pad,
        covSize,
        32f,
        palette,
        shadowAlpha = if (isLight) 0.24f else 0.50f,
        shadowRadius = 32f,
        shadowDy = 18f,
        borderColor = if (isLight) withAlpha(ink, 0.10f) else withAlpha(Color.WHITE, 0.18f),
    )

    val cy = cardY + pad + covSize + 44f
    val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        typeface = fontDisplayBold
        textSize = 48f
        textAlign = Paint.Align.CENTER
    }
    drawTextTop(canvas, ellipsize(detail.album.name, pTitle, covSize), STORY_W / 2f, cy, pTitle)

    val pArtist = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = muted
        typeface = fontBodyMed
        textSize = 34f
        textAlign = Paint.Align.CENTER
    }
    drawTextTop(canvas, ellipsize(detail.album.artist, pArtist, covSize), STORY_W / 2f, cy + 66f, pArtist)

    val featured = findFeaturedTrack(detail, opts.featuredTrackId)
    var waveY = cy + 160f
    if (featured != null) {
        val pFt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentSafe
            typeface = fontMonoBold
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        drawTextTop(canvas, ellipsize("♪  ${featured.title}", pFt, covSize), STORY_W / 2f, cy + 122f, pFt)
        waveY = cy + 190f
    }

    // Deterministic waveform bars
    val bars = 34
    val barW = 10f
    val gap = 10f
    val totalBw = bars * barW + (bars - 1) * gap
    val bx0 = (STORY_W - totalBw) / 2f
    var seed = detail.album.id.hashCode().toLong() and 0xFFFFFFFFL
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    for (i in 0 until bars) {
        seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
        val bh = 14f + ((seed ushr 16) % 41L).toFloat()
        barPaint.color = if (i < 20) {
            withAlpha(accentSafe, 0.96f)
        } else {
            withAlpha(if (isLight) ink else Color.WHITE, if (isLight) 0.18f else 0.28f)
        }
        val bx = bx0 + i * (barW + gap)
        canvas.drawRoundRect(RectF(bx, waveY - bh / 2f, bx + barW, waveY + bh / 2f), 5f, 5f, barPaint)
    }

    val quality = if (opts.showQuality) formatStoryQuality(detail.tracks, detail.album.audioFormat) else ""
    val pillParts = listOfNotNull(
        detail.album.year?.toString(),
        quality.takeIf { it.isNotEmpty() },
        "${trackCount(detail)} FAIXAS",
    )
    if (pillParts.isNotEmpty()) {
        val pillText = pillParts.joinToString("  ·  ")
        val pPill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface = fontMonoBold
            textSize = 21f
            textAlign = Paint.Align.CENTER
        }
        val pw = pPill.measureText(pillText) + 60f
        val px0 = (STORY_W - pw) / 2f
        val py0 = waveY + 56f
        val pillRect = RectF(px0, py0, px0 + pw, py0 + 54f)
        canvas.drawRoundRect(
            pillRect, 27f, 27f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(if (isLight) ink else Color.WHITE, if (isLight) 0.08f else 0.12f) },
        )
        canvas.drawRoundRect(
            pillRect, 27f, 27f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(if (isLight) ink else Color.WHITE, if (isLight) 0.14f else 0.24f)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            },
        )
        drawTextMidY(canvas, pillText, STORY_W / 2f, py0 + 27f, pPill)
    }

    drawSarauWordmarkCanvas(canvas, STORY_W / 2f, cardY + cardH + 74f, 46f, ink, accentSafe, "center")
}

// ============================================================================
// 4. ENCARTE OBI
// ============================================================================
private fun renderObi(
    canvas: Canvas,
    detail: AlbumDetail,
    cover: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent
    val bg = if (isLight) Color.rgb(244, 239, 230) else Color.rgb(12, 11, 12)
    val ink = if (isLight) Color.rgb(21, 19, 20) else Color.rgb(252, 248, 242)
    val muted = if (isLight) withAlpha(ink, 0.66f) else withAlpha(Color.rgb(242, 236, 228), 0.78f)
    val subtle = if (isLight) withAlpha(ink, 0.44f) else withAlpha(Color.rgb(240, 236, 228), 0.42f)
    val line = if (isLight) withAlpha(ink, 0.14f) else withAlpha(Color.WHITE, 0.16f)

    canvas.drawColor(bg)
    drawRadialGlow(canvas, 820f, 440f, 740f, palette.accent, if (isLight) 0.16f else 0.34f)

    val obiX = 72f
    val obiW = 118f
    val obiTop = 210f
    val obiBot = 1700f
    canvas.drawRoundRect(
        RectF(obiX, obiTop, obiX + obiW, obiBot),
        22f,
        22f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent },
    )

    val obiInk = contrastInk(palette.accent)
    val obiMuted = withAlpha(obiInk, 0.42f)
    val quality = if (opts.showQuality) formatStoryQuality(detail.tracks, detail.album.audioFormat) else ""
    val stripLabel = listOfNotNull(
        "SARAU LOSSLESS",
        detail.album.year?.toString(),
        quality.takeIf { it.isNotEmpty() },
    ).joinToString("  ·  ")

    canvas.save()
    canvas.translate(obiX + obiW / 2f, obiTop + (obiBot - 140f - obiTop) / 2f)
    canvas.rotate(-90f)
    drawTextMidY(
        canvas,
        stripLabel,
        0f,
        0f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = obiInk
            typeface = fontMonoBold
            textSize = 23f
            textAlign = Paint.Align.CENTER
        },
    )
    canvas.restore()

    canvas.drawLine(obiX + 24f, obiBot - 140f, obiX + obiW - 24f, obiBot - 140f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiMuted; strokeWidth = 2f })
    drawTextMidY(
        canvas,
        "LP",
        obiX + obiW / 2f,
        obiBot - 88f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiInk; typeface = fontDisplayBold; textSize = 40f; textAlign = Paint.Align.CENTER },
    )
    drawTextMidY(
        canvas,
        trackCount(detail).toString().padStart(3, '0'),
        obiX + obiW / 2f,
        obiBot - 44f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiInk; typeface = fontMonoBold; textSize = 22f; textAlign = Paint.Align.CENTER },
    )

    val rx = obiX + obiW + 46f
    val rw = STORY_W - rx - 72f

    drawCoverWithShadow(
        canvas,
        cover,
        rx,
        obiTop,
        rw,
        20f,
        palette,
        shadowAlpha = if (isLight) 0.24f else 0.60f,
        shadowRadius = 42f,
        shadowDy = 24f,
        borderColor = if (isLight) withAlpha(ink, 0.12f) else withAlpha(Color.WHITE, 0.16f),
    )

    val py = obiTop + rw + 34f
    val swW = (rw - 36f) / 4f
    palette.swatches.forEachIndexed { i, sw ->
        val sx = rx + i * (swW + 12f)
        canvas.drawRoundRect(RectF(sx, py, sx + swW, py + 18f), 9f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sw })
    }

    var ty = py + 48f
    val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 66f }
    wrapLines(detail.album.name, pTitle, rw, 2).forEach { ln ->
        drawTextTop(canvas, ln, rx, ty, pTitle)
        ty += 74f
    }
    val pArtist = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyBold; textSize = 38f }
    drawTextTop(canvas, ellipsize(detail.album.artist, pArtist, rw), rx, ty + 10f, pArtist)

    val tly = ty + 78f
    canvas.drawLine(rx, tly, rx + rw, tly, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })

    if (opts.showTracklist && detail.tracks.isNotEmpty()) {
        val visible = pickVisibleTracks(detail.tracks, opts.featuredTrackId, 5)
        val pNum = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontMonoBold; textSize = 21f }
        val pTrk = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontBodyReg; textSize = 25f }
        val pTrkBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontBodyBold; textSize = 25f }

        visible.forEachIndexed { i, item ->
            val ry = tly + 26f + i * 50f
            pNum.color = if (item.isFeatured) accentSafe else subtle
            drawTextTop(canvas, item.displayIndex.toString().padStart(2, '0'), rx, ry + 3f, pNum)
            val tp = if (item.isFeatured) pTrkBold else pTrk
            tp.color = if (item.isFeatured) ink else withAlpha(ink, 0.78f)
            drawTextTop(canvas, ellipsize(item.track.title, tp, rw - 54f), rx + 50f, ry, tp)
        }
    } else {
        val featured = findFeaturedTrack(detail, opts.featuredTrackId)
        if (featured != null) {
            drawTextTop(
                canvas,
                "DESTAQUE",
                rx,
                tly + 32f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe; typeface = fontMonoBold; textSize = 20f },
            )
            val pFt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 32f }
            drawTextTop(canvas, ellipsize(featured.title, pFt, rw), rx, tly + 66f, pFt)
        }
    }

    drawSarauWordmarkCanvas(canvas, rx, obiBot - 52f, 42f, ink, accentSafe, "left")

    val pGenre = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = subtle
        typeface = fontMono
        textSize = 20f
        textAlign = Paint.Align.RIGHT
    }
    canvas.drawText(ellipsize(albumGenreLabel(detail), pGenre, rw - 240f), rx + rw, obiBot - 16f, pGenre)
}

private fun storyFilename(detail: AlbumDetail, style: StoryStyle): String {
    val raw = "${detail.album.artist}-${detail.album.name}"
    val normalized = Normalizer.normalize(raw, Normalizer.Form.NFD)
        .replace(Regex("[\\p{InCombiningDiacriticalMarks}]"), "")
        .lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(48)
    return "sarau-${normalized.ifBlank { "album" }}-${style.name.lowercase(Locale.US)}.png"
}

suspend fun shareAlbumStoryCard(
    context: Context,
    detail: AlbumDetail,
    coverBitmap: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
) {
    val outFile = withContext(Dispatchers.IO) {
        val bmp = renderAlbumStoryBitmap(detail, coverBitmap, palette, opts, previewScale = 1f)
        val dir = File(context.cacheDir, "stories").apply { mkdirs() }
        val file = File(dir, storyFilename(detail, opts.style))
        FileOutputStream(file).use { stream ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bmp.recycle()
        file
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "${detail.album.name} — ${detail.album.artist}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartilhar Story"))
}

suspend fun saveAlbumStoryToGallery(
    context: Context,
    detail: AlbumDetail,
    coverBitmap: Bitmap?,
    palette: StoryPalette,
    opts: StoryCardOptions,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val bmp = renderAlbumStoryBitmap(detail, coverBitmap, palette, opts, previewScale = 1f)
        val filename = storyFilename(detail, opts.style)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Sarau")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore URI null")
            resolver.openOutputStream(uri)?.use { stream ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
            } ?: throw IllegalStateException("OutputStream null")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Sarau",
            ).apply { mkdirs() }
            FileOutputStream(File(dir, filename)).use { stream ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        }
        bmp.recycle()
        true
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumShareSheet(
    api: SarauApi,
    config: SarauConfig,
    detail: AlbumDetail,
    currentPlayingTrackId: String?,
    onDismiss: () -> Unit,
) {
    val colors = LocalSarauColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val defaultFeaturedId = remember(detail.album.id, detail.tracks, currentPlayingTrackId) {
        when {
            currentPlayingTrackId != null && detail.tracks.any { it.id == currentPlayingTrackId } -> currentPlayingTrackId
            else -> detail.tracks.firstOrNull { it.starred }?.id ?: detail.tracks.firstOrNull()?.id
        }
    }

    var style by remember { mutableStateOf(StoryStyle.VINYL) }
    var theme by remember { mutableStateOf(StoryTheme.DARK) }
    var themeTouched by remember { mutableStateOf(false) }
    var featuredTrackId by remember(detail.album.id) { mutableStateOf(defaultFeaturedId) }
    var showTracklist by remember { mutableStateOf(true) }
    var showQuality by remember { mutableStateOf(true) }

    var coverBitmap by remember(detail.album.coverArtId) { mutableStateOf<Bitmap?>(null) }
    var palette by remember(detail.album.coverArtId) { mutableStateOf(StoryPalette(FALLBACK_ACCENT, FALLBACK_SWATCHES)) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(detail.album.coverArtId) {
        val coverId = detail.album.coverArtId ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                api.fetchCoverBytes(config, coverId, 1000)?.let {
                    BitmapFactory.decodeByteArray(it, 0, it.size)
                }
            }.getOrNull()
        }
        coverBitmap = loaded
        palette = withContext(Dispatchers.Default) { extractStoryPalette(loaded) }
    }

    LaunchedEffect(detail, coverBitmap, palette, style, theme, featuredTrackId, showTracklist, showQuality) {
        val next = withContext(Dispatchers.Default) {
            renderAlbumStoryBitmap(
                detail = detail,
                coverBitmap = coverBitmap,
                palette = palette,
                opts = StoryCardOptions(style, theme, featuredTrackId, showTracklist, showQuality),
                previewScale = 0.5f,
            )
        }
        previewBitmap = next
    }

    DisposableEffect(Unit) {
        onDispose {
            coverBitmap?.recycle()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Compartilhar Story",
                        color = colors.ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${detail.album.name} · ${detail.album.artist}",
                        color = colors.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Live 9:16 Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                Box(
                    modifier = Modifier
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.bg)
                        .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Prévia do card",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        CircularProgressIndicator(color = colors.accent, modifier = Modifier.size(28.dp))
                    }
                }
            }

            // Style Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StoryStyle.entries.forEach { entry ->
                    val selected = style == entry
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.accent.copy(alpha = 0.18f) else colors.surfaceElevated)
                            .border(
                                1.dp,
                                if (selected) colors.accent else colors.border.copy(alpha = 0.45f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                style = entry
                                if (!themeTouched) theme = defaultStoryThemeForStyle(entry)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            entry.label,
                            color = if (selected) colors.accentStrong else colors.inkMuted,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            // Theme Toggle (Dark/Light for ALL 4 styles, including Poster!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    StoryTheme.DARK to ("Escuro" to Icons.Rounded.DarkMode),
                    StoryTheme.LIGHT to ("Claro" to Icons.Rounded.LightMode),
                ).forEach { (value, meta) ->
                    val (label, icon) = meta
                    val selected = theme == value
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.surfaceElevated else colors.bg.copy(alpha = 0.55f))
                            .border(
                                1.dp,
                                if (selected) colors.accent.copy(alpha = 0.7f) else colors.border.copy(alpha = 0.4f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                themeTouched = true
                                theme = value
                            }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (selected) colors.accentStrong else colors.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            label,
                            color = if (selected) colors.ink else colors.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            // Featured Track Picker
            if (detail.tracks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "FAIXA DESTAQUE",
                        color = colors.inkSubtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        item(key = "none") {
                            val selected = featuredTrackId == null
                            Text(
                                "Nenhuma",
                                color = if (selected) colors.accentInk else colors.inkMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) colors.accent else colors.surfaceElevated)
                                    .border(1.dp, if (selected) colors.accent else colors.border.copy(alpha = 0.4f), CircleShape)
                                    .clickable { featuredTrackId = null }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                        items(detail.tracks.withIndex().toList(), key = { it.value.id }) { (idx, track) ->
                            val selected = featuredTrackId == track.id
                            Text(
                                "${(idx + 1).toString().padStart(2, '0')} · ${track.title}",
                                color = if (selected) colors.accentInk else colors.inkMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) colors.accent else colors.surfaceElevated)
                                    .border(1.dp, if (selected) colors.accent else colors.border.copy(alpha = 0.4f), CircleShape)
                                    .clickable { featuredTrackId = track.id }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }

            // Extra toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StoryToggleChip(
                    label = "Tracklist",
                    checked = showTracklist,
                    onClick = { showTracklist = !showTracklist },
                    modifier = Modifier.weight(1f),
                )
                StoryToggleChip(
                    label = "Badge FLAC",
                    checked = showQuality,
                    onClick = { showQuality = !showQuality },
                    modifier = Modifier.weight(1f),
                )
            }

            statusMessage?.let { msg ->
                Text(msg, color = colors.accentStrong, fontSize = 12.sp)
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (busy) return@OutlinedButton
                        busy = true
                        statusMessage = null
                        val opts = StoryCardOptions(style, theme, featuredTrackId, showTracklist, showQuality)
                        scope.launch {
                            val ok = saveAlbumStoryToGallery(context, detail, coverBitmap, palette, opts)
                            statusMessage = if (ok) "Salvo em Pictures/Sarau!" else "Não foi possível salvar a imagem."
                            busy = false
                        }
                    },
                    enabled = !busy,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = colors.ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Salvar", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }

                Button(
                    onClick = {
                        if (busy) return@Button
                        busy = true
                        statusMessage = null
                        val opts = StoryCardOptions(style, theme, featuredTrackId, showTracklist, showQuality)
                        scope.launch {
                            runCatching { shareAlbumStoryCard(context, detail, coverBitmap, palette, opts) }
                                .onFailure { statusMessage = "Erro ao compartilhar o card." }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    modifier = Modifier.weight(1.2f),
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = colors.accentInk, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Compartilhar", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StoryToggleChip(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) colors.accent.copy(alpha = 0.14f) else colors.bg.copy(alpha = 0.55f))
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.5f) else colors.border.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = if (checked) colors.accentStrong else colors.inkMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
