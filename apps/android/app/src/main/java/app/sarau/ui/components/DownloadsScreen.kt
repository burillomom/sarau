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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.model.DownloadJob
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.theme.LocalSarauColors
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DownloadsScreen(
    container: SarauAppContainer,
    onOpenAlbum: (String) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val colors = LocalSarauColors.current
    val cfg = container.config.value
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(true) }
    var jobs by remember { mutableStateOf<List<DownloadJob>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        runCatching { container.api.getDownloads(cfg) }
            .onSuccess {
                enabled = it.enabled
                jobs = it.jobs
                error = null
            }
            .onFailure { error = it.message }
    }

    LaunchedEffect(cfg.hubUrl) {
        while (true) {
            refresh()
            delay(2500L)
        }
    }

    val hasFinished = jobs.any { !it.isActive }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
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
                            text = "Downloads",
                            color = colors.ink,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "slskd · FLAC 16/44 → MP3 320 + Beets",
                            color = colors.inkMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (hasFinished) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                runCatching { container.api.clearFinishedDownloads(cfg) }
                                refresh()
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Limpar concluídos",
                            tint = colors.inkMuted,
                        )
                    }
                }
            }
        }

        error?.let { msg ->
            item {
                Text(msg, color = colors.danger, fontSize = 12.sp)
            }
        }

        if (!enabled) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Configure SARAU_SLSKD_URL e SARAU_SLSKD_API_KEY no Hub para ativar.",
                        color = colors.inkMuted,
                        fontSize = 13.sp,
                    )
                }
            }
        } else if (jobs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = null,
                        tint = colors.inkSubtle,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = "Nenhum download na fila",
                        color = colors.ink,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = "Toque em um álbum faltando no artista ou pesquise um disco fora da biblioteca.",
                        color = colors.inkMuted,
                        fontSize = 12.sp,
                    )
                }
            }
        } else {
            items(jobs, key = { it.id }) { job ->
                val badgeText = when (job.status) {
                    "searching" -> "BUSCANDO"
                    "downloading" -> job.qualityLabel?.uppercase() ?: "BAIXANDO"
                    "processing" -> "TAGS"
                    "completed" -> "PRONTO"
                    "failed" -> "FALHOU"
                    else -> "CANCELADO"
                }
                val badgeColor = when (job.status) {
                    "completed" -> colors.ok
                    "failed" -> colors.danger
                    "processing" -> Color(0xFFF0BE75)
                    "cancelled" -> colors.inkSubtle
                    else -> colors.accentStrong
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Album,
                                contentDescription = null,
                                tint = colors.inkSubtle,
                                modifier = Modifier.size(24.dp),
                            )
                            job.coverUrl?.let { url ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = job.album,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = job.album,
                                    color = colors.ink,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = badgeText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(badgeColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = buildString {
                                    append(job.artist)
                                    job.year?.let { append(" · $it") }
                                    if (job.isActive && job.attempt > 0 && job.totalCandidates > 0) {
                                        append(" · fonte ${job.attempt}/${job.totalCandidates}")
                                    }
                                },
                                color = colors.inkMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (job.status == "completed") {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.ok,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                                Text(
                                    text = job.statusDetail,
                                    color = colors.inkSubtle,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (job.status == "downloading" || job.status == "processing") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LinearProgressIndicator(
                                progress = { (job.percent.coerceIn(0, 100)) / 100f },
                                color = if (job.status == "processing") Color(0xFFF0BE75) else colors.accent,
                                trackColor = colors.surfaceElevated,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                            Text(
                                text = buildString {
                                    if (job.totalTracks > 0) append("${job.completedTracks}/${job.totalTracks} · ")
                                    append("${job.percent}%")
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = colors.inkMuted,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        job.navidromeAlbumId?.let { albId ->
                            Button(
                                onClick = { onOpenAlbum(albId) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.accentInk,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text("Abrir álbum", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (job.status == "downloading" && job.attempt < job.totalCandidates) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.border.copy(alpha = 0.45f), CircleShape)
                                    .clickable {
                                        scope.launch {
                                            runCatching { container.api.nextDownloadSource(cfg, job.id) }
                                            refresh()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = colors.ink, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Trocar fonte", color = colors.ink, fontSize = 11.sp)
                            }
                        }
                        if (job.isActive) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.border.copy(alpha = 0.45f), CircleShape)
                                    .clickable {
                                        scope.launch {
                                            runCatching { container.api.cancelDownload(cfg, job.id) }
                                            refresh()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancelar", color = colors.inkMuted, fontSize = 11.sp)
                            }
                        }
                        if (job.status == "failed" || job.status == "cancelled") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.border.copy(alpha = 0.45f), CircleShape)
                                    .clickable {
                                        scope.launch {
                                            runCatching { container.api.retryDownload(cfg, job.id) }
                                            refresh()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tentar novamente", color = colors.accentStrong, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(100.dp)) }
    }
}
