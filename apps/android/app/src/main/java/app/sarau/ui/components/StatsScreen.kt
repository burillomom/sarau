package app.sarau.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.model.ListeningStats
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.theme.LocalSarauColors
import app.sarau.ui.theme.SarauColors
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.util.Calendar

private fun formatHoursMins(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h <= 0L) "${m}m" else "${h}h ${m}m"
}

@Composable
fun StatsScreen(
    container: SarauAppContainer,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val colors = LocalSarauColors.current
    val cfg = container.config.value
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultMonth = remember {
        val cal = Calendar.getInstance()
        "%04d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
    }
    var range by remember { mutableStateOf("30d") }
    var months by remember { mutableStateOf(listOf(defaultMonth)) }
    var selectedMonth by remember { mutableStateOf(defaultMonth) }
    var stats by remember { mutableStateOf<ListeningStats?>(null) }
    var sharing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cfg.hubUrl) {
        runCatching { container.api.getStatsMonths(cfg) }
            .onSuccess { list ->
                if (list.isNotEmpty()) {
                    months = list
                    if (selectedMonth !in list) selectedMonth = list.first()
                }
            }
    }

    LaunchedEffect(cfg.hubUrl, range, selectedMonth) {
        error = null
        val apiRange = if (range == "month") "30d" else range
        val monthParam = if (range == "month") selectedMonth else null
        runCatching { container.api.getStats(cfg, apiRange, monthParam) }
            .onSuccess { stats = it }
            .onFailure { error = it.message }
    }

    val ranges = listOf(
        "7d" to "7 dias",
        "30d" to "30 dias",
        "month" to "Mensal",
        "year" to "Ano",
        "all" to "Tudo",
    )
    val periodLabel = if (range == "month") {
        formatStatMonthLabel(selectedMonth)
    } else {
        ranges.firstOrNull { it.first == range }?.second ?: "30 dias"
    }

    val cardBorder = colors.border.copy(alpha = 0.35f)
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceElevated,
        labelColor = colors.inkMuted,
        selectedContainerColor = colors.accent,
        selectedLabelColor = colors.accentInk,
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Voltar",
                            tint = colors.ink,
                        )
                    }
                }
                Column {
                    Text(
                        text = "Resumo de Escuta",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.ink,
                    )
                    Text(
                        text = "Seu Wrapped local salvo no Hub",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkMuted,
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(ranges) { _, (id, label) ->
                    val selected = range == id
                    FilterChip(
                        selected = selected,
                        onClick = { range = id },
                        label = { Text(label) },
                        colors = chipColors,
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = colors.border.copy(alpha = 0.5f),
                            selectedBorderColor = Color.Transparent,
                        ),
                    )
                }
            }
        }

        if (range == "month" && months.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(months) { _, mKey ->
                        val selected = selectedMonth == mKey
                        FilterChip(
                            selected = selected,
                            onClick = { selectedMonth = mKey },
                            label = { Text(formatStatMonthLabel(mKey)) },
                            colors = chipColors,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = colors.border.copy(alpha = 0.5f),
                                selectedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        }

        if (stats != null && stats!!.totalPlays > 0L) {
            item {
                Button(
                    onClick = {
                        val snap = stats ?: return@Button
                        sharing = true
                        scope.launch {
                            runCatching {
                                shareMonthlyWrappedCard(
                                    context = context,
                                    api = container.api,
                                    config = cfg,
                                    stats = snap,
                                    periodLabel = periodLabel,
                                    fileSuffix = if (range == "month") selectedMonth else range,
                                )
                            }.onFailure { error = it.message }
                            sharing = false
                        }
                    },
                    enabled = !sharing,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.accentInk,
                        disabledContainerColor = colors.surfaceElevated,
                        disabledContentColor = colors.inkSubtle,
                    ),
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = null,
                        tint = if (sharing) colors.inkSubtle else colors.accentInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (sharing) "Gerando card..." else "Compartilhar Card ($periodLabel)",
                        color = if (sharing) colors.inkSubtle else colors.accentInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        error?.let { msg ->
            item {
                Text(msg, color = colors.danger, style = MaterialTheme.typography.bodySmall)
            }
        }

        val data = stats
        if (data != null && data.totalPlays == 0L) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                        .padding(28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Ouça algumas músicas neste período para gerar seu resumo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkMuted,
                    )
                }
            }
        } else if (data != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatKpiCard("Tempo", formatHoursMins(data.totalListenedMs), colors, Modifier.weight(1f))
                    StatKpiCard("Plays", data.totalPlays.toString(), colors, Modifier.weight(1f))
                    StatKpiCard("Álbuns", data.uniqueAlbums.toString(), colors, Modifier.weight(1f))
                    StatKpiCard(
                        "Pico",
                        data.peakHour?.let { "${"%02d".format(it)}h" } ?: "—",
                        colors,
                        Modifier.weight(1f),
                    )
                }
            }

            if (data.topAlbums.isNotEmpty()) {
                item {
                    Text(
                        text = "Álbuns mais ouvidos",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.ink,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(data.topAlbums.take(10)) { idx, alb ->
                            Column(
                                modifier = Modifier
                                    .width(126.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surface)
                                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                                    .clickable { alb.albumId?.let(onOpenAlbum) }
                                    .padding(8.dp),
                            ) {
                                AsyncImage(
                                    model = container.api.coverUrl(cfg, alb.coverArtId, 240),
                                    contentDescription = alb.album,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceElevated),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "#${idx + 1} ${alb.album}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${alb.plays} plays",
                                    fontSize = 11.sp,
                                    color = colors.accentStrong,
                                )
                            }
                        }
                    }
                }
            }

            if (data.byHour.isNotEmpty()) {
                item {
                    val maxPlays = (data.byHour.maxOfOrNull { it.plays } ?: 1L).coerceAtLeast(1L)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Horários favoritos",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.ink,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            data.byHour.forEach { bucket ->
                                val frac = (bucket.plays.toFloat() / maxPlays.toFloat()).coerceIn(0.05f, 1f)
                                val barColor = when {
                                    bucket.hour == data.peakHour -> colors.accent
                                    bucket.plays > 0 -> colors.accent.copy(alpha = 0.45f)
                                    else -> colors.surfaceElevated
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height((82f * frac).dp)
                                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                        .background(barColor),
                                )
                            }
                        }
                    }
                }
            }

            if (data.byDevice.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Dispositivos",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.ink,
                        )
                        data.byDevice.forEach { dev ->
                            val ratio = if (data.totalPlays > 0) {
                                dev.plays.toFloat() / data.totalPlays.toFloat()
                            } else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        dev.deviceName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.ink,
                                    )
                                    Text(
                                        "${dev.plays} (${(ratio * 100).toInt()}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.inkMuted,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio.coerceIn(0.03f, 1f) },
                                    color = colors.accent,
                                    trackColor = colors.surfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                )
                            }
                        }
                    }
                }
            }

            if (data.topArtists.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Artistas mais ouvidos",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.ink,
                        )
                        data.topArtists.take(8).forEachIndexed { idx, ar ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { ar.artistId?.let(onOpenArtist) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    "${idx + 1}",
                                    color = colors.inkSubtle,
                                    modifier = Modifier.width(18.dp),
                                )
                                AsyncImage(
                                    model = container.api.coverUrl(cfg, ar.coverArtId, 96),
                                    contentDescription = ar.artist,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceElevated),
                                )
                                Text(
                                    ar.artist,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${ar.plays}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.accentStrong,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(100.dp)) }
    }
}

@Composable
private fun StatKpiCard(
    label: String,
    value: String,
    colors: SarauColors,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = colors.inkMuted,
        )
        Text(
            text = value,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = colors.ink,
            maxLines = 1,
        )
    }
}
