package app.sarau.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.sarau.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.data.AccentTint
import app.sarau.data.SarauConfig
import app.sarau.model.Album
import app.sarau.model.AlbumDetail
import app.sarau.model.Artist
import app.sarau.model.ArtistDetail
import app.sarau.model.ClientCommand
import app.sarau.model.Genre
import app.sarau.model.HomeShelf
import app.sarau.model.Lyrics
import app.sarau.model.PlaybackStatus
import app.sarau.model.Track
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.components.SarauBrandLockup
import app.sarau.ui.phone.EqualizerBars
import app.sarau.ui.phone.SarauMotion
import app.sarau.ui.theme.LocalSarauColors
import app.sarau.ui.theme.accentForTint
import app.sarau.ui.theme.formatDuration
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch

private enum class TvSection(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Default.Home),
    ALBUMS(R.string.nav_albums, Icons.Default.Album),
    ARTISTS(R.string.nav_artists, Icons.Default.Person),
    GENRES(R.string.nav_genres, Icons.Default.Style),
    NOW_PLAYING(R.string.nav_now_playing, Icons.Default.GraphicEq),
    DEVICES(R.string.action_devices, Icons.Default.Cast),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings),
}

private val TV_ALBUM_SORT_OPTIONS = listOf(
    "by_year_desc" to "Lançamento ↓",
    "by_year_asc" to "Ano ↑",
    "newest" to "Adicionados",
    "recent" to "Tocados",
    "frequent" to "Mais ouvidos",
    "alphabetical_name" to "A–Z",
    "alphabetical_artist" to "Artista A–Z",
    "random" to "Aleatório",
)

@Composable
private fun rememberTvCover(url: String?): ImageRequest {
    val context = LocalContext.current
    return remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(180)
            .build()
    }
}

@Composable
fun TvApp(container: SarauAppContainer) {
    val colors = LocalSarauColors.current
    val config by container.config.collectAsState()
    val snapshot by container.snapshot.collectAsState()

    var section by remember { mutableStateOf(TvSection.HOME) }
    var fullscreenVisualizer by remember { mutableStateOf(false) }

    val currentTrack = snapshot?.let { container.currentTrack(it) }
    val wasActive = remember { mutableStateOf(false) }

    // Automatically jump to the 10-foot Now Playing stage when handed off to Fire TV.
    val isActiveNow = snapshot?.activeDeviceId == config.deviceId && currentTrack != null
    LaunchedEffect(isActiveNow) {
        if (isActiveNow && !wasActive.value) {
            section = TvSection.NOW_PLAYING
        }
        wasActive.value = isActiveNow
    }

    LaunchedEffect(section) {
        if (section != TvSection.NOW_PLAYING) {
            fullscreenVisualizer = false
        }
    }

    BackHandler(enabled = fullscreenVisualizer) {
        fullscreenVisualizer = false
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        // Hide navigation rail in fullscreen visualizer mode for edge-to-edge living room display.
        if (!(section == TvSection.NOW_PLAYING && fullscreenVisualizer)) {
            Column(
                modifier = Modifier
                    .width(214.dp)
                    .fillMaxHeight()
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SarauBrandLockup(
                    iconSize = 32.dp,
                    wordmarkHeight = 20.dp,
                    spacing = 10.dp,
                    inkColor = colors.ink,
                    accentColor = colors.accentStrong,
                    tileColor = colors.surfaceElevated,
                )
                Spacer(Modifier.height(14.dp))
                TvSection.entries.forEach { item ->
                    TvNavItem(
                        label = stringResource(item.labelRes),
                        icon = item.icon,
                        selected = section == item,
                        onClick = { section = item },
                    )
                }

                Spacer(Modifier.weight(1f))

                if (currentTrack != null && section != TvSection.NOW_PLAYING) {
                    var miniFocused by remember { mutableStateOf(false) }
                    val miniScale by animateFloatAsState(
                        targetValue = if (miniFocused) 1.04f else 1f,
                        animationSpec = tween(durationMillis = 160),
                        label = "tv_mini_scale",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .scale(miniScale)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (miniFocused) colors.accent.copy(alpha = 0.22f) else colors.surfaceElevated)
                            .border(
                                width = if (miniFocused) 2.dp else 1.dp,
                                color = if (miniFocused) colors.accent else colors.border,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .onFocusChanged { miniFocused = it.isFocused }
                            .focusable()
                            .clickable { section = TvSection.NOW_PLAYING }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = rememberTvCover(container.api.coverUrl(config, currentTrack.coverArtId, 160)),
                            contentDescription = currentTrack.album,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.surfaceActive),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                currentTrack.title,
                                color = colors.ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                currentTrack.artist,
                                color = colors.inkMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Main 10-foot stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(
                    Brush.radialGradient(
                        listOf(colors.accent.copy(alpha = 0.16f), colors.bg),
                    )
                ),
        ) {
            AnimatedContent(
                targetState = section,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(200))) togetherWith
                        fadeOut(tween(120))
                },
                label = "tvSectionSwitch",
            ) { currentSection ->
                when (currentSection) {
                    TvSection.HOME -> TvHomeSection(container, config) {
                        section = TvSection.NOW_PLAYING
                    }
                    TvSection.ALBUMS -> TvAlbumsSection(container, config) {
                        section = TvSection.NOW_PLAYING
                    }
                    TvSection.ARTISTS -> TvArtistsSection(container, config) {
                        section = TvSection.NOW_PLAYING
                    }
                    TvSection.GENRES -> TvGenresSection(container, config) {
                        section = TvSection.NOW_PLAYING
                    }
                    TvSection.NOW_PLAYING -> TvNowPlayingStage(
                        container = container,
                        config = config,
                        isPlaying = snapshot?.status == PlaybackStatus.PLAYING,
                        activeDeviceName = snapshot?.devices?.firstOrNull { it.id == snapshot?.activeDeviceId }?.name,
                        fullscreen = fullscreenVisualizer,
                        onToggleFullscreen = { fullscreenVisualizer = !fullscreenVisualizer },
                    )
                    TvSection.DEVICES -> TvDevicesSection(container, config)
                    TvSection.SETTINGS -> TvSettingsSection(container, config)
                }
            }
        }
    }
}

