package app.sarau.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import app.sarau.data.SarauApi
import app.sarau.data.SarauConfig
import app.sarau.model.ListeningStats
import app.sarau.ui.theme.LocalSarauColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class WrappedFocus(val label: String) {
    ALL("Tudo"),
    ALBUMS("Álbuns"),
    ARTISTS("Artistas"),
}

data class WrappedCardOptions(
    val style: StoryStyle = StoryStyle.VINYL,
    val theme: StoryTheme = StoryTheme.DARK,
    val focus: WrappedFocus = WrappedFocus.ALL,
    val showHourChart: Boolean = true,
    val showGenres: Boolean = true,
)

private val PT_MONTHS = listOf(
    "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
    "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro",
)

fun formatStatMonthLabel(monthKey: String): String {
    val parts = monthKey.split("-")
    if (parts.size != 2) return monthKey
    val idx = (parts[1].toIntOrNull() ?: return monthKey) - 1
    if (idx !in 0..11) return monthKey
    return "${PT_MONTHS[idx]} ${parts[0]}"
}

internal fun formatWrappedHoursMins(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h <= 0L) "$m min" else "${h}h ${m}m"
}

internal fun wrappedFilename(fileSuffix: String, style: StoryStyle): String {
    val clean = fileSuffix.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9-]+"), "-")
        .trim('-')
    return "sarau-wrapped-${clean.ifBlank { "resumo" }}-${style.name.lowercase(Locale.US)}.png"
}

private fun normalizedHours(stats: ListeningStats): LongArray {
    val arr = LongArray(24)
    for (b in stats.byHour) {
        if (b.hour in 0..23) arr[b.hour] = b.plays.coerceAtLeast(0L)
    }
    return arr
}

private fun drawHourHistogram(
    canvas: Canvas,
    stats: ListeningStats,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    accentSafe: Int,
    inactiveColor: Int,
    labelColor: Int,
) {
    val hours = normalizedHours(stats)
    val maxVal = (hours.maxOrNull() ?: 1L).coerceAtLeast(1L)
    val labelH = 24f
    val chartH = (h - labelH).coerceAtLeast(20f)
    val gap = max(4f, (w * 0.008f).toInt().toFloat())
    val barW = (w - gap * 23f) / 24f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    for (i in 0 until 24) {
        val v = hours[i]
        val frac = if (v > 0L) max(0.10f, v.toFloat() / maxVal.toFloat()) else 0.06f
        val bh = max(4f, chartH * frac)
        val bx = x + i * (barW + gap)
        val by = y + chartH - bh
        val isPeak = stats.peakHour == i && v > 0L
        paint.color = when {
            isPeak -> accentSafe
            v > 0L -> withAlpha(accentSafe, 0.45f)
            else -> inactiveColor
        }
        val r = min(5f, barW / 2f)
        canvas.drawRoundRect(RectF(bx, by, bx + barW, by + bh), r, r, paint)
    }

    val pLbl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = labelColor
        typeface = fontMono
        textSize = 16f
    }
    pLbl.textAlign = Paint.Align.LEFT
    drawTextTop(canvas, "00h", x, y + chartH + 6f, pLbl)
    pLbl.textAlign = Paint.Align.CENTER
    drawTextTop(canvas, "12h", x + w / 2f, y + chartH + 6f, pLbl)
    pLbl.textAlign = Paint.Align.RIGHT
    drawTextTop(canvas, "23h", x + w, y + chartH + 6f, pLbl)
}

private fun drawGenresRow(
    canvas: Canvas,
    stats: ListeningStats,
    x: Float,
    y: Float,
    maxWidth: Float,
    pillBg: Int,
    pillBorder: Int,
    textColor: Int,
    accentSafe: Int,
    maxItems: Int = 4,
    center: Boolean = false,
) {
    val genres = stats.topGenres.take(maxItems)
    if (genres.isEmpty()) return

    val pTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fontMonoBold
        textSize = 18f
        textAlign = Paint.Align.CENTER
    }
    data class GenrePill(val label: String, val w: Float, val isTop: Boolean)
    val candidates = genres.mapIndexed { idx, g ->
        val label = g.genre.uppercase(Locale.getDefault())
        val tw = pTxt.measureText(label)
        GenrePill(label, min(tw + 34f, maxWidth * 0.46f), idx == 0)
    }

    val gap = 12f
    val fitting = mutableListOf<GenrePill>()
    var totalW = 0f
    for (p in candidates) {
        val extra = if (fitting.isNotEmpty()) gap else 0f
        if (totalW + extra + p.w <= maxWidth) {
            fitting.add(p)
            totalW += extra + p.w
        }
    }
    if (fitting.isEmpty()) return

    var curX = if (center) x + (maxWidth - totalW) / 2f else x
    val pillH = 38f
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }

    for (p in fitting) {
        val rect = RectF(curX, y, curX + p.w, y + pillH)
        bgPaint.color = if (p.isTop) withAlpha(accentSafe, 0.20f) else pillBg
        strokePaint.color = if (p.isTop) withAlpha(accentSafe, 0.55f) else pillBorder
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, bgPaint)
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, strokePaint)

        pTxt.color = if (p.isTop) accentSafe else textColor
        drawTextMidY(canvas, ellipsize(p.label, pTxt, p.w - 20f), curX + p.w / 2f, y + pillH / 2f, pTxt)
        curX += p.w + gap
    }
}

