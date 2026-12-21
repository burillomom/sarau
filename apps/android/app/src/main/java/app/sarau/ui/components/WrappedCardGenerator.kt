package app.sarau.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import app.sarau.data.SarauApi
import app.sarau.data.SarauConfig
import app.sarau.model.ListeningStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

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

private fun formatHoursMinsCard(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h <= 0L) "${m} min" else "${h}h ${m}m"
}

private fun sampleDominantColor(bitmap: Bitmap?): Int {
    val fallback = Color.rgb(245, 185, 66)
    if (bitmap == null) return fallback
    return runCatching {
        val tiny = Bitmap.createScaledBitmap(bitmap, 20, 20, true)
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var wSum = 0.0
        for (y in 0 until 20) {
            for (x in 0 until 20) {
                val px = tiny.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                val sat = if (max == 0) 0.0 else (max - min).toDouble() / max
                val lum = (r + g + b) / 3.0
                if (lum < 28 || lum > 235) continue
                val w = 0.25 + sat * 2.5
                rSum += r * w
                gSum += g * w
                bSum += b * w
                wSum += w
            }
        }
        tiny.recycle()
        if (wSum < 1.0) fallback
        else Color.rgb((rSum / wSum).toInt(), (gSum / wSum).toInt(), (bSum / wSum).toInt())
    }.getOrDefault(fallback)
}

private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var s = text
    while (s.length > 1 && paint.measureText("$s…") > maxWidth) {
        s = s.dropLast(1)
    }
    return "$s…"
}