@Composable
private fun TvNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSarauColors.current
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "tv_nav_scale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    focused -> colors.accent.copy(alpha = 0.24f)
                    selected -> colors.surfaceActive
                    else -> colors.surface
                }
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) colors.accent else colors.surface,
                shape = RoundedCornerShape(12.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected || focused) colors.accentStrong else colors.inkMuted,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            color = if (selected || focused) colors.ink else colors.inkMuted,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun TvAlbumCard(
    album: Album,
    container: SarauAppContainer,
    config: SarauConfig,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalSarauColors.current
    var focused by remember { mutableStateOf(false) }
    val cardScale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "tv_card_scale",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) colors.accent else colors.border.copy(alpha = 0.28f),
                shape = RoundedCornerShape(14.dp),
            )
            .background(if (focused) colors.surfaceElevated else colors.surface.copy(alpha = 0.45f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        AsyncImage(
            model = rememberTvCover(container.api.coverUrl(config, album.coverArtId, 420)),
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceElevated),
        )
        Spacer(Modifier.height(7.dp))
        Text(
            album.name,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            buildString {
                append(album.artist)
                if (album.year != null && album.year > 0) {
                    append(" · ")
                    append(album.year)
                }
            },
            color = colors.inkMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TvHomeSection(container: SarauAppContainer, config: SarauConfig, onStarted: () -> Unit) {
    val colors = LocalSarauColors.current
    var shelf by remember { mutableStateOf<HomeShelf?>(null) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedAlbumId != null) { selectedAlbumId = null }

    LaunchedEffect(config.hubUrl, config.authToken) {
        runCatching { container.api.getHome(config) }.onSuccess { shelf = it }
    }

    selectedAlbumId?.let { albumId ->
        TvAlbumDetail(
            albumId = albumId,
            container = container,
            config = config,
            onBack = { selectedAlbumId = null },
            onStarted = onStarted,
        )
        return
    }

    val data = shelf
    if (data == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = colors.accent)
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        item { TvAlbumRow("Tocados recentemente", data.recent, container, config) { selectedAlbumId = it.id } }
        item { TvAlbumRow("Adicionados por último", data.newest, container, config) { selectedAlbumId = it.id } }
        item { TvAlbumRow("Mais ouvidos", data.frequent, container, config) { selectedAlbumId = it.id } }
    }
}

@Composable
private fun TvAlbumRow(
    title: String,
    albums: List<Album>,
    container: SarauAppContainer,
    config: SarauConfig,
    onSelect: (Album) -> Unit,
) {
    val colors = LocalSarauColors.current
    if (albums.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(albums, key = { it.id }) { album ->
                TvAlbumCard(
                    album = album,
                    container = container,
                    config = config,
                    modifier = Modifier.width(166.dp),
                    onClick = { onSelect(album) },
                )
            }
        }
    }
}