private fun drawRankingBlock(
    canvas: Canvas,
    stats: ListeningStats,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    focus: WrappedFocus,
    x: Float,
    y: Float,
    w: Float,
    maxH: Float,
    ink: Int,
    muted: Int,
    subtle: Int,
    accentSafe: Int,
    isLight: Boolean,
    stacked: Boolean = false,
) {
    fun drawAlbumList(lx: Float, ly: Float, lw: Float, lh: Float, withThumbs: Boolean) {
        drawTextTop(
            canvas,
            "TOP 5 ÁLBUNS",
            lx,
            ly,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentSafe
                typeface = fontMonoBold
                textSize = 19f
            },
        )
        val items = stats.topAlbums.take(5)
        if (items.isEmpty()) {
            drawTextTop(
                canvas,
                "Sem álbuns registrados.",
                lx,
                ly + 44f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontBodyMed; textSize = 22f },
            )
            return
        }

        val rowGap = min(if (withThumbs) 88f else 74f, max(52f, (lh - 42f) / items.size))
        val startY = ly + 38f
        val thumbSize = if (withThumbs) min(62f, rowGap - 14f) else 0f
        val pRank = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontMonoBold; textSize = 24f }
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontBodyBold; textSize = if (withThumbs) 26f else 23f }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyReg; textSize = if (withThumbs) 20f else 18f }

        items.forEachIndexed { idx, alb ->
            val ry = startY + idx * rowGap
            val midY = ry + (if (withThumbs) thumbSize / 2f else 24f)
            pRank.color = if (idx == 0) accentSafe else subtle
            drawTextMidY(canvas, "${idx + 1}", lx, midY, pRank)

            var tx = lx + 34f
            if (withThumbs) {
                drawCoverWithShadow(
                    canvas,
                    covers.getOrNull(idx),
                    tx,
                    ry,
                    thumbSize,
                    10f,
                    palette,
                    shadowAlpha = if (isLight) 0.14f else 0.35f,
                    shadowRadius = 10f,
                    shadowDy = 4f,
                    borderColor = if (isLight) withAlpha(Color.rgb(20, 18, 19), 0.10f) else withAlpha(Color.WHITE, 0.12f),
                )
                tx += thumbSize + 18f
            }
            val tw = max(80f, lx + lw - tx)
            drawTextTop(canvas, ellipsize(alb.album, pTitle, tw), tx, ry + (if (withThumbs) 4f else 2f), pTitle)
            drawTextTop(canvas, ellipsize("${alb.artist} · ${alb.plays} plays", pSub, tw), tx, ry + (if (withThumbs) 36f else 30f), pSub)
        }
    }

    fun drawArtistList(lx: Float, ly: Float, lw: Float, lh: Float, withBars: Boolean) {
        drawTextTop(
            canvas,
            "TOP 5 ARTISTAS",
            lx,
            ly,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentSafe
                typeface = fontMonoBold
                textSize = 19f
            },
        )
        val items = stats.topArtists.take(5)
        if (items.isEmpty()) {
            drawTextTop(
                canvas,
                "Sem artistas registrados.",
                lx,
                ly + 44f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontBodyMed; textSize = 22f },
            )
            return
        }

        val maxPlays = (items.maxOfOrNull { it.plays } ?: 1L).coerceAtLeast(1L)
        val rowGap = min(if (withBars) 88f else 74f, max(52f, (lh - 42f) / items.size))
        val startY = ly + 38f
        val pRank = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontMonoBold; textSize = 24f }
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontBodyBold; textSize = if (withBars) 26f else 23f }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyReg; textSize = 18f }
        val pMetaRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            typeface = fontMono
            textSize = 18f
            textAlign = Paint.Align.RIGHT
        }
        val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) withAlpha(Color.rgb(21, 19, 20), 0.08f) else withAlpha(Color.WHITE, 0.10f)
        }
        val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        items.forEachIndexed { idx, art ->
            val ry = startY + idx * rowGap
            pRank.color = if (idx == 0) accentSafe else subtle
            drawTextTop(canvas, "${idx + 1}", lx, ry + 4f, pRank)

            val tx = lx + 34f
            val tw = max(80f, lw - 34f)
            if (withBars) {
                drawTextTop(canvas, ellipsize(art.artist, pTitle, tw - 160f), tx, ry, pTitle)
                drawTextTop(canvas, "${art.plays} plays · ${formatWrappedHoursMins(art.listenedMs)}", lx + lw, ry + 5f, pMetaRight)

                val barY = ry + 40f
                val barH = 10f
                canvas.drawRoundRect(RectF(tx, barY, tx + tw, barY + barH), 5f, 5f, barTrackPaint)
                val fillW = max(12f, tw * (art.plays.toFloat() / maxPlays.toFloat()))
                barFillPaint.color = if (idx == 0) accentSafe else withAlpha(accentSafe, 0.55f)
                canvas.drawRoundRect(RectF(tx, barY, tx + fillW, barY + barH), 5f, 5f, barFillPaint)
            } else {
                drawTextTop(canvas, ellipsize(art.artist, pTitle, tw), tx, ry + 2f, pTitle)
                drawTextTop(canvas, "${art.plays} plays · ${formatWrappedHoursMins(art.listenedMs)}", tx, ry + 30f, pSub)
            }
        }
    }

    when {
        focus == WrappedFocus.ALBUMS -> drawAlbumList(x, y, w, maxH, withThumbs = true)
        focus == WrappedFocus.ARTISTS -> drawArtistList(x, y, w, maxH, withBars = true)
        stacked -> {
            val halfH = ((maxH - 28f) / 2f)
            drawAlbumList(x, y, w, halfH, withThumbs = false)
            canvas.drawLine(
                x, y + halfH + 10f, x + w, y + halfH + 10f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isLight) withAlpha(Color.rgb(21, 19, 20), 0.12f) else withAlpha(Color.WHITE, 0.12f)
                    strokeWidth = 2f
                },
            )
            drawArtistList(x, y + halfH + 28f, w, halfH, withBars = false)
        }
        else -> {
            val colGap = 44f
            val colW = (w - colGap) / 2f
            drawAlbumList(x, y, colW, maxH, withThumbs = false)
            drawArtistList(x + colW + colGap, y, colW, maxH, withBars = false)
        }
    }
}

