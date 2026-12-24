package app.sarau.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.data.SarauConfig
import app.sarau.model.AlbumLinerNotes
import app.sarau.model.Artist
import app.sarau.model.DownloadJob
import app.sarau.model.ExternalAlbum
import app.sarau.model.LyricsSearchHit
import app.sarau.model.MissingAlbum
import app.sarau.model.Track
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.theme.LocalSarauColors
import app.sarau.ui.theme.formatDuration
import coil.compose.AsyncImage

fun isLosslessFormat(label: String?): Boolean {
    val up = label?.uppercase() ?: return false
    return up.contains("FLAC") || up.contains("ALAC") || up.contains("WAV") ||
        up.contains("AIFF") || up.contains("DSD") || up.contains("APE")
}

@Composable
fun AudioFormatBadge(
    format: String?,
    modifier: Modifier = Modifier,
) {
    if (format.isNullOrBlank()) return
    val colors = LocalSarauColors.current
    val lossless = isLosslessFormat(format)
    val badgeShape = RoundedCornerShape(3.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(badgeShape)
            .background(colors.bg.copy(alpha = 0.86f))
            .border(
                0.75.dp,
                if (lossless) colors.accent.copy(alpha = 0.45f) else colors.border.copy(alpha = 0.6f),
                badgeShape,
            )
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        if (lossless) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .background(colors.accent),
            )
        }
        Text(
            text = format,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (lossless) colors.accentStrong else colors.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
fun ArtistBioCard(
    biography: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    var expanded by remember(biography) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border.copy(alpha = 0.6f)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 6.dp),
        ) {
            Box(modifier = Modifier.size(5.dp).background(colors.accent))
            Text(
                text = "Sobre o artista",
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = biography,
            color = colors.inkMuted,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (biography.length > 180) {
            Text(
                text = if (expanded) "Recolher" else "Ler biografia",
                color = colors.accentStrong,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun ArtistTopTracksSection(
    tracks: List<Track>,
    container: SarauAppContainer,
    config: SarauConfig,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) return
    val colors = LocalSarauColors.current
    var showAll by remember(tracks) { mutableStateOf(false) }
    val visible = if (showAll) tracks else tracks.take(5)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Faixas mais famosas",
                color = colors.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (tracks.size > 5) {
                Text(
                    text = if (showAll) "Ver menos" else "Ver todas (${tracks.size})",
                    color = colors.accentStrong,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showAll = !showAll }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
        ) {
            visible.forEachIndexed { idx, track ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.border.copy(alpha = 0.35f)),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { container.playTracks(tracks, idx) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = String.format("%02d", idx + 1),
                        color = colors.inkSubtle,
                        fontSize = 12.sp,
                        modifier = Modifier.width(22.dp),
                        textAlign = TextAlign.Start,
                    )
                    AsyncImage(
                        model = container.api.coverUrl(config, track.coverArtId, 96),
                        contentDescription = track.album,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.surfaceElevated),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = track.album,
                                color = colors.inkMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            track.year?.takeIf { it > 0 }?.let { y ->
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(9.dp)
                                        .background(colors.border),
                                )
                                Text(
                                    text = y.toString(),
                                    color = colors.inkSubtle,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                    track.suffix?.takeIf { it.isNotBlank() }?.uppercase()?.let { fmt ->
                        AudioFormatBadge(format = fmt)
                    }
                    Text(
                        text = formatDuration(track.durationMs),
                        color = colors.inkSubtle,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistMissingDiscographyRow(
    missingAlbums: List<MissingAlbum>,
    ownedStudio: Int,
    totalStudio: Int,
    edgeToEdge: Boolean = true,
    artistName: String = "",
    slskdEnabled: Boolean = false,
    downloadJobs: List<DownloadJob> = emptyList(),
    onDownloadMissing: ((MissingAlbum) -> Unit)? = null,
    onOpenDownloadedAlbum: ((String) -> Unit)? = null,
) {
    if (missingAlbums.isEmpty()) return
    val colors = LocalSarauColors.current
    val horizontalPad = if (edgeToEdge) 16.dp else 0.dp
    val shape = RoundedCornerShape(6.dp)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Faltando na biblioteca",
                    color = colors.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (slskdEnabled) {
                        "Toque para baixar automaticamente (FLAC 16/44 → MP3 320)"
                    } else {
                        "Álbuns de estúdio via MusicBrainz"
                    },
                    color = colors.inkSubtle,
                    fontSize = 11.sp,
                )
            }
            if (totalStudio > 0) {
                Text(
                    text = "$ownedStudio/$totalStudio",
                    fontSize = 11.sp,
                    color = colors.inkMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(missingAlbums, key = { it.mbid }) { m ->
                val job = downloadJobs.firstOrNull {
                    it.artist.equals(artistName, ignoreCase = true) &&
                        it.album.equals(m.title, ignoreCase = true)
                }
                val badgeLabel = when {
                    job == null && slskdEnabled -> "Baixar"
                    job == null -> "Faltando"
                    job.status == "searching" -> "Buscando…"
                    job.status == "downloading" -> "${job.qualityLabel ?: "FLAC"} ${job.percent}%"
                    job.status == "processing" -> "Tags…"
                    job.status == "completed" -> "Pronto"
                    job.status == "failed" -> "Tentar de novo"
                    else -> "Baixar"
                }
                val badgeColor = when {
                    job?.status == "completed" -> colors.ok
                    job?.status == "failed" -> colors.danger
                    job?.isActive == true -> colors.accentStrong
                    slskdEnabled -> colors.accentStrong
                    else -> colors.inkMuted
                }
                val clickable = (job?.navidromeAlbumId != null && onOpenDownloadedAlbum != null) ||
                    (slskdEnabled && job?.isActive != true && onDownloadMissing != null)

                Column(
                    modifier = Modifier
                        .width(136.dp)
                        .alpha(if (job?.status == "completed" || slskdEnabled) 0.96f else 0.84f)
                        .clickable(enabled = clickable) {
                            val navId = job?.navidromeAlbumId
                            if (navId != null && onOpenDownloadedAlbum != null) {
                                onOpenDownloadedAlbum(navId)
                            } else if (slskdEnabled && job?.isActive != true && onDownloadMissing != null) {
                                onDownloadMissing(m)
                            }
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(shape)
                            .background(colors.surface)
                            .border(
                                1.dp,
                                if (slskdEnabled || job != null) badgeColor.copy(alpha = 0.45f)
                                else colors.border.copy(alpha = 0.55f),
                                shape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Album,
                            contentDescription = null,
                            tint = colors.inkSubtle.copy(alpha = 0.45f),
                            modifier = Modifier.size(38.dp),
                        )
                        AsyncImage(
                            model = m.coverUrl,
                            contentDescription = m.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (job?.status == "completed") 1f else 0.8f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(colors.bg.copy(alpha = 0.86f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            if (job?.status == "completed") {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = badgeColor, modifier = Modifier.size(10.dp))
                            } else if (job == null && slskdEnabled) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = badgeColor, modifier = Modifier.size(10.dp))
                            }
                            Text(
                                text = badgeLabel,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = m.title,
                        color = colors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = m.year?.toString() ?: "Estúdio",
                        color = colors.inkSubtle,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun ExternalAlbumsSection(
    albums: List<ExternalAlbum>,
    downloadJobs: List<DownloadJob>,
    onDownload: (ExternalAlbum) -> Unit,
    onOpenDownloadedAlbum: (String) -> Unit,
    loading: Boolean = false,
) {
    if (!loading && albums.isEmpty()) return
    val colors = LocalSarauColors.current
    val shape = RoundedCornerShape(6.dp)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = null,
                tint = colors.accentStrong,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Fora da biblioteca",
                color = colors.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (loading && albums.isEmpty()) {
            val transition = rememberInfiniteTransition(label = "externalSkeleton")
            val pulse by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 0.85f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "externalSkeletonAlpha",
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(5) {
                    Column(modifier = Modifier.width(134.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(shape)
                                .background(colors.surfaceElevated.copy(alpha = pulse)),
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.surfaceElevated.copy(alpha = pulse)),
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.52f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.surfaceElevated.copy(alpha = pulse * 0.75f)),
                        )
                    }
                }
            }
            return@Column
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.mbid }) { ext ->
                val job = downloadJobs.firstOrNull {
                    it.artist.equals(ext.artist, ignoreCase = true) &&
                        it.album.equals(ext.title, ignoreCase = true)
                }
                val badgeText = when {
                    job == null -> "Baixar"
                    job.status == "searching" -> "Buscando…"
                    job.status == "downloading" -> "${job.qualityLabel ?: "FLAC"} ${job.percent}%"
                    job.status == "processing" -> "Tags…"
                    job.status == "completed" -> "Pronto"
                    else -> "Tentar de novo"
                }
                val badgeColor = when (job?.status) {
                    "completed" -> colors.ok
                    "failed" -> colors.danger
                    else -> colors.accentStrong
                }

                Column(
                    modifier = Modifier
                        .width(134.dp)
                        .clickable {
                            val navId = job?.navidromeAlbumId
                            if (navId != null) {
                                onOpenDownloadedAlbum(navId)
                            } else if (job?.isActive != true) {
                                onDownload(ext)
                            }
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(shape)
                            .background(colors.surface)
                            .border(1.dp, badgeColor.copy(alpha = 0.4f), shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Album, contentDescription = null, tint = colors.inkSubtle, modifier = Modifier.size(34.dp))
                        AsyncImage(
                            model = ext.coverUrl,
                            contentDescription = ext.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Text(
                            text = badgeText,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(colors.bg.copy(alpha = 0.86f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                        val typeLabel = when (ext.releaseType) {
                            "ep" -> "EP"
                            "single" -> "SINGLE"
                            else -> null
                        }
                        if (typeLabel != null) {
                            Text(
                                text = typeLabel,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.inkMuted,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(colors.bg.copy(alpha = 0.86f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ext.title,
                        color = colors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(ext.artist)
                            ext.year?.let { append(" · $it") }
                        },
                        color = colors.inkSubtle,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistSimilarRow(
    artists: List<Artist>,
    container: SarauAppContainer,
    config: SarauConfig,
    onOpenArtist: (String) -> Unit,
    edgeToEdge: Boolean = true,
) {
    if (artists.isEmpty()) return
    val colors = LocalSarauColors.current
    val horizontalPad = if (edgeToEdge) 16.dp else 0.dp

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Artistas parecidos",
            color = colors.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = horizontalPad),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(artists.take(10), key = { it.id }) { ar ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenArtist(ar.id) }
                        .padding(vertical = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .background(colors.surfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Person,
                            contentDescription = null,
                            tint = colors.inkSubtle,
                            modifier = Modifier.size(28.dp),
                        )
                        AsyncImage(
                            model = container.api.coverUrl(config, ar.coverArtId, 240),
                            contentDescription = ar.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ar.name,
                        color = colors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumLinerNotesCard(
    notes: AlbumLinerNotes,
    modifier: Modifier = Modifier,
) {
    val hasContent = !notes.notes.isNullOrBlank() ||
        !notes.label.isNullOrBlank() ||
        !notes.catalogNumber.isNullOrBlank() ||
        notes.credits.isNotEmpty()
    if (!hasContent) return

    val colors = LocalSarauColors.current
    var expanded by remember(notes.albumId) { mutableStateOf(false) }
    val catalogParts = listOfNotNull(
        notes.label?.takeIf { it.isNotBlank() },
        notes.catalogNumber?.takeIf { it.isNotBlank() }?.let { "Catálogo $it" },
        notes.country?.takeIf { it.isNotBlank() },
        notes.releaseDate?.takeIf { it.isNotBlank() },
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable { if (!notes.notes.isNullOrBlank()) expanded = !expanded }
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border.copy(alpha = 0.7f)),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(5.dp).background(colors.accent))
                Text(
                    text = "Encarte e ficha técnica",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.ink,
                )
            }
            Icon(
                Icons.Rounded.Album,
                contentDescription = null,
                tint = colors.inkSubtle,
                modifier = Modifier.size(16.dp),
            )
        }
        if (catalogParts.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                catalogParts.forEachIndexed { idx, part ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(10.dp)
                                    .background(colors.border),
                            )
                        }
                        Text(
                            text = part,
                            fontSize = 11.sp,
                            color = colors.inkSubtle,
                        )
                    }
                }
            }
        }
        notes.notes?.takeIf { it.isNotBlank() }?.let { body ->
            Text(
                text = body,
                color = colors.inkMuted,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (body.length > 220) {
                Text(
                    text = if (expanded) "Recolher" else "Ler encarte completo",
                    color = colors.accentStrong,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (notes.credits.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
            ) {
                notes.credits.forEachIndexed { idx, credit ->
                    if (idx > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.border.copy(alpha = 0.35f)),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = credit.role,
                            fontSize = 11.sp,
                            color = colors.inkSubtle,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Text(
                            text = credit.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsHitsSection(
    hits: List<LyricsSearchHit>,
    container: SarauAppContainer,
    config: SarauConfig,
    onPlayHit: (LyricsSearchHit) -> Unit,
) {
    if (hits.isEmpty()) return
    val colors = LocalSarauColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Rounded.FormatQuote,
                contentDescription = null,
                tint = colors.accentStrong,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Nas letras",
                color = colors.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        hits.forEach { hit ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface.copy(alpha = 0.85f))
                    .border(1.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .clickable { onPlayHit(hit) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = container.api.coverUrl(config, hit.coverArtId, 120),
                        contentDescription = hit.album,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${hit.title} · ${hit.artist}",
                        color = colors.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "“${hit.matchedLine}”",
                        color = colors.accentStrong,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val ctx = listOfNotNull(hit.prevLine, hit.nextLine).joinToString(" · ")
                    if (ctx.isNotBlank()) {
                        Text(
                            text = ctx,
                            color = colors.inkSubtle,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