@Composable
private fun TvCatalogGrid(
    albums: List<Album>,
    container: SarauAppContainer,
    config: SarauConfig,
    onSelect: (Album) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(5),
        contentPadding = PaddingValues(start = 30.dp, end = 30.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            TvAlbumCard(
                album = album,
                container = container,
                config = config,
                onClick = { onSelect(album) },
            )
        }
    }
}

@Composable
private fun TvAlbumsSection(container: SarauAppContainer, config: SarauConfig, onStarted: () -> Unit) {
    val colors = LocalSarauColors.current
    var sortKind by remember { mutableStateOf("by_year_desc") }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedAlbumId != null) { selectedAlbumId = null }

    LaunchedEffect(config.hubUrl, config.authToken, sortKind) {
        loading = true
        runCatching { container.api.getAlbums(config, kind = sortKind, size = 180) }
            .onSuccess { albums = it }
        loading = false
    }

    selectedAlbumId?.let { albumId ->
        TvAlbumDetail(
            albumId = albumId,
            container = container,
            config = config,
            onBack = { selectedAlbumId = null },
            onStarted = onStarted,
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Álbuns", color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            if (!loading) {
                Text("${albums.size} itens", color = colors.inkMuted, fontSize = 14.sp)
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 30.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(TV_ALBUM_SORT_OPTIONS, key = { it.first }) { (kind, label) ->
                var focused by remember { mutableStateOf(false) }
                val selected = sortKind == kind
                Text(
                    label,
                    color = if (selected) colors.accentInk else colors.ink,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) colors.accent else colors.surfaceElevated)
                        .border(
                            width = if (focused) 2.dp else 1.dp,
                            color = if (focused) colors.ink else if (selected) colors.accent else colors.border,
                            shape = CircleShape,
                        )
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .clickable { sortKind = kind }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else {
            TvCatalogGrid(albums = albums, container = container, config = config) {
                selectedAlbumId = it.id
            }
        }
    }
}