fun renderWrappedStoryBitmap(
    stats: ListeningStats,
    periodLabel: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
    previewScale: Float = 1f,
): Bitmap {
    val scale = previewScale.coerceIn(0.25f, 1f)
    val outW = (STORY_W * scale).roundToInt().coerceAtLeast(1)
    val outH = (STORY_H * scale).roundToInt().coerceAtLeast(1)
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.scale(scale, scale)

    when (opts.style) {
        StoryStyle.VINYL -> renderVinylWrapped(canvas, stats, periodLabel, covers, palette, opts)
        StoryStyle.POSTER -> renderPosterWrapped(canvas, stats, periodLabel, covers, palette, opts)
        StoryStyle.GLASS -> renderGlassWrapped(canvas, stats, periodLabel, covers, palette, opts)
        StoryStyle.OBI -> renderObiWrapped(canvas, stats, periodLabel, covers, palette, opts)
    }
    return out
}

// ============================================================================
// 1. VINIL & LUZ
// ============================================================================
private fun renderVinylWrapped(
    canvas: Canvas,
    stats: ListeningStats,
    periodLabel: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent
    val bg = if (isLight) Color.rgb(244, 239, 230) else Color.rgb(14, 12, 13)
    val ink = if (isLight) Color.rgb(21, 19, 20) else Color.rgb(252, 248, 242)
    val muted = if (isLight) withAlpha(ink, 0.62f) else withAlpha(Color.rgb(242, 236, 228), 0.72f)
    val subtle = if (isLight) withAlpha(ink, 0.45f) else withAlpha(Color.rgb(242, 236, 228), 0.48f)
    val line = if (isLight) withAlpha(ink, 0.14f) else withAlpha(Color.WHITE, 0.14f)

    canvas.drawColor(bg)
    drawRadialGlow(canvas, 480f, 460f, 760f, palette.accent, if (isLight) 0.22f else 0.44f)
    drawRadialGlow(canvas, 220f, 1520f, 620f, palette.swatches.getOrElse(1) { palette.accent }, if (isLight) 0.12f else 0.22f)

    drawTextTop(
        canvas, "SARAU WRAPPED", 80f, 185f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe; typeface = fontMonoBold; textSize = 22f },
    )
    drawTextTop(
        canvas, periodLabel.uppercase(Locale.getDefault()), STORY_W - 80f, 185f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMonoBold; textSize = 21f; textAlign = Paint.Align.RIGHT },
    )

    // #1 Sleeve + grooved vinyl
    val sleeveSize = 440f
    val sleeveX = 180f
    val sleeveY = 250f
    val discR = 212f
    val discCx = sleeveX + sleeveSize - 16f
    val discCy = sleeveY + sleeveSize / 2f

    for (i in 3 downTo 1) {
        val f = i / 3f
        canvas.drawCircle(
            discCx, discCy + 18f * f, discR + 10f * f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, if (isLight) 0.09f else 0.22f) },
        )
    }
    canvas.drawCircle(discCx, discCy, discR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 17, 19) })
    canvas.drawCircle(
        discCx, discCy, discR,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(80, 76, 74); style = Paint.Style.STROKE; strokeWidth = 2f },
    )
    var r = 88f
    val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
    while (r < discR - 10f) {
        groovePaint.color = withAlpha(Color.rgb(255, 248, 240), if ((r.toInt() / 9) % 2 == 0) 0.13f else 0.05f)
        canvas.drawCircle(discCx, discCy, r, groovePaint)
        r += 9f
    }
    canvas.drawArc(
        RectF(discCx - (discR - 16f), discCy - (discR - 16f), discCx + (discR - 16f), discCy + (discR - 16f)),
        -64f, 48f, false,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.rgb(255, 250, 244), 0.20f); style = Paint.Style.STROKE; strokeWidth = 14f },
    )
    canvas.drawCircle(discCx, discCy, 74f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent })
    canvas.drawCircle(
        discCx, discCy, 62f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.WHITE, 0.34f); style = Paint.Style.STROKE; strokeWidth = 1.5f },
    )
    canvas.drawCircle(discCx, discCy, 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })

    drawCoverWithShadow(
        canvas, covers.getOrNull(0), sleeveX, sleeveY, sleeveSize, 20f, palette,
        shadowAlpha = if (isLight) 0.28f else 0.62f,
        shadowRadius = 40f, shadowDy = 24f,
        borderColor = if (isLight) withAlpha(ink, 0.10f) else withAlpha(Color.WHITE, 0.18f),
    )

    val topAlbum = stats.topAlbums.firstOrNull()
    if (topAlbum != null) {
        drawTextTop(
            canvas, "#1 ÁLBUM · ${topAlbum.plays} PLAYS", STORY_W / 2f, 720f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe; typeface = fontMonoBold; textSize = 19f; textAlign = Paint.Align.CENTER },
        )
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 44f; textAlign = Paint.Align.CENTER }
        drawTextTop(canvas, ellipsize(topAlbum.album, pTitle, STORY_W - 160f), STORY_W / 2f, 752f, pTitle)
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyMed; textSize = 28f; textAlign = Paint.Align.CENTER }
        drawTextTop(canvas, ellipsize(topAlbum.artist, pSub, STORY_W - 160f), STORY_W / 2f, 808f, pSub)
    } else {
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 42f; textAlign = Paint.Align.CENTER }
        drawTextTop(canvas, "Meu resumo no Sarau", STORY_W / 2f, 756f, pTitle)
    }

    val kpis = listOf(
        "TEMPO" to formatWrappedHoursMins(stats.totalListenedMs),
        "PLAYS" to stats.totalPlays.toString(),
        "ÁLBUNS" to stats.uniqueAlbums.toString(),
        "PICO" to (stats.peakHour?.let { "${"%02d".format(it)}h" } ?: "—"),
    )
    val gap = 18f
    val pillW = (STORY_W - 160f - gap * 3f) / 4f
    val pillY = 868f
    val pillH = 108f
    val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isLight) withAlpha(ink, 0.05f) else withAlpha(Color.WHITE, 0.06f) }
    val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; style = Paint.Style.STROKE; strokeWidth = 1.5f }
    val pKL = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMonoBold; textSize = 17f; textAlign = Paint.Align.CENTER }
    val pKV = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 30f; textAlign = Paint.Align.CENTER }
    kpis.forEachIndexed { idx, (label, value) ->
        val px = 80f + idx * (pillW + gap)
        val rect = RectF(px, pillY, px + pillW, pillY + pillH)
        canvas.drawRoundRect(rect, 20f, 20f, pillBg)
        canvas.drawRoundRect(rect, 20f, 20f, pillBorder)
        drawTextTop(canvas, label, px + pillW / 2f, pillY + 20f, pKL)
        drawTextTop(canvas, ellipsize(value, pKV, pillW - 14f), px + pillW / 2f, pillY + 52f, pKV)
    }

    val hasExtras = opts.showHourChart || (opts.showGenres && stats.topGenres.isNotEmpty())
    drawRankingBlock(
        canvas, stats, covers, palette, opts.focus,
        80f, 1018f, STORY_W - 160f, if (hasExtras) 442f else 580f,
        ink, muted, subtle, accentSafe, isLight, stacked = false,
    )

    if (hasExtras) {
        canvas.drawLine(80f, 1468f, STORY_W - 80f, 1468f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })
        val inactive = if (isLight) withAlpha(ink, 0.09f) else withAlpha(Color.WHITE, 0.10f)
        val pillFill = if (isLight) withAlpha(ink, 0.05f) else withAlpha(Color.WHITE, 0.07f)
        when {
            opts.showHourChart && opts.showGenres && stats.topGenres.isNotEmpty() -> {
                drawHourHistogram(canvas, stats, 80f, 1490f, STORY_W - 160f, 104f, accentSafe, inactive, subtle)
                drawGenresRow(canvas, stats, 80f, 1610f, STORY_W - 160f, pillFill, line, muted, accentSafe, 4, true)
            }
            opts.showHourChart -> {
                drawHourHistogram(canvas, stats, 80f, 1502f, STORY_W - 160f, 126f, accentSafe, inactive, subtle)
            }
            else -> {
                drawGenresRow(canvas, stats, 80f, 1540f, STORY_W - 160f, pillFill, line, muted, accentSafe, 4, true)
            }
        }
    }

    drawSarauWordmarkCanvas(canvas, STORY_W / 2f, 1715f, 42f, ink, accentSafe, "center")
}