suspend fun shareMonthlyWrappedCard(
    context: Context,
    api: SarauApi,
    config: SarauConfig,
    stats: ListeningStats,
    periodLabel: String,
    fileSuffix: String,
) {
    val file = withContext(Dispatchers.IO) {
        val topAlbum = stats.topAlbums.firstOrNull()
        val coverBytes = topAlbum?.coverArtId?.let { api.fetchCoverBytes(config, it, 600) }
        val coverBitmap = coverBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        val accent = sampleDominantColor(coverBitmap)
        val ar = Color.red(accent)
        val ag = Color.green(accent)
        val ab = Color.blue(accent)

        val width = 1080
        val height = 1600
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Base gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(Color.rgb(16, 16, 20), Color.rgb(11, 11, 14), Color.rgb(8, 8, 10)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Cover ambient glows
        val glow1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.5f, 420f, 620f,
                intArrayOf(Color.argb(108, ar, ag, ab), Color.argb(26, ar, ag, ab), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow1)

        val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                180f, 1480f, 520f,
                intArrayOf(Color.argb(46, ar, ag, ab), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow2)

        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val sansReg = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

        // Header
        val pHeaderLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            typeface = sansBold
            textSize = 26f
        }
        canvas.drawText("SARAU WRAPPED", 76f, 98f, pHeaderLeft)

        val pHeaderRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(160, 255, 255, 255)
            typeface = monoBold
            textSize = 24f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(periodLabel.uppercase(), width - 76f, 98f, pHeaderRight)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(28, 255, 255, 255)
            strokeWidth = 2f
        }
        canvas.drawLine(76f, 126f, width - 76f, 126f, linePaint)

        // #1 Cover art
        val artSize = 460f
        val artX = (width - artSize) / 2f
        val artY = 178f
        val artRect = RectF(artX, artY, artX + artSize, artY + artSize)
        val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 28, 34)
        }
        canvas.drawRoundRect(artRect, 28f, 28f, placeholderPaint)

        if (coverBitmap != null) {
            val scaled = Bitmap.createScaledBitmap(coverBitmap, artSize.toInt(), artSize.toInt(), true)
            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            canvas.save()
            canvas.translate(artX, artY)
            canvas.drawRoundRect(RectF(0f, 0f, artSize, artSize), 28f, 28f, artPaint)
            canvas.restore()
            scaled.recycle()
            coverBitmap.recycle()
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(36, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(artRect, 28f, 28f, borderPaint)

        // Hero caption
        val pCenterAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            typeface = monoBold
            textSize = 20f
            textAlign = Paint.Align.CENTER
        }
        val pCenterTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 245, 247)
            typeface = sansBold
            textSize = 44f
            textAlign = Paint.Align.CENTER
        }
        val pCenterSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 255, 255, 255)
            typeface = sansReg
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        if (topAlbum != null) {
            canvas.drawText("ÁLBUM #1 · ${topAlbum.plays} PLAYS", width / 2f, 692f, pCenterAccent)
            canvas.drawText(ellipsize(topAlbum.album, pCenterTitle, width - 152f), width / 2f, 748f, pCenterTitle)
            canvas.drawText(ellipsize(topAlbum.artist, pCenterSub, width - 152f), width / 2f, 792f, pCenterSub)
        } else {
            canvas.drawText("Meu resumo no Sarau", width / 2f, 738f, pCenterTitle)
        }

        // 4 KPI pills
        val kpis = listOf(
            "TEMPO" to formatHoursMinsCard(stats.totalListenedMs),
            "PLAYS" to stats.totalPlays.toString(),
            "ÁLBUNS" to stats.uniqueAlbums.toString(),
            "PICO" to (stats.peakHour?.let { "${"%02d".format(it)}h" } ?: "—"),
        )
        val gap = 20f
        val pillW = (width - 152f - gap * 3) / 4f
        val pillY = 838f
        val pillH = 112f
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(16, 255, 255, 255) }
        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(26, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        val pKpiLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(132, 255, 255, 255)
            typeface = monoBold
            textSize = 18f
            textAlign = Paint.Align.CENTER
        }
        val pKpiVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = sansBold
            textSize = 32f
            textAlign = Paint.Align.CENTER
        }
        kpis.forEachIndexed { idx, (label, value) ->
            val px = 76f + idx * (pillW + gap)
            val rect = RectF(px, pillY, px + pillW, pillY + pillH)
            canvas.drawRoundRect(rect, 20f, 20f, pillBg)
            canvas.drawRoundRect(rect, 20f, 20f, pillBorder)
            canvas.drawText(label, px + pillW / 2f, pillY + 38f, pKpiLabel)
            canvas.drawText(value, px + pillW / 2f, pillY + 84f, pKpiVal)
        }

        // Top 5 Albums & Top 5 Artists
        val listY = 1020f
        val colW = (width - 152f - 52f) / 2f
        val leftX = 76f
        val rightX = 76f + colW + 52f

        val pSection = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            typeface = monoBold
            textSize = 20f
        }
        canvas.drawText("TOP 5 ÁLBUNS", leftX, listY, pSection)
        canvas.drawText("TOP 5 ARTISTAS", rightX, listY, pSection)

        val pRank = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(92, 255, 255, 255)
            typeface = monoBold
            textSize = 26f
        }
        val pRowTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 245, 247)
            typeface = sansBold
            textSize = 25f
        }
        val pRowSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 255, 255, 255)
            typeface = sansReg
            textSize = 19f
        }

        stats.topAlbums.take(5).forEachIndexed { idx, alb ->
            val y = listY + 58f + idx * 74f
            canvas.drawText("${idx + 1}", leftX, y, pRank)
            canvas.drawText(ellipsize(alb.album, pRowTitle, colW - 44f), leftX + 36f, y - 4f, pRowTitle)
            canvas.drawText(ellipsize("${alb.artist} · ${alb.plays} plays", pRowSub, colW - 44f), leftX + 36f, y + 22f, pRowSub)
        }

        stats.topArtists.take(5).forEachIndexed { idx, art ->
            val y = listY + 58f + idx * 74f
            canvas.drawText("${idx + 1}", rightX, y, pRank)
            canvas.drawText(ellipsize(art.artist, pRowTitle, colW - 44f), rightX + 36f, y - 4f, pRowTitle)
            canvas.drawText("${art.plays} plays · ${formatHoursMinsCard(art.listenedMs)}", rightX + 36f, y + 22f, pRowSub)
        }

        // Footer
        canvas.drawLine(76f, 1474f, width - 76f, 1474f, linePaint)
        val pBrand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 245, 247)
            typeface = sansBold
            textSize = 42f
        }
        canvas.drawText("sarau", 76f, 1540f, pBrand)
        val brandW = pBrand.measureText("sarau")
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawRect(76f + brandW + 6f, 1524f, 76f + brandW + 20f, 1538f, dotPaint)

        val pFooterRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(122, 255, 255, 255)
            typeface = monoBold
            textSize = 20f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("SELF-HOSTED · LOSSLESS", width - 76f, 1536f, pFooterRight)

        val outDir = File(context.cacheDir, "wrapped").apply { mkdirs() }
        val outFile = File(outDir, "sarau-wrapped-$fileSuffix.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
        outFile
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "Meu Sarau Wrapped — $periodLabel")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Compartilhar Sarau Wrapped"))
}