@Composable
private fun TvArtistsSection(container: SarauAppContainer, config: SarauConfig, onStarted: () -> Unit) {
    val colors = LocalSarauColors.current
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedArtistId by remember { mutableStateOf<String?>(null) }
    var artistDetail by remember { mutableStateOf<ArtistDetail?>(null) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedAlbumId != null || selectedArtistId != null) {
        if (selectedAlbumId != null) {
            selectedAlbumId = null
        } else {
            selectedArtistId = null
            artistDetail = null
        }
    }

    LaunchedEffect(config.hubUrl, config.authToken) {
        loading = true
        runCatching { container.api.getArtists(config) }.onSuccess { artists = it }
        loading = false
    }

    LaunchedEffect(selectedArtistId) {
        val aid = selectedArtistId ?: return@LaunchedEffect
        artistDetail = null
        runCatching { container.api.getArtistDetail(config, aid) }.onSuccess { artistDetail = it }
    }

    selectedAlbumId?.let { albumId ->
        TvAlbumDetail(
            albumId = albumId,
            container = container,
            config = config,
            onBack = { selectedAlbumId = null },
            onStarted = onStarted,
        )
        return
    }

    if (selectedArtistId != null) {
        val detail = artistDetail
        if (detail == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
            return
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 10.dp)) {
                Text(detail.artist.name, color = colors.ink, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                Text("${detail.albums.size} álbuns", color = colors.inkMuted, fontSize = 14.sp)
            }
            TvCatalogGrid(albums = detail.albums, container = container, config = config) {
                selectedAlbumId = it.id
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            "Artistas",
            color = colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 12.dp),
        )
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                contentPadding = PaddingValues(start = 30.dp, end = 30.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(artists, key = { it.id }) { artist ->
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(150), label = "tvArtistScale")
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .border(
                                width = if (focused) 3.dp else 0.dp,
                                color = if (focused) colors.accent else colors.bg,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .background(if (focused) colors.surfaceElevated else colors.surface.copy(alpha = 0.45f))
                            .onFocusChanged { focused = it.isFocused }
                            .focusable()
                            .clickable { selectedArtistId = artist.id }
                            .padding(12.dp),
                    ) {
                        val coverUrl = container.api.coverUrl(config, artist.coverArtId, 320)
                        if (coverUrl != null) {
                            AsyncImage(
                                model = rememberTvCover(coverUrl),
                                contentDescription = artist.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(lerp(colors.surfaceElevated, colors.accent, 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    artist.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                    color = colors.accentStrong,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(artist.name, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${artist.albumCount} álbuns", color = colors.inkMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvGenresSection(container: SarauAppContainer, config: SarauConfig, onStarted: () -> Unit) {
    val colors = LocalSarauColors.current
    var genres by remember { mutableStateOf<List<Genre>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var genreAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedAlbumId != null || selectedGenre != null) {
        if (selectedAlbumId != null) {
            selectedAlbumId = null
        } else {
            selectedGenre = null
            genreAlbums = emptyList()
        }
    }

    LaunchedEffect(config.hubUrl, config.authToken) {
        loading = true
        runCatching { container.api.getGenres(config) }.onSuccess { genres = it }
        loading = false
    }

    LaunchedEffect(selectedGenre) {
        val g = selectedGenre ?: return@LaunchedEffect
        genreAlbums = emptyList()
        runCatching { container.api.getAlbums(config, kind = "by_genre", size = 180, genre = g) }
            .onSuccess { genreAlbums = it }
    }

    selectedAlbumId?.let { albumId ->
        TvAlbumDetail(
            albumId = albumId,
            container = container,
            config = config,
            onBack = { selectedAlbumId = null },
            onStarted = onStarted,
        )
        return
    }

    selectedGenre?.let { genreName ->
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 10.dp)) {
                Text(genreName, color = colors.ink, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                Text("${genreAlbums.size} álbuns", color = colors.inkMuted, fontSize = 14.sp)
            }
            TvCatalogGrid(albums = genreAlbums, container = container, config = config) {
                selectedAlbumId = it.id
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            "Gêneros",
            color = colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 14.dp),
        )
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(start = 30.dp, end = 30.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(genres, key = { it.name }) { genre ->
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(150), label = "tvGenreScale")
                    Column(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (focused) lerp(colors.surfaceElevated, colors.accent, 0.22f) else lerp(colors.surfaceElevated, colors.accent, 0.08f))
                            .border(
                                width = if (focused) 3.dp else 1.dp,
                                color = if (focused) colors.accent else colors.border.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp),
                            )
                            .onFocusChanged { focused = it.isFocused }
                            .focusable()
                            .clickable { selectedGenre = genre.name }
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(genre.name, color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${genre.albumCount} álbuns · ${genre.songCount} faixas", color = colors.inkMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvAlbumDetail(
    albumId: String,
    container: SarauAppContainer,
    config: SarauConfig,
    onBack: () -> Unit,
    onStarted: () -> Unit,
) {
    val colors = LocalSarauColors.current
    var detail by remember(albumId) { mutableStateOf<AlbumDetail?>(null) }

    LaunchedEffect(albumId) {
        runCatching { container.api.getAlbumDetail(config, albumId) }.onSuccess { detail = it }
    }

    val d = detail
    if (d == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = colors.accent)
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(34.dp),
    ) {
        Column(
            modifier = Modifier.width(280.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = rememberTvCover(container.api.coverUrl(config, d.album.coverArtId, 800)),
                contentDescription = d.album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceElevated),
            )
            Text(d.album.name, color = colors.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(d.album.artist)
                    if (d.album.year != null && d.album.year > 0) {
                        append(" · ")
                        append(d.album.year)
                    }
                },
                color = colors.inkMuted,
                fontSize = 15.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (d.tracks.isNotEmpty()) {
                            container.sendCommand(ClientCommand.SetQueueAndPlay(d.tracks, 0, config.deviceId))
                            onStarted()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Tocar")
                }
                Button(
                    onClick = {
                        if (d.tracks.isNotEmpty()) {
                            container.sendCommand(ClientCommand.SetShuffle(true))
                            container.sendCommand(ClientCommand.SetQueueAndPlay(d.tracks, d.tracks.indices.random(), config.deviceId))
                            onStarted()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.ink),
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Aleatório")
                }
            }
            Text(
                "Voltar",
                color = colors.inkSubtle,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(d.tracks, key = { idx, t -> "${t.id}-$idx" }) { idx, track ->
                var focused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (focused) colors.surfaceActive else colors.surface.copy(alpha = 0.55f))
                        .border(if (focused) 2.dp else 0.dp, if (focused) colors.accent else colors.surface, RoundedCornerShape(10.dp))
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .clickable {
                            container.sendCommand(ClientCommand.SetQueueAndPlay(d.tracks, idx, config.deviceId))
                            onStarted()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${track.trackNumber ?: idx + 1}", color = colors.inkSubtle, fontSize = 14.sp, modifier = Modifier.width(30.dp))
                    Text(track.title, color = colors.ink, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatDuration(track.durationMs), color = colors.inkMuted, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun TvProgressSection(container: SarauAppContainer, track: Track) {
    val colors = LocalSarauColors.current
    val positionMs by container.positionMs.collectAsState()
    val progress = if (track.durationMs > 0) (positionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { progress },
            color = colors.accent,
            trackColor = colors.border,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(positionMs), color = colors.inkMuted, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            Text(formatDuration(track.durationMs), color = colors.inkMuted, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun TvLyricsOrQueuePanel(
    container: SarauAppContainer,
    lyrics: Lyrics?,
    queue: List<Track>,
    currentIndex: Int?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    val positionMs by container.positionMs.collectAsState()

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface.copy(alpha = 0.65f))
            .padding(24.dp),
    ) {
        if (lyrics != null && lyrics.lines.isNotEmpty()) {
            val lyricsListState = rememberLazyListState()
            val activeIdx = if (lyrics.synced) {
                lyrics.lines.indexOfLast { (it.startMs ?: Long.MAX_VALUE) <= positionMs }
            } else -1
            LaunchedEffect(activeIdx) {
                if (activeIdx >= 0) {
                    lyricsListState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                }
            }
            LazyColumn(state = lyricsListState, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(lyrics.lines, key = { idx, line -> "${idx}-${line.startMs ?: -1}" }) { idx, line ->
                    val isCurr = idx == activeIdx
                    val color by animateColorAsState(
                        targetValue = if (isCurr) colors.accentStrong else colors.inkMuted.copy(alpha = 0.6f),
                        animationSpec = tween(220),
                        label = "tvLyricColor",
                    )
                    Text(
                        line.text.ifBlank { " " },
                        color = color,
                        fontSize = if (isCurr) 24.sp else 19.sp,
                        fontWeight = if (isCurr) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fila", color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(queue, key = { idx, t -> "${t.id}-$idx" }) { idx, t ->
                        val isCurr = idx == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurr) colors.accent.copy(alpha = 0.16f) else colors.surfaceElevated.copy(alpha = 0.35f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isCurr) {
                                EqualizerBars(isPlaying = isPlaying, color = colors.accentStrong)
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    t.title,
                                    color = if (isCurr) colors.accentStrong else colors.ink,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurr) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(t.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatDuration(t.durationMs), color = colors.inkSubtle, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvActiveLyricLine(container: SarauAppContainer, lyrics: Lyrics?) {
    val colors = LocalSarauColors.current
    if (lyrics == null || !lyrics.synced || lyrics.lines.isEmpty()) return
    val positionMs by container.positionMs.collectAsState()
    val activeIdx = lyrics.lines.indexOfLast { (it.startMs ?: Long.MAX_VALUE) <= positionMs }
    val line = lyrics.lines.getOrNull(activeIdx)?.text?.takeIf { it.isNotBlank() } ?: return

    AnimatedContent(
        targetState = line,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
        label = "tvVisLyric",
    ) { text ->
        Text(
            text,
            color = colors.accentStrong,
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TvNowPlayingStage(
    container: SarauAppContainer,
    config: SarauConfig,
    isPlaying: Boolean,
    activeDeviceName: String?,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
) {
    val colors = LocalSarauColors.current
    val snapshot by container.snapshot.collectAsState()
    val track = snapshot?.let { container.currentTrack(it) }

    if (track == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nada em reprodução. Escolha um álbum ou envie do celular.", color = colors.inkMuted, fontSize = 20.sp)
        }
        return
    }

    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    LaunchedEffect(track.id) {
        runCatching { container.api.getLyrics(config, track.id, track.artist, track.title) }
            .onSuccess { lyrics = it }
    }

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = SarauMotion.CoverScaleSpring,
        label = "tvCoverScale",
    )

    val audioBadge = buildString {
        track.suffix?.takeIf { it.isNotBlank() }?.let { append(it.lowercase()) }
        track.bitRate?.takeIf { it > 0 }?.let {
            if (isNotEmpty()) append(" ")
            append("$it kbps")
        }
        track.year?.takeIf { it > 0 }?.let {
            if (isNotEmpty()) append(" · ")
            append(it)
        }
    }

    if (fullscreen) {
        // Immersive 16:9 Cover Visualizer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            lerp(colors.bg, colors.accent, 0.34f),
                            lerp(colors.bg, colors.accent, 0.14f),
                            colors.bg,
                        )
                    )
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 56.dp, vertical = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var coverFocused by remember { mutableStateOf(false) }
                AsyncImage(
                    model = rememberTvCover(container.api.coverUrl(config, track.coverArtId, 1000)),
                    contentDescription = track.album,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(430.dp)
                        .graphicsLayer {
                            scaleX = coverScale
                            scaleY = coverScale
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .border(
                            width = if (coverFocused) 3.dp else 1.dp,
                            color = if (coverFocused) colors.accentStrong else colors.accent.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(24.dp),
                        )
                        .background(colors.surfaceElevated)
                        .onFocusChanged { coverFocused = it.isFocused }
                        .focusable()
                        .clickable { onToggleFullscreen() },
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        track.title,
                        color = colors.ink,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist,
                        color = colors.inkMuted,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.album,
                        color = colors.inkSubtle,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (audioBadge.isNotEmpty()) {
                        Text(
                            audioBadge,
                            color = colors.inkSubtle,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.surfaceElevated.copy(alpha = 0.7f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    TvActiveLyricLine(container = container, lyrics = lyrics)
                    Spacer(Modifier.height(8.dp))
                    TvProgressSection(container = container, track = track)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvControlButton(Icons.Default.SkipPrevious, "Anterior") { container.previousTrack() }
                        TvControlButton(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            if (isPlaying) "Pausar" else "Tocar",
                            primary = true,
                        ) { container.togglePlayPause() }
                        TvControlButton(Icons.Default.SkipNext, "Próxima") { container.nextTrack() }
                        TvControlButton(Icons.Default.FullscreenExit, "Sair da tela cheia") { onToggleFullscreen() }
                    }
                }
            }
        }
        return
    }

    // Standard 10-foot stage with larger cover + lyrics/queue side panel
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 38.dp, vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            var coverFocused by remember { mutableStateOf(false) }
            AsyncImage(
                model = rememberTvCover(container.api.coverUrl(config, track.coverArtId, 900)),
                contentDescription = track.album,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(340.dp)
                    .graphicsLayer {
                        scaleX = coverScale
                        scaleY = coverScale
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        width = if (coverFocused) 3.dp else 1.dp,
                        color = if (coverFocused) colors.accentStrong else colors.border.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(20.dp),
                    )
                    .background(colors.surfaceElevated)
                    .onFocusChanged { coverFocused = it.isFocused }
                    .focusable()
                    .clickable { onToggleFullscreen() },
            )
            Text(track.title, color = colors.ink, fontSize = 27.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${track.artist}  —  ${track.album}", color = colors.inkMuted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (activeDeviceName != null) {
                Text("Tocando em $activeDeviceName", color = colors.accentStrong, fontSize = 13.sp)
            }
            TvProgressSection(container = container, track = track)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                TvControlButton(Icons.Default.SkipPrevious, "Anterior") { container.previousTrack() }
                TvControlButton(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (isPlaying) "Pausar" else "Tocar",
                    primary = true,
                ) { container.togglePlayPause() }
                TvControlButton(Icons.Default.SkipNext, "Próxima") { container.nextTrack() }
                TvControlButton(Icons.Default.Fullscreen, "Tela cheia") { onToggleFullscreen() }
            }
        }

        TvLyricsOrQueuePanel(
            container = container,
            lyrics = lyrics,
            queue = snapshot?.queue.orEmpty(),
            currentIndex = snapshot?.currentIndex,
            isPlaying = isPlaying,
            modifier = Modifier.weight(0.9f),
        )
    }
}

@Composable
private fun TvControlButton(icon: ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    val colors = LocalSarauColors.current
    var focused by remember { mutableStateOf(false) }
    val btnScale by animateFloatAsState(
        targetValue = if (focused) 1.12f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "tv_ctrl_scale",
    )

    Box(
        modifier = Modifier
            .size(if (primary) 62.dp else 50.dp)
            .graphicsLayer {
                scaleX = btnScale
                scaleY = btnScale
            }
            .clip(CircleShape)
            .background(if (primary) colors.accent else colors.surfaceElevated)
            .border(if (focused) 3.dp else 0.dp, colors.ink, CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (primary) colors.accentInk else colors.ink,
            modifier = Modifier.size(if (primary) 30.dp else 24.dp),
        )
    }
}

@Composable
private fun TvDevicesSection(container: SarauAppContainer, config: SarauConfig) {
    val colors = LocalSarauColors.current
    val snapshot by container.snapshot.collectAsState()
    val devices = snapshot?.devices.orEmpty()

    LazyColumn(contentPadding = PaddingValues(36.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Dispositivos conectados", color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold) }
        items(devices, key = { it.id }) { dev ->
            var focused by remember { mutableStateOf(false) }
            val isActive = dev.id == snapshot?.activeDeviceId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isActive) colors.accent.copy(alpha = 0.2f) else colors.surface)
                    .border(if (focused) 3.dp else 0.dp, if (focused) colors.accent else colors.surface, RoundedCornerShape(14.dp))
                    .onFocusChanged { focused = it.isFocused }
                    .focusable()
                    .clickable(enabled = dev.capabilities.canPlayAudio) { container.handoffTo(dev.id) }
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(dev.name, color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    if (dev.id == config.deviceId) {
                        Text("Este Fire TV", color = colors.inkMuted, fontSize = 14.sp)
                    }
                }
                if (isActive) Icon(Icons.Default.Check, contentDescription = "Ativo", tint = colors.accentStrong)
            }
        }
    }
}

@Composable
private fun TvSettingsSection(container: SarauAppContainer, config: SarauConfig) {
    val colors = LocalSarauColors.current
    val dynamicAccent by container.dynamicAccent.collectAsState()
    var hubUrl by remember { mutableStateOf(config.hubUrl) }
    var deviceName by remember { mutableStateOf(config.deviceName) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        focusedLabelColor = colors.accentStrong,
        cursorColor = colors.accent,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.ink,
        unfocusedTextColor = colors.ink,
    )

    Column(modifier = Modifier.fillMaxSize().padding(36.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Ajustes", color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value = hubUrl, onValueChange = { hubUrl = it }, label = { Text("Endereço do Hub") }, singleLine = true, colors = fieldColors)
        OutlinedTextField(value = deviceName, onValueChange = { deviceName = it }, label = { Text("Nome do dispositivo") }, singleLine = true, colors = fieldColors)
        Text("Cor de destaque", color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(AccentTint.entries) { tint ->
                val (swatch, _, _) = accentForTint(tint, dynamicAccent)
                var focused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .border(if (focused || config.tint == tint) 2.dp else 1.dp, if (focused || config.tint == tint) colors.accent else colors.border, RoundedCornerShape(10.dp))
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .clickable { container.setTint(tint) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(swatch))
                    Spacer(Modifier.width(8.dp))
                    Text(tint.label, color = colors.ink, fontSize = 15.sp)
                }
            }
        }
        Button(
            onClick = { container.updateConfig(config.copy(hubUrl = hubUrl, deviceName = deviceName)) },
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
        ) {
            Text("Salvar e reconectar")
        }
    }
}