// ============================================================================
// 2. POSTER EDITORIAL SUÍÇO (default Light, supports Dark!)
// ============================================================================
private fun renderPosterWrapped(
    canvas: Canvas,
    stats: ListeningStats,
    periodLabel: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val paper = if (isLight) Color.rgb(243, 238, 229) else Color.rgb(17, 16, 18)
    val ink = if (isLight) Color.rgb(20, 18, 19) else Color.rgb(245, 241, 234)
    val muted = if (isLight) Color.rgb(96, 89, 82) else withAlpha(ink, 0.62f)
    val subtle = if (isLight) withAlpha(ink, 0.48f) else withAlpha(ink, 0.46f)
    val line = withAlpha(ink, 0.19f)
    val border = withAlpha(ink, 0.24f)
    val strongLine = withAlpha(ink, 0.74f)
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent

    canvas.drawColor(paper)

    val mx = 68f
    val myTop = 170f
    val myBot = 1750f
    val innerX = mx + 34f
    val innerW = STORY_W - innerX * 2f

    canvas.drawRect(mx, myTop, STORY_W - mx, myBot, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = border; style = Paint.Style.STROKE; strokeWidth = 2f })

    val pH = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMonoBold; textSize = 19f }
    drawTextTop(canvas, "SARAU WRAPPED · EDIÇÃO", innerX, myTop + 24f, pH)
    drawTextTop(canvas, periodLabel.uppercase(Locale.getDefault()), STORY_W - innerX, myTop + 24f, Paint(pH).apply { color = ink; textAlign = Paint.Align.RIGHT })
    canvas.drawLine(mx, 236f, STORY_W - mx, 236f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })

    val covSize = 400f
    drawCoverWithShadow(
        canvas, covers.getOrNull(0), innerX, 266f, covSize, 4f, palette,
        shadowAlpha = if (isLight) 0.14f else 0.45f, shadowRadius = 22f, shadowDy = 10f,
        borderColor = withAlpha(ink, 0.14f),
    )

    val rx = innerX + covSize + 36f
    val rw = innerW - covSize - 36f
    drawTextTop(canvas, "TEMPO TOTAL", rx, 270f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMonoBold; textSize = 18f })
    val pBigTime = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 62f }
    drawTextTop(canvas, ellipsize(formatWrappedHoursMins(stats.totalListenedMs), pBigTime, rw), rx, 298f, pBigTime)

    val statsGrid = listOf(
        "PLAYS" to stats.totalPlays.toString(),
        "ÁLBUNS" to stats.uniqueAlbums.toString(),
        "ARTISTAS" to stats.uniqueArtists.toString(),
        "PICO" to (stats.peakHour?.let { "${"%02d".format(it)}h" } ?: "—"),
    )
    val cellW = rw / 2f
    val pGK = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMonoBold; textSize = 16f }
    val pGV = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 32f }
    statsGrid.forEachIndexed { i, (k, v) ->
        val gx = rx + (i % 2) * cellW
        val gy = 398f + (i / 2) * 72f
        drawTextTop(canvas, k, gx, gy, pGK)
        drawTextTop(canvas, ellipsize(v, pGV, cellW - 10f), gx, gy + 22f, pGV)
    }

    stats.topAlbums.firstOrNull()?.let { alb ->
        drawTextTop(canvas, "#1 MAIS OUVIDO", rx, 558f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe; typeface = fontMonoBold; textSize = 16f })
        val pTop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontBodyBold; textSize = 22f }
        drawTextTop(canvas, ellipsize("${alb.album} — ${alb.artist}", pTop, rw), rx, 582f, pTop)
    }

    val swStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(ink, 0.22f); style = Paint.Style.STROKE; strokeWidth = 1f }
    palette.swatches.forEachIndexed { i, sw ->
        val sx = rx + i * 42f
        canvas.drawRect(sx, 632f, sx + 32f, 658f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sw })
        if (isLight && luminance(sw) > 225.0) {
            canvas.drawRect(sx, 632f, sx + 32f, 658f, swStroke)
        }
    }

    canvas.drawLine(innerX, 696f, STORY_W - innerX, 696f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = strongLine; strokeWidth = 3f })

    val hasExtras = opts.showHourChart || (opts.showGenres && stats.topGenres.isNotEmpty())
    drawRankingBlock(
        canvas, stats, covers, palette, opts.focus,
        innerX, 724f, innerW, if (hasExtras) 510f else 880f,
        ink, muted, subtle, accentSafe, isLight, stacked = false,
    )

    if (hasExtras) {
        canvas.drawLine(innerX, 1264f, STORY_W - innerX, 1264f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })
        var curY = 1292f
        if (opts.showGenres && stats.topGenres.isNotEmpty()) {
            drawTextTop(canvas, "GÊNEROS DOMINANTES", innerX, curY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMonoBold; textSize = 17f })
            drawGenresRow(canvas, stats, innerX, curY + 30f, innerW, withAlpha(ink, 0.06f), line, ink, accentSafe, 4, false)
            curY += 100f
        }
        if (opts.showHourChart) {
            drawTextTop(canvas, "RITMO DE ESCUTA (24H)", innerX, curY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMonoBold; textSize = 17f })
            drawHourHistogram(canvas, stats, innerX, curY + 32f, innerW, max(120f, 1624f - (curY + 32f)), accentSafe, withAlpha(ink, 0.11f), subtle)
        }
    }

    canvas.drawLine(mx, 1666f, STORY_W - mx, 1666f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })
    drawSarauWordmarkCanvas(canvas, innerX, 1690f, 36f, ink, accentSafe, "left")
    drawTextMidY(
        canvas, "SELF-HOSTED · LOSSLESS", STORY_W - innerX, 1708f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontMono; textSize = 18f; textAlign = Paint.Align.RIGHT },
    )
}

// ============================================================================
// 3. VIDRO ATMOSFÉRICO
// ============================================================================
private fun renderGlassWrapped(
    canvas: Canvas,
    stats: ListeningStats,
    periodLabel: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent
    val ink = if (isLight) Color.rgb(21, 19, 20) else Color.rgb(252, 249, 244)
    val muted = if (isLight) withAlpha(ink, 0.70f) else withAlpha(Color.rgb(245, 238, 230), 0.80f)
    val subtle = if (isLight) withAlpha(ink, 0.52f) else withAlpha(Color.rgb(245, 238, 230), 0.56f)
    val line = if (isLight) withAlpha(ink, 0.14f) else withAlpha(Color.WHITE, 0.20f)

    val heroCover = covers.getOrNull(0)
    if (heroCover != null) {
        val blurred = fastBlurBitmap(heroCover, 135, 240, 10)
        canvas.drawBitmap(blurred, Rect(0, 0, blurred.width, blurred.height), RectF(0f, 0f, STORY_W, STORY_H), Paint(Paint.FILTER_BITMAP_FLAG))
        blurred.recycle()
    } else {
        canvas.drawRect(
            0f, 0f, STORY_W, STORY_H,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, STORY_W, STORY_H,
                    withAlpha(palette.accent, 0.72f),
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

    canvas.drawRect(
        0f, 0f, STORY_W, STORY_H,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                STORY_W / 2f, STORY_H * 0.48f, 1120f,
                intArrayOf(
                    if (isLight) withAlpha(Color.rgb(255, 252, 248), 0.10f) else Color.TRANSPARENT,
                    if (isLight) withAlpha(Color.rgb(220, 210, 198), 0.52f) else withAlpha(Color.rgb(8, 7, 9), 0.58f),
                ),
                floatArrayOf(0.18f, 1f),
                Shader.TileMode.CLAMP,
            )
        },
    )

    val cardX = 76f
    val cardY = 188f
    val cardW = STORY_W - 152f
    val cardH = 1470f
    val padX = cardX + 46f
    val contentW = cardW - 92f
    val cardRect = RectF(cardX, cardY, cardX + cardW, cardY + cardH)

    for (i in 4 downTo 1) {
        val f = i / 4f
        val sr = RectF(cardX - 18f * f, cardY + 26f * f, cardX + cardW + 18f * f, cardY + cardH + 32f * f)
        canvas.drawRoundRect(
            sr, 48f + 10f * f, 48f + 10f * f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, if (isLight) 0.05f else 0.14f) },
        )
    }
    canvas.drawRoundRect(
        cardRect, 48f, 48f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) withAlpha(Color.rgb(250, 246, 240), 0.66f) else withAlpha(Color.rgb(18, 15, 16), 0.56f)
        },
    )
    canvas.drawRoundRect(
        cardRect, 48f, 48f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) withAlpha(ink, 0.16f) else withAlpha(Color.WHITE, 0.28f)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        },
    )

    drawTextTop(
        canvas, "SARAU WRAPPED  ·  ${periodLabel.uppercase(Locale.getDefault())}", STORY_W / 2f, 232f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSafe; typeface = fontMonoBold; textSize = 20f; textAlign = Paint.Align.CENTER },
    )

    // 3-cover overlapping podium
    val count = min(3, stats.topAlbums.size)
    val podiumY = 450f
    when {
        count >= 3 -> {
            drawCoverWithShadow(canvas, covers.getOrNull(1), STORY_W / 2f - 330f, podiumY - 110f, 240f, 24f, palette, if (isLight) 0.22f else 0.45f, 24f, 14f, line)
            drawCoverWithShadow(canvas, covers.getOrNull(2), STORY_W / 2f + 90f, podiumY - 110f, 240f, 24f, palette, if (isLight) 0.22f else 0.45f, 24f, 14f, line)
            drawCoverWithShadow(canvas, covers.getOrNull(0), STORY_W / 2f - 160f, podiumY - 160f, 320f, 28f, palette, if (isLight) 0.28f else 0.56f, 36f, 20f, line)
        }
        count == 2 -> {
            drawCoverWithShadow(canvas, covers.getOrNull(1), STORY_W / 2f - 20f, podiumY - 125f, 260f, 24f, palette, if (isLight) 0.22f else 0.45f, 24f, 14f, line)
            drawCoverWithShadow(canvas, covers.getOrNull(0), STORY_W / 2f - 250f, podiumY - 155f, 310f, 28f, palette, if (isLight) 0.28f else 0.56f, 36f, 20f, line)
        }
        else -> {
            drawCoverWithShadow(canvas, covers.getOrNull(0), STORY_W / 2f - 160f, podiumY - 160f, 320f, 28f, palette, if (isLight) 0.28f else 0.56f, 36f, 20f, line)
        }
    }

    stats.topAlbums.firstOrNull()?.let { alb ->
        val pT = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 38f; textAlign = Paint.Align.CENTER }
        drawTextTop(canvas, ellipsize(alb.album, pT, contentW), STORY_W / 2f, 650f, pT)
        val pS = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyMed; textSize = 25f; textAlign = Paint.Align.CENTER }
        drawTextTop(canvas, ellipsize("${alb.artist} · ${alb.plays} plays", pS, contentW), STORY_W / 2f, 698f, pS)
    }

    val kpis = listOf(
        "TEMPO" to formatWrappedHoursMins(stats.totalListenedMs),
        "PLAYS" to stats.totalPlays.toString(),
        "ÁLBUNS" to stats.uniqueAlbums.toString(),
        "PICO" to (stats.peakHour?.let { "${"%02d".format(it)}h" } ?: "—"),
    )
    val gap = 14f
    val pillW = (contentW - gap * 3f) / 4f
    val pillY = 758f
    val pillH = 94f
    val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isLight) withAlpha(ink, 0.06f) else withAlpha(Color.WHITE, 0.09f) }
    val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; style = Paint.Style.STROKE; strokeWidth = 1.5f }
    val pKL = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMonoBold; textSize = 15f; textAlign = Paint.Align.CENTER }
    val pKV = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 28f; textAlign = Paint.Align.CENTER }
    kpis.forEachIndexed { i, (label, value) ->
        val px = padX + i * (pillW + gap)
        val rect = RectF(px, pillY, px + pillW, pillY + pillH)
        canvas.drawRoundRect(rect, 20f, 20f, pillBg)
        canvas.drawRoundRect(rect, 20f, 20f, pillBorder)
        drawTextTop(canvas, label, px + pillW / 2f, pillY + 18f, pKL)
        drawTextTop(canvas, ellipsize(value, pKV, pillW - 12f), px + pillW / 2f, pillY + 46f, pKV)
    }

    val hasExtras = opts.showHourChart || (opts.showGenres && stats.topGenres.isNotEmpty())
    drawRankingBlock(
        canvas, stats, covers, palette, opts.focus,
        padX, 888f, contentW, if (hasExtras) 482f else 700f,
        ink, muted, subtle, accentSafe, isLight, stacked = false,
    )

    if (hasExtras) {
        canvas.drawLine(padX, 1392f, padX + contentW, 1392f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 1.5f })
        if (opts.showHourChart) {
            drawHourHistogram(
                canvas, stats, padX, 1420f, contentW, 106f, accentSafe,
                if (isLight) withAlpha(ink, 0.12f) else withAlpha(Color.WHITE, 0.18f), subtle,
            )
        }
        if (opts.showGenres && stats.topGenres.isNotEmpty()) {
            drawGenresRow(
                canvas, stats, padX, if (opts.showHourChart) 1554f else 1492f, contentW,
                if (isLight) withAlpha(ink, 0.06f) else withAlpha(Color.WHITE, 0.10f), line, ink, accentSafe, 4, true,
            )
        }
    }

    drawSarauWordmarkCanvas(canvas, STORY_W / 2f, 1712f, 42f, ink, accentSafe, "center")
}

// ============================================================================
// 4. ENCARTE OBI
// ============================================================================
private fun renderObiWrapped(
    canvas: Canvas,
    stats: ListeningStats,
    periodLabel: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
) {
    val isLight = opts.theme == StoryTheme.LIGHT
    val accentSafe = if (isLight) darkenForLight(palette.accent, 134.0) else palette.accent
    val bg = if (isLight) Color.rgb(244, 239, 230) else Color.rgb(12, 11, 12)
    val ink = if (isLight) Color.rgb(21, 19, 20) else Color.rgb(252, 248, 242)
    val muted = if (isLight) withAlpha(ink, 0.66f) else withAlpha(Color.rgb(242, 236, 228), 0.78f)
    val subtle = if (isLight) withAlpha(ink, 0.44f) else withAlpha(Color.rgb(240, 236, 228), 0.44f)
    val line = if (isLight) withAlpha(ink, 0.14f) else withAlpha(Color.WHITE, 0.16f)

    canvas.drawColor(bg)
    drawRadialGlow(canvas, 820f, 420f, 740f, palette.accent, if (isLight) 0.16f else 0.34f)

    val obiX = 72f
    val obiW = 118f
    val obiTop = 190f
    val obiBot = 1730f
    canvas.drawRoundRect(RectF(obiX, obiTop, obiX + obiW, obiBot), 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent })

    val obiInk = contrastInk(palette.accent)
    val obiMuted = withAlpha(obiInk, 0.42f)
    val stripLabel = "SARAU WRAPPED  ·  ${periodLabel.uppercase(Locale.getDefault())}  ·  ${stats.totalPlays} PLAYS"

    canvas.save()
    canvas.translate(obiX + obiW / 2f, obiTop + (1580f - obiTop) / 2f)
    canvas.rotate(-90f)
    drawTextMidY(
        canvas, stripLabel, 0f, 0f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiInk; typeface = fontMonoBold; textSize = 22f; textAlign = Paint.Align.CENTER },
    )
    canvas.restore()

    canvas.drawLine(obiX + 24f, 1580f, obiX + obiW - 24f, 1580f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiMuted; strokeWidth = 2f })
    drawTextMidY(
        canvas, "WRP", obiX + obiW / 2f, 1638f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiInk; typeface = fontDisplayBold; textSize = 32f; textAlign = Paint.Align.CENTER },
    )
    val totalCompact = if (stats.totalListenedMs >= 3_600_000L) {
        "${max(1L, (stats.totalListenedMs / 3_600_000.0).roundToInt().toLong())}H"
    } else {
        "${max(1L, (stats.totalListenedMs / 60_000.0).roundToInt().toLong())}M"
    }
    drawTextMidY(
        canvas, totalCompact, obiX + obiW / 2f, 1686f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obiInk; typeface = fontMonoBold; textSize = 22f; textAlign = Paint.Align.CENTER },
    )

    val rx = 236f
    val rw = STORY_W - rx - 72f
    val covSize = 350f
    drawCoverWithShadow(
        canvas, covers.getOrNull(0), rx, obiTop, covSize, 20f, palette,
        shadowAlpha = if (isLight) 0.24f else 0.60f, shadowRadius = 38f, shadowDy = 22f,
        borderColor = if (isLight) withAlpha(ink, 0.12f) else withAlpha(Color.WHITE, 0.16f),
    )

    val kx = rx + covSize + 32f
    val kw = rw - covSize - 32f
    val pSK = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMonoBold; textSize = 16f }
    val pSV = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontDisplayBold; textSize = 44f }

    drawTextTop(canvas, "TEMPO", kx, obiTop + 8f, pSK)
    drawTextTop(canvas, ellipsize(formatWrappedHoursMins(stats.totalListenedMs), pSV, kw), kx, obiTop + 32f, pSV)

    drawTextTop(canvas, "PLAYS", kx, obiTop + 104f, pSK)
    drawTextTop(canvas, stats.totalPlays.toString(), kx, obiTop + 128f, Paint(pSV).apply { color = accentSafe })

    drawTextTop(canvas, "ÁLBUNS · PICO", kx, obiTop + 200f, pSK)
    val peakText = stats.peakHour?.let { "${"%02d".format(it)}h" } ?: "—"
    drawTextTop(canvas, "${stats.uniqueAlbums} · $peakText", kx, obiTop + 224f, Paint(pSV).apply { textSize = 28f })

    stats.topAlbums.firstOrNull()?.let { alb ->
        drawTextTop(canvas, "#1 ÁLBUM", kx, obiTop + 282f, Paint(pSK).apply { textSize = 15f })
        val pAT = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = fontBodyBold; textSize = 21f }
        val pAA = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; typeface = fontBodyReg; textSize = 18f }
        drawTextTop(canvas, ellipsize(alb.album, pAT, kw), kx, obiTop + 304f, pAT)
        drawTextTop(canvas, ellipsize(alb.artist, pAA, kw), kx, obiTop + 332f, pAA)
    }

    val swW = (rw - 36f) / 4f
    palette.swatches.forEachIndexed { i, sw ->
        val sx = rx + i * (swW + 12f)
        canvas.drawRoundRect(RectF(sx, 582f, sx + swW, 600f), 9f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sw })
    }

    canvas.drawLine(rx, 636f, rx + rw, 636f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })

    val hasExtras = opts.showHourChart || (opts.showGenres && stats.topGenres.isNotEmpty())
    drawRankingBlock(
        canvas, stats, covers, palette, opts.focus,
        rx, 660f, rw, if (hasExtras) 690f else 940f,
        ink, muted, subtle, accentSafe, isLight, stacked = true,
    )

    if (hasExtras) {
        canvas.drawLine(rx, 1368f, rx + rw, 1368f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })
        if (opts.showHourChart) {
            drawHourHistogram(
                canvas, stats, rx, 1394f, rw, 122f, accentSafe,
                if (isLight) withAlpha(ink, 0.09f) else withAlpha(Color.WHITE, 0.10f), subtle,
            )
        }
        if (opts.showGenres && stats.topGenres.isNotEmpty()) {
            drawGenresRow(
                canvas, stats, rx, if (opts.showHourChart) 1546f else 1456f, rw,
                if (isLight) withAlpha(ink, 0.05f) else withAlpha(Color.WHITE, 0.07f), line, muted, accentSafe, 3, false,
            )
        }
    }

    canvas.drawLine(rx, 1656f, rx + rw, 1656f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; strokeWidth = 2f })
    drawSarauWordmarkCanvas(canvas, rx, 1678f, 40f, ink, accentSafe, "left")
    val topGenre = stats.topGenres.firstOrNull()?.genre?.uppercase(Locale.getDefault()) ?: "LOSSLESS"
    val pG = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subtle; typeface = fontMonoBold; textSize = 19f; textAlign = Paint.Align.RIGHT }
    drawTextMidY(canvas, ellipsize(topGenre, pG, rw - 240f), rx + rw, 1698f, pG)
}

suspend fun shareWrappedStoryCard(
    context: Context,
    stats: ListeningStats,
    periodLabel: String,
    fileSuffix: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
) {
    val file = withContext(Dispatchers.IO) {
        val bmp = renderWrappedStoryBitmap(stats, periodLabel, covers, palette, opts, previewScale = 1f)
        val outDir = File(context.cacheDir, "wrapped").apply { mkdirs() }
        val outFile = File(outDir, wrappedFilename(fileSuffix, opts.style))
        FileOutputStream(outFile).use { stream ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bmp.recycle()
        outFile
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "Meu Sarau Wrapped — $periodLabel")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartilhar Sarau Wrapped"))
}

suspend fun saveWrappedStoryToGallery(
    context: Context,
    stats: ListeningStats,
    periodLabel: String,
    fileSuffix: String,
    covers: List<Bitmap?>,
    palette: StoryPalette,
    opts: WrappedCardOptions,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val bmp = renderWrappedStoryBitmap(stats, periodLabel, covers, palette, opts, previewScale = 1f)
        val filename = wrappedFilename(fileSuffix, opts.style)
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
fun WrappedShareSheet(
    api: SarauApi,
    config: SarauConfig,
    stats: ListeningStats,
    periodLabel: String,
    fileSuffix: String,
    onDismiss: () -> Unit,
) {
    val colors = LocalSarauColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var style by remember { mutableStateOf(StoryStyle.VINYL) }
    var theme by remember { mutableStateOf(StoryTheme.DARK) }
    var themeTouched by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf(WrappedFocus.ALL) }
    var showHourChart by remember { mutableStateOf(true) }
    var showGenres by remember { mutableStateOf(true) }

    var covers by remember(fileSuffix) { mutableStateOf<List<Bitmap?>>(emptyList()) }
    var palette by remember(fileSuffix) { mutableStateOf(StoryPalette(FALLBACK_ACCENT, FALLBACK_SWATCHES)) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val coverKey = remember(stats) {
        stats.topAlbums.take(5).joinToString("|") { it.coverArtId.orEmpty() }
    }

    LaunchedEffect(coverKey) {
        val loaded = withContext(Dispatchers.IO) {
            coroutineScope {
                stats.topAlbums.take(5).mapIndexed { idx, alb ->
                    async {
                        val cid = alb.coverArtId ?: return@async null
                        val size = if (idx == 0) 1000 else 360
                        runCatching {
                            api.fetchCoverBytes(config, cid, size)?.let {
                                BitmapFactory.decodeByteArray(it, 0, it.size)
                            }
                        }.getOrNull()
                    }
                }.awaitAll()
            }
        }
        covers = loaded
        palette = withContext(Dispatchers.Default) { extractStoryPalette(loaded.firstOrNull()) }
    }

    LaunchedEffect(stats, periodLabel, covers, palette, style, theme, focus, showHourChart, showGenres) {
        val next = withContext(Dispatchers.Default) {
            renderWrappedStoryBitmap(
                stats = stats,
                periodLabel = periodLabel,
                covers = covers,
                palette = palette,
                opts = WrappedCardOptions(style, theme, focus, showHourChart, showGenres),
                previewScale = 0.5f,
            )
        }
        previewBitmap = next
    }

    DisposableEffect(Unit) {
        onDispose {
            covers.forEach { it?.recycle() }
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
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Sarau Wrapped",
                    color = colors.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "$periodLabel · 1080×1920 Stories 9:16",
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                            contentDescription = "Prévia do Wrapped",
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

            // Focus Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WrappedFocus.entries.forEach { entry ->
                    val selected = focus == entry
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.bg.copy(alpha = 0.55f))
                            .border(
                                1.dp,
                                if (selected) colors.accent.copy(alpha = 0.6f) else colors.border.copy(alpha = 0.4f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { focus = entry }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            entry.label,
                            color = if (selected) colors.accentStrong else colors.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            // Extra toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WrappedToggleChip(
                    label = "Ritmo 24h",
                    checked = showHourChart,
                    onClick = { showHourChart = !showHourChart },
                    modifier = Modifier.weight(1f),
                )
                WrappedToggleChip(
                    label = "Gêneros",
                    checked = showGenres,
                    onClick = { showGenres = !showGenres },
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
                        val opts = WrappedCardOptions(style, theme, focus, showHourChart, showGenres)
                        scope.launch {
                            val ok = saveWrappedStoryToGallery(context, stats, periodLabel, fileSuffix, covers, palette, opts)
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
                        val opts = WrappedCardOptions(style, theme, focus, showHourChart, showGenres)
                        scope.launch {
                            runCatching { shareWrappedStoryCard(context, stats, periodLabel, fileSuffix, covers, palette, opts) }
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
private fun WrappedToggleChip(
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
