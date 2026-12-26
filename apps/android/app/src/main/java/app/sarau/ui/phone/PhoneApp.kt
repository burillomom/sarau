package app.sarau.ui.phone

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import app.sarau.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.connect.ConnectionState
import app.sarau.data.AccentTint
import app.sarau.data.SarauConfig
import app.sarau.model.Album
import app.sarau.model.AlbumDetail
import app.sarau.model.AlbumLinerNotes
import app.sarau.model.AlexaRemoteStatusResponse
import app.sarau.model.Artist
import app.sarau.model.ArtistDetail
import app.sarau.model.ClientCommand
import app.sarau.model.DeviceInfo
import app.sarau.model.DeviceKind
import app.sarau.model.DownloadJob
import app.sarau.model.ExternalAlbum
import app.sarau.model.Genre
import app.sarau.model.GenreHierarchyResponse
import app.sarau.ui.components.GenreDetailHeaderExtras
import app.sarau.ui.components.GenreEditorSheet
import app.sarau.ui.components.GenreEditorTarget
import app.sarau.ui.components.GenreHierarchyManagerSheet
import app.sarau.ui.components.GenreTreeBrowser
import app.sarau.model.HomeShelf
import app.sarau.model.ListenBrainzStatus
import app.sarau.model.Lyrics
import app.sarau.model.LyricsIndexStatus
import app.sarau.model.LyricsSearchHit
import app.sarau.model.LyricsSearchResponse
import app.sarau.model.PlaybackStatus
import app.sarau.model.PlaylistDetail
import app.sarau.model.PortableAlbumBadge
import app.sarau.model.RepeatMode
import app.sarau.model.RequestDownloadBody
import app.sarau.model.SearchResults
import app.sarau.model.StarredItems
import app.sarau.model.Track
import app.sarau.model.WeatherLocation
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.components.AlbumLinerNotesCard
import app.sarau.ui.components.AlbumShareSheet
import app.sarau.ui.components.ArtistBioCard
import app.sarau.ui.components.ArtistMissingDiscographyRow
import app.sarau.ui.components.ArtistSimilarRow
import app.sarau.ui.components.ArtistTopTracksSection
import app.sarau.ui.components.AudioFormatBadge
import app.sarau.ui.components.DownloadsScreen
import app.sarau.ui.components.ExternalAlbumsSection
import app.sarau.ui.components.LyricsHitsSection
import app.sarau.ui.components.MomentCompactStrip
import app.sarau.ui.components.PartyDialog
import app.sarau.ui.components.SarauBrandLockup
import app.sarau.ui.components.SleepTimerDialog
import app.sarau.ui.components.StatsScreen
import app.sarau.ui.components.formatSleepTimerBadge
import app.sarau.ui.components.rememberLiveClock
import app.sarau.ui.theme.DynamicTintExtractor
import app.sarau.ui.theme.LocalSarauColors
import app.sarau.ui.theme.accentForTint
import app.sarau.ui.theme.formatDuration
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

sealed class PhoneScreen {
    data object Home : PhoneScreen()
    data object Albums : PhoneScreen()
    data object Artists : PhoneScreen()
    data object Genres : PhoneScreen()
    data object Search : PhoneScreen()
    data object Stats : PhoneScreen()
    data object Downloads : PhoneScreen()
    data class AlbumView(val id: String) : PhoneScreen()
    data class ArtistView(val id: String) : PhoneScreen()
    data class GenreView(val name: String) : PhoneScreen()
}

private fun formatSampleRate(hz: Int): String {
    return if (hz % 1000 == 0) {
        "${hz / 1000} kHz"
    } else {
        String.format(Locale.US, "%.1f kHz", hz / 1000.0)
    }
}

internal fun formatAudioBadge(track: Track): String {
    val parts = mutableListOf<String>()
    track.suffix?.takeIf { it.isNotBlank() }?.let { parts.add(it.uppercase(Locale.US)) }
    val depth = track.bitDepth?.takeIf { it > 0 }
    val rate = track.samplingRate?.takeIf { it > 0 }
    when {
        depth != null && rate != null -> parts.add("${depth}-bit / ${formatSampleRate(rate)}")
        depth != null -> parts.add("${depth}-bit")
        rate != null -> parts.add(formatSampleRate(rate))
    }
    track.bitRate?.takeIf { it > 0 }?.let { parts.add("$it kbps") }
    return parts.joinToString("  |  ")
}

internal fun formatAlbumDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalMinutes = (durationMs / 60_000L).toInt()
    if (totalMinutes <= 0) return ""
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format(Locale.US, "%dh %02dmin", hours, minutes)
    } else {
        "$minutes min"
    }
}

internal fun formatReleaseDate(releaseDate: String?, year: Int?): String? {
    val trimmed = releaseDate?.trim().orEmpty()
    val parts = trimmed.split("-")
    val locale = Locale.getDefault()
    if (parts.size == 3) {
        val y = parts[0].toIntOrNull()
        val m = parts[1].toIntOrNull()
        val d = parts[2].toIntOrNull()
        if (y != null && y > 0 && m != null && m in 1..12 && d != null && d in 1..31) {
            val cal = Calendar.getInstance(locale).apply {
                clear()
                set(y, m - 1, d)
            }
            return DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(cal.time)
        }
    } else if (parts.size == 2) {
        val y = parts[0].toIntOrNull()
        val m = parts[1].toIntOrNull()
        if (y != null && y > 0 && m != null && m in 1..12) {
            val cal = Calendar.getInstance(locale).apply {
                clear()
                set(y, m - 1, 1)
            }
            return SimpleDateFormat("MMM yyyy", locale).format(cal.time)
        }
    } else if (trimmed.length == 4 && trimmed.all { it.isDigit() }) {
        return trimmed
    }
    return year?.takeIf { it > 0 }?.toString()
}

internal fun formatAlbumQuality(tracks: List<Track>): String {
    if (tracks.isEmpty()) return ""
    val codec = tracks
        .mapNotNull { it.suffix?.trim()?.takeIf { s -> s.isNotEmpty() }?.uppercase(Locale.US) }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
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
    val bitRates = tracks.mapNotNull { it.bitRate?.takeIf { br -> br > 0 } }
    val avgBitRate = if (bitRates.isNotEmpty()) bitRates.average().toInt() else null

    val parts = mutableListOf<String>()
    codec?.let { parts.add(it) }
    when {
        depth != null && rate != null -> parts.add("${depth}-bit / ${formatSampleRate(rate)}")
        depth != null -> parts.add("${depth}-bit")
        rate != null -> parts.add(formatSampleRate(rate))
    }
    avgBitRate?.let { parts.add("$it kbps") }
    return parts.joinToString("  |  ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneApp(container: SarauAppContainer) {
    val colors = LocalSarauColors.current
    val config by container.config.collectAsState()
    val connection by container.connection.collectAsState()
    val snapshot by container.snapshot.collectAsState()
    val remoteVolumeHud by container.remoteVolumeHud.collectAsState()
    val errorMsg by container.errorMessage.collectAsState()

    val reducedMotion = rememberReducedMotion()
    val rootScope = rememberCoroutineScope()
    var slskdEnabled by remember { mutableStateOf(false) }
    var downloadJobs by remember { mutableStateOf<List<DownloadJob>>(emptyList()) }

    val refreshDownloads: suspend () -> Unit = {
        runCatching { container.api.getDownloads(config) }.onSuccess {
            slskdEnabled = it.enabled
            downloadJobs = it.jobs
        }
    }
    val requestDownload: (RequestDownloadBody) -> Unit = { body ->
        rootScope.launch {
            runCatching { container.api.requestAlbumDownload(config, body) }.onSuccess { job ->
                downloadJobs = listOf(job) + downloadJobs.filterNot { it.id == job.id }
            }
            refreshDownloads()
        }
    }
    LaunchedEffect(config.hubUrl, connection) {
        refreshDownloads()
    }
    LaunchedEffect(downloadJobs.any { it.isActive }, config.hubUrl) {
        if (downloadJobs.any { it.isActive }) {
            while (true) {
                kotlinx.coroutines.delay(3000L)
                refreshDownloads()
                if (downloadJobs.none { it.isActive }) break
            }
        }
    }
    val activeDownloadCount = downloadJobs.count { it.isActive }

    val rootTabs = remember {
        listOf(
            PhoneScreen.Home,
            PhoneScreen.Albums,
            PhoneScreen.Artists,
            PhoneScreen.Genres,
            PhoneScreen.Search,
        )
    }
    var backStack by remember { mutableStateOf(listOf<PhoneScreen>(PhoneScreen.Home)) }
    var isForwardNav by remember { mutableStateOf(true) }
    var tabDirection by remember { mutableIntStateOf(1) }
    val screen = backStack.last()
    val activeRootTabIndex = rootTabs.indexOf(backStack.first()).coerceAtLeast(0)
    val pushScreen: (PhoneScreen) -> Unit = { target ->
        if (backStack.last() != target) {
            isForwardNav = true
            backStack = backStack + target
        }
    }
    val selectRootTab: (PhoneScreen) -> Unit = { tab ->
        val nextIdx = rootTabs.indexOf(tab).coerceAtLeast(0)
        if (nextIdx != activeRootTabIndex) {
            tabDirection = if (nextIdx > activeRootTabIndex) 1 else -1
        }
        isForwardNav = true
        backStack = listOf(tab)
    }
    val popScreen: () -> Unit = {
        if (backStack.size > 1) {
            isForwardNav = false
            backStack = backStack.dropLast(1)
        }
    }

    var showNowPlaying by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showParty by remember { mutableStateOf(false) }

    BackHandler(enabled = !showNowPlaying && backStack.size > 1, onBack = popScreen)

    val currentTrack = snapshot?.let { container.currentTrack(it) }
    val activeDevice = snapshot?.devices?.firstOrNull { it.id == snapshot?.activeDeviceId }
    val isPlayingElsewhere = snapshot?.activeDeviceId != null && snapshot?.activeDeviceId != config.deviceId
    val isDetailScreen = screen is PhoneScreen.AlbumView ||
        screen is PhoneScreen.ArtistView ||
        screen is PhoneScreen.GenreView

    val topHeaderPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 62.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                if (reducedMotion) {
                    return@AnimatedContent fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                }
                val targetIsDetail = targetState is PhoneScreen.AlbumView ||
                    targetState is PhoneScreen.ArtistView ||
                    targetState is PhoneScreen.GenreView
                val initialIsDetail = initialState is PhoneScreen.AlbumView ||
                    initialState is PhoneScreen.ArtistView ||
                    initialState is PhoneScreen.GenreView

                if (targetIsDetail || initialIsDetail) {
                    if (isForwardNav) {
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 10 } +
                            scaleIn(initialScale = 0.97f, animationSpec = tween(240, easing = FastOutSlowInEasing)) +
                            fadeIn(tween(200))) togetherWith
                            (scaleOut(targetScale = 0.97f, animationSpec = tween(180)) + fadeOut(tween(140)))
                    } else {
                        (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 14 } +
                            scaleIn(initialScale = 0.97f, animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                            fadeIn(tween(190))) togetherWith
                            (slideOutHorizontally(tween(190, easing = FastOutSlowInEasing)) { it / 9 } + fadeOut(tween(140)))
                    }
                } else {
                    val dir = if (tabDirection >= 0) 1 else -1
                    (slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { dir * it / 16 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(130, easing = FastOutSlowInEasing)) { -dir * it / 24 } + fadeOut(tween(120)))
                }
            },
            label = "phoneScreen",
        ) { currentScreen ->
            when (currentScreen) {
                PhoneScreen.Home -> HomeTab(
                    container = container,
                    config = config,
                    topInset = topHeaderPadding,
                    onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                    onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                    onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                    onOpenSettings = { showSettings = true },
                )
                PhoneScreen.Albums -> AlbumsTab(
                    container = container,
                    config = config,
                    topInset = topHeaderPadding,
                    onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                )
                PhoneScreen.Artists -> ArtistsTab(
                    container = container,
                    config = config,
                    topInset = topHeaderPadding,
                    onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                )
                PhoneScreen.Genres -> GenresTab(
                    container = container,
                    config = config,
                    topInset = topHeaderPadding,
                    onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                )
                PhoneScreen.Search -> SearchTab(
                    container = container,
                    config = config,
                    topInset = topHeaderPadding,
                    slskdEnabled = slskdEnabled,
                    downloadJobs = downloadJobs,
                    onRequestDownload = requestDownload,
                    onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                    onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                )
                is PhoneScreen.AlbumView -> AlbumDetailScreen(
                    container = container,
                    config = config,
                    id = currentScreen.id,
                    topInset = topHeaderPadding,
                    onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                    onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                )
                is PhoneScreen.ArtistView -> ArtistDetailScreen(
                    container = container,
                    config = config,
                    id = currentScreen.id,
                    topInset = topHeaderPadding,
                    slskdEnabled = slskdEnabled,
                    downloadJobs = downloadJobs,
                    onRequestDownload = requestDownload,
                    onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                    onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                )
                is PhoneScreen.GenreView -> GenreDetailScreen(
                    container = container,
                    config = config,
                    genreName = currentScreen.name,
                    topInset = topHeaderPadding,
                    onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                    onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                )
                PhoneScreen.Stats -> Box(modifier = Modifier.padding(top = topHeaderPadding)) {
                    StatsScreen(
                        container = container,
                        onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                        onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                        onBack = { popScreen() },
                    )
                }
                PhoneScreen.Downloads -> Box(modifier = Modifier.padding(top = topHeaderPadding)) {
                    DownloadsScreen(
                        container = container,
                        onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                        onBack = { popScreen() },
                    )
                }
            }
        }

        // Architectural masthead top header
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to colors.bg.copy(alpha = if (isDetailScreen) 0.78f else 0.96f),
                            0.72f to colors.bg.copy(alpha = if (isDetailScreen) 0.34f else 0.72f),
                            1f to Color.Transparent,
                        ),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (isDetailScreen) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface.copy(alpha = 0.92f))
                        .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .bounceClickable(pressedScale = 0.92f, onClick = popScreen)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        stringResource(R.string.action_back),
                        color = colors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 2.dp),
                ) {
                    SarauBrandLockup(
                        iconSize = 23.dp,
                        wordmarkHeight = 14.dp,
                        spacing = 7.dp,
                        inkColor = colors.ink,
                        accentColor = colors.accent,
                        tileColor = colors.surface,
                    )
                }
            }

            // Unified architectural console trigger cluster
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface.copy(alpha = 0.92f))
                    .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(3.dp),
            ) {
                if (slskdEnabled) {
                    TopHeaderGlassButton(
                        highlighted = activeDownloadCount > 0,
                        onClick = { pushScreen(PhoneScreen.Downloads) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = "Downloads",
                                tint = if (activeDownloadCount > 0) colors.accentStrong else colors.ink,
                                modifier = Modifier.size(18.dp),
                            )
                            if (activeDownloadCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(5.dp)
                                        .background(colors.accent),
                                )
                            }
                        }
                    }
                }
                TopHeaderGlassButton(onClick = { pushScreen(PhoneScreen.Stats) }) {
                    Icon(
                        Icons.Rounded.BarChart,
                        contentDescription = "Resumo",
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
                TopHeaderGlassButton(onClick = { showParty = true }) {
                    Icon(
                        Icons.Rounded.Celebration,
                        contentDescription = "Modo Festa",
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
                TopHeaderGlassButton(
                    highlighted = isPlayingElsewhere,
                    onClick = { showDevices = true },
                ) {
                    Icon(
                        Icons.Default.Cast,
                        contentDescription = stringResource(R.string.action_devices),
                        tint = if (isPlayingElsewhere) colors.accentStrong else colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
                TopHeaderGlassButton(onClick = { showSettings = true }) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.nav_settings),
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

            // Unified Split-Horizon Bottom Console (Mini-Player + Concentric Navigation Dock)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AnimatedVisibility(
                    visible = currentTrack != null,
                    enter = if (reducedMotion) fadeIn(tween(120))
                    else slideInVertically(SarauMotion.SheetEnterSpring) { it / 2 } + fadeIn(tween(180)),
                    exit = if (reducedMotion) fadeOut(tween(90))
                    else slideOutVertically(tween(170, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(120)),
                ) {
                    val track = currentTrack ?: return@AnimatedVisibility
                    val miniShape = RoundedCornerShape(12.dp)
                    val miniScope = rememberCoroutineScope()
                    val miniDensity = LocalDensity.current
                    val miniDragX = remember { Animatable(0f) }
                    val miniSkipPx = remember(miniDensity) { with(miniDensity) { 56.dp.toPx() } }
                    val miniMaxDragPx = remember(miniDensity) { with(miniDensity) { 90.dp.toPx() } }
                    val miniOpenUpPx = remember(miniDensity) { with(miniDensity) { 42.dp.toPx() } }
                    var miniSwipeDir by remember { mutableIntStateOf(1) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationX = miniDragX.value
                            }
                            .shadow(10.dp, miniShape)
                            .clip(miniShape)
                            .background(colors.surface.copy(alpha = 0.98f))
                            .border(1.dp, colors.border.copy(alpha = 0.65f), miniShape)
                            .pointerInput(track.id) {
                                var lastX = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { lastX = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        lastX = dragAmount
                                        val next = (miniDragX.value + dragAmount).coerceIn(-miniMaxDragPx, miniMaxDragPx)
                                        miniScope.launch { miniDragX.snapTo(next) }
                                    },
                                    onDragEnd = {
                                        miniScope.launch {
                                            when {
                                                miniDragX.value < -miniSkipPx || lastX < -18f -> {
                                                    miniSwipeDir = 1
                                                    container.nextTrack()
                                                }
                                                miniDragX.value > miniSkipPx || lastX > 18f -> {
                                                    miniSwipeDir = -1
                                                    container.previousTrack()
                                                }
                                            }
                                            lastX = 0f
                                            miniDragX.animateTo(0f, SarauMotion.PillSlideSpring)
                                        }
                                    },
                                    onDragCancel = {
                                        lastX = 0f
                                        miniScope.launch { miniDragX.animateTo(0f, SarauMotion.PillSlideSpring) }
                                    },
                                )
                            }
                            .pointerInput(Unit) {
                                var dragUp = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { dragUp = 0f },
                                    onVerticalDrag = { change, dragAmount ->
                                        if (dragAmount < 0f || dragUp < 0f) {
                                            change.consume()
                                            dragUp = (dragUp + dragAmount).coerceAtMost(0f)
                                        }
                                    },
                                    onDragEnd = {
                                        if (dragUp < -miniOpenUpPx) showNowPlaying = true
                                        dragUp = 0f
                                    },
                                    onDragCancel = { dragUp = 0f },
                                )
                            }
                            .clickable { showNowPlaying = true },
                    ) {
                        // Top razor datum progress line
                        MiniPlayerProgressBar(container = container, durationMs = track.durationMs)

                        if (isPlayingElsewhere && activeDevice != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(modifier = Modifier.size(4.dp).background(colors.accent))
                                    Text(
                                        "Tocando em ${activeDevice.name}",
                                        color = colors.accentStrong,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    "Ouvir aqui",
                                    color = colors.accentStrong,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable { container.handoffHere() }
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }

                        val cover = container.api.coverUrl(config, track.coverArtId, 160)
                        val isPlaying = snapshot?.status == PlaybackStatus.PLAYING
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverThumb(cover, size = 42.dp)
                            Spacer(Modifier.width(10.dp))
                            AnimatedContent(
                                targetState = track.id,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                                    } else {
                                        val dir = if (miniSwipeDir >= 0) 1 else -1
                                        (slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { dir * 12 } + fadeIn(tween(180))) togetherWith
                                            (slideOutHorizontally(tween(110, easing = FastOutSlowInEasing)) { -dir * 12 } + fadeOut(tween(110)))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                label = "miniTrackInfo",
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        track.title,
                                        color = colors.ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        track.artist,
                                        color = colors.inkMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(width = 38.dp, height = 34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.accent)
                                    .bounceClickable(pressedScale = 0.90f, haptic = true) { container.togglePlayPause() },
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedContent(
                                    targetState = isPlaying,
                                    transitionSpec = {
                                        (scaleIn(initialScale = 0.9f, animationSpec = tween(110)) + fadeIn(tween(110))) togetherWith
                                            (scaleOut(targetScale = 0.9f, animationSpec = tween(90)) + fadeOut(tween(90)))
                                    },
                                    label = "miniPlayIcon",
                                ) { playing ->
                                    Icon(
                                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (playing) "Pausar" else "Tocar",
                                        tint = colors.accentInk,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                translationX = if (!playing) 1.dp.toPx() else 0f
                                            },
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .bounceClickable(pressedScale = 0.90f, haptic = true) {
                                        miniSwipeDir = 1
                                        container.nextTrack()
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Próxima", tint = colors.ink, modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                }

                // Liquid sliding floating navigation dock
                val dockItems = listOf(
                    DockItem(PhoneScreen.Home, stringResource(R.string.nav_home), Icons.Default.Home),
                    DockItem(PhoneScreen.Albums, stringResource(R.string.nav_albums), Icons.Default.Album),
                    DockItem(PhoneScreen.Artists, stringResource(R.string.nav_artists), Icons.Default.Person),
                    DockItem(PhoneScreen.Genres, stringResource(R.string.nav_genres), Icons.Default.Style),
                    DockItem(PhoneScreen.Search, stringResource(R.string.nav_search), Icons.Default.Search),
                )
                SlidingFloatingDock(
                    items = dockItems,
                    selectedIndex = activeRootTabIndex,
                    dimmed = isDetailScreen,
                    onSelect = { idx ->
                        rootTabs.getOrNull(idx)?.let(selectRootTab)
                    },
                )
            }

            if (errorMsg != null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 60.dp, start = 14.dp, end = 14.dp),
                    color = colors.surfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(errorMsg.orEmpty(), color = colors.danger, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { container.clearError() }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar", tint = colors.inkMuted)
                        }
                    }
                }
            }
        }

    AnimatedVisibility(
        visible = showNowPlaying && currentTrack != null,
        enter = slideInVertically(animationSpec = SarauMotion.SheetEnterSpring, initialOffsetY = { it }) + fadeIn(tween(180)),
        exit = slideOutVertically(animationSpec = tween(240, easing = FastOutSlowInEasing), targetOffsetY = { it }) + fadeOut(tween(160)),
    ) {
        if (currentTrack != null) {
            NowPlayingFullScreen(
                container = container,
                config = config,
                track = currentTrack,
                isPlaying = snapshot?.status == PlaybackStatus.PLAYING,
                shuffle = snapshot?.shuffle ?: false,
                repeat = snapshot?.repeat ?: RepeatMode.OFF,
                activeDeviceName = activeDevice?.name ?: "Dispositivos",
                onDismiss = { showNowPlaying = false },
                onOpenDevices = { showDevices = true },
                onOpenQueue = { showQueue = true },
                onOpenArtist = { artistId ->
                    showNowPlaying = false
                    pushScreen(PhoneScreen.ArtistView(artistId))
                },
                onOpenAlbum = { albumId ->
                    showNowPlaying = false
                    pushScreen(PhoneScreen.AlbumView(albumId))
                },
            )
        }
    }

    if (showDevices) {
        val deviceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showDevices = false },
            sheetState = deviceSheetState,
            containerColor = colors.surfaceElevated,
        ) {
            DeviceSheetContent(
                devices = snapshot?.devices.orEmpty(),
                activeDeviceId = snapshot?.activeDeviceId,
                myDeviceId = config.deviceId,
                volume = snapshot?.volume ?: 80,
                onVolumeChange = { container.setVolume(it) },
                onSelect = { id ->
                    container.handoffTo(id)
                    showDevices = false
                },
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        RemoteVolumeHudOverlay(
            hud = remoteVolumeHud,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    if (showQueue) {
        val queue = snapshot?.queue.orEmpty()
        val currIdx = snapshot?.currentIndex
        val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            sheetState = queueSheetState,
            containerColor = colors.surfaceElevated,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Fila (${queue.size})", color = colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = {
                        container.sendCommand(ClientCommand.ClearQueue)
                        showQueue = false
                    }) {
                        Text("Limpar", color = colors.danger)
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().height(380.dp)) {
                    itemsIndexed(queue, key = { idx, t -> "${t.id}-$idx" }) { idx, t ->
                        val isCurr = idx == currIdx
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isCurr) colors.accent.copy(alpha = 0.12f) else colors.surfaceElevated)
                                .clickable {
                                    container.sendCommand(ClientCommand.JumpToIndex(idx))
                                    showQueue = false
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    t.title,
                                    color = if (isCurr) colors.accentStrong else colors.ink,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurr) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(t.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1)
                            }
                            if (!isCurr) {
                                IconButton(
                                    onClick = { container.sendCommand(ClientCommand.MoveQueueItem(idx, idx - 1)) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir", tint = colors.inkMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { container.sendCommand(ClientCommand.MoveQueueItem(idx, idx + 1)) },
                                    enabled = idx < queue.lastIndex,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Descer", tint = colors.inkMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { container.sendCommand(ClientCommand.RemoveFromQueue(idx)) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remover", tint = colors.inkSubtle, modifier = Modifier.size(16.dp))
                                }
                            } else {
                                Text(formatDuration(t.durationMs), color = colors.accentStrong, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            container = container,
            config = config,
            onDismiss = { showSettings = false },
        )
    }

    if (showParty) {
        PartyDialog(
            container = container,
            onDismiss = { showParty = false },
        )
    }
}

@Composable
internal fun TopHeaderGlassButton(
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LocalSarauColors.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(
                if (highlighted) colors.accent.copy(alpha = 0.18f)
                else Color.Transparent,
            )
            .bounceClickable(pressedScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

internal data class HomeMixCardSpec(
    val key: String,
    val title: String,
    val subtitle: String,
    val tintFactor: Float,
    val coverArtId: String? = null,
    val kind: String,
    val id: String? = null,
    val genre: String? = null,
)

@Composable
internal fun MixHeroCard(
    spec: HomeMixCardSpec,
    container: SarauAppContainer,
    config: SarauConfig,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSarauColors.current
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = Modifier
            .width(204.dp)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border.copy(alpha = 0.55f), shape)
            .bounceClickable(pressedScale = 0.96f) { if (!busy) onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val coverUrl = container.api.coverUrl(config, spec.coverArtId, 160)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(colors.surfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = rememberCoverRequest(coverUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.Shuffle,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                spec.title,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                spec.subtitle,
                color = colors.inkMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(colors.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    color = colors.accentStrong,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.action_play),
                    tint = colors.accentStrong,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

internal fun resolveLeadAlbum(shelf: HomeShelf, liveTrack: Track?): Album? {
    if (liveTrack != null) {
        val matched = (shelf.recent + shelf.newest + shelf.frequent + shelf.random)
            .firstOrNull { it.id == liveTrack.albumId }
        if (matched != null) return matched
        return Album(
            id = liveTrack.albumId.orEmpty(),
            name = liveTrack.album.ifBlank { liveTrack.title },
            artist = liveTrack.artist,
            artistId = liveTrack.artistId,
            year = liveTrack.year,
            coverArtId = liveTrack.coverArtId,
            audioFormat = liveTrack.suffix?.takeIf { it.isNotBlank() }?.uppercase(Locale.US),
        )
    }
    return shelf.recent.firstOrNull()
        ?: shelf.newest.firstOrNull()
        ?: shelf.frequent.firstOrNull()
        ?: shelf.random.firstOrNull()
}

@Composable
internal fun HomeLeadGatefoldCard(
    album: Album,
    container: SarauAppContainer,
    config: SarauConfig,
    onOpenAlbum: (String) -> Unit,
    liveTrack: Track? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    var playingLead by remember(album.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val isLive = liveTrack != null
    val targetAlbumId = liveTrack?.albumId?.takeIf { it.isNotBlank() } ?: album.id.takeIf { it.isNotBlank() }
    val coverArtId = liveTrack?.coverArtId ?: album.coverArtId
    val albumTitle = album.name.ifBlank { liveTrack?.album?.ifBlank { liveTrack.title }.orEmpty() }
    val artistName = liveTrack?.artist?.ifBlank { album.artist } ?: album.artist
    val year = album.year ?: liveTrack?.year
    val audioFormat = album.audioFormat?.takeIf { it.isNotBlank() }
        ?: liveTrack?.suffix?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border.copy(alpha = 0.6f), shape)
            .bounceClickable(pressedScale = 0.98f) {
                if (targetAlbumId != null) onOpenAlbum(targetAlbumId)
            }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceElevated)
                .border(1.dp, colors.ink.copy(alpha = 0.08f), RoundedCornerShape(6.dp)),
        ) {
            AsyncImage(
                model = rememberCoverRequest(container.api.coverUrl(config, coverArtId, 480)),
                contentDescription = albumTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isLive && isPlaying) {
                    EqualizerBars(
                        isPlaying = true,
                        color = colors.accent,
                        modifier = Modifier.size(width = 12.dp, height = 11.dp),
                    )
                } else {
                    Box(modifier = Modifier.size(5.dp).background(colors.accent))
                }
                Text(
                    text = when {
                        isLive && isPlaying -> "Na vitrola"
                        isLive -> "Pausado na vitrola"
                        else -> "Último na vitrola"
                    },
                    color = if (isLive && isPlaying) colors.accentStrong else colors.inkSubtle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                albumTitle,
                color = colors.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                artistName,
                color = colors.inkMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (liveTrack != null) {
                val trackPrefix = liveTrack.trackNumber?.takeIf { it > 0 }?.let {
                    String.format(Locale.US, "%02d  ", it)
                }.orEmpty()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.border.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Box(modifier = Modifier.size(4.dp).background(colors.accent))
                    Text(
                        text = "$trackPrefix${liveTrack.title}",
                        color = colors.ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                year?.takeIf { it > 0 }?.let { y ->
                    Text(y.toString(), color = colors.inkSubtle, fontSize = 11.sp)
                }
                audioFormat?.let { fmt ->
                    if (year != null && year > 0) {
                        Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                    }
                    Text(
                        fmt,
                        color = colors.accentStrong,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.accent)
                    .bounceClickable(pressedScale = 0.94f, haptic = true) {
                        if (isLive) {
                            container.togglePlayPause()
                        } else if (!playingLead && targetAlbumId != null) {
                            playingLead = true
                            scope.launch {
                                runCatching { container.api.getAlbumDetail(config, targetAlbumId) }
                                    .onSuccess { d ->
                                        if (d.tracks.isNotEmpty()) {
                                            container.sendCommand(ClientCommand.SetShuffle(false))
                                            container.playTracks(d.tracks, 0)
                                        }
                                    }
                                playingLead = false
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                if (!isLive && playingLead) {
                    CircularProgressIndicator(
                        color = colors.accentInk,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(13.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (isLive && isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = colors.accentInk,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = when {
                        isLive && isPlaying -> "Pausar"
                        isLive -> "Continuar"
                        else -> "Tocar disco"
                    },
                    color = colors.accentInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun HomeRankedLedger(
    title: String,
    albums: List<Album>,
    container: SarauAppContainer,
    config: SarauConfig,
    onOpenAlbum: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) return
    val colors = LocalSarauColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            title,
            color = colors.ink,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
        ) {
            albums.take(5).forEachIndexed { idx, album ->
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
                        .clickable { onOpenAlbum(album.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        String.format(Locale.US, "%02d", idx + 1),
                        color = if (idx == 0) colors.accentStrong else colors.inkSubtle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(22.dp),
                    )
                    CoverThumb(container.api.coverUrl(config, album.coverArtId, 160), size = 44.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            album.name,
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            album.artist,
                            color = colors.inkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    album.year?.takeIf { it > 0 }?.let { y ->
                        Text(y.toString(), color = colors.inkSubtle, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TopArtistsCarousel(
    title: String,
    artists: List<Artist>,
    container: SarauAppContainer,
    config: SarauConfig,
    onOpenArtist: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            title,
            color = colors.ink,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(artists, key = { it.id }) { artist ->
                val portraitShape = RoundedCornerShape(8.dp)
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .width(114.dp)
                        .clip(portraitShape)
                        .bounceClickable(pressedScale = 0.96f) { onOpenArtist(artist.id) }
                        .padding(vertical = 2.dp),
                ) {
                    val coverUrl = container.api.coverUrl(config, artist.coverArtId, 400)
                    if (coverUrl != null) {
                        AsyncImage(
                            model = rememberCoverRequest(coverUrl),
                            contentDescription = artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(114.dp)
                                .clip(portraitShape)
                                .background(colors.surfaceElevated)
                                .border(1.dp, colors.border.copy(alpha = 0.5f), portraitShape),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(114.dp)
                                .clip(portraitShape)
                                .background(colors.surfaceElevated)
                                .border(1.dp, colors.border.copy(alpha = 0.5f), portraitShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                artist.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                color = colors.accentStrong,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        artist.name,
                        color = colors.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun OfflineModeBanner(
    downloadedCount: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = colors.inkMuted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (downloadedCount > 0) {
                    "Modo offline · $downloadedCount ${if (downloadedCount == 1) "álbum baixado" else "álbuns baixados"}"
                } else {
                    "Sem conexão com o servidor"
                },
                color = colors.inkMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "Reconectar",
            color = colors.accentStrong,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .bounceClickable(pressedScale = 0.94f, onClick = onRetry)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun HomeTab(
    container: SarauAppContainer,
    config: SarauConfig,
    topInset: androidx.compose.ui.unit.Dp,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val weather by container.weather.collectAsState()
    val connection by container.connection.collectAsState()
    val offlineIdx by container.offlineStore.index.collectAsState()
    val snapshot by container.snapshot.collectAsState()
    val liveTrack = snapshot?.let { container.currentTrack(it) }
    val isPlaying = snapshot?.status == PlaybackStatus.PLAYING
    val clock = rememberLiveClock()
    var shelf by remember { mutableStateOf<HomeShelf?>(null) }
    var randomAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var rerolling by remember { mutableStateOf(false) }
    var rerollTurns by remember { mutableIntStateOf(0) }
    val reducedMotion = rememberReducedMotion()
    val rerollRotation by animateFloatAsState(
        targetValue = if (reducedMotion) 0f else rerollTurns * 360f,
        animationSpec = SarauMotion.RerollSpring,
        label = "homeRerollSpin",
    )
    var busyMixKey by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    val emptyLibMsg = stringResource(R.string.empty_library)
    val offlineAlbums = remember(offlineIdx) { container.offlineStore.offlineAlbums() }

    LaunchedEffect(config.hubUrl, config.authToken, reloadTick) {
        loading = true
        err = null
        runCatching { container.api.getHome(config) }
            .onSuccess {
                shelf = it
                randomAlbums = it.random
            }
            .onFailure { err = it.message ?: emptyLibMsg }
        loading = false
    }

    LaunchedEffect(connection) {
        if (connection == ConnectionState.CONNECTED && shelf == null && !loading) {
            reloadTick += 1
        }
    }

    LaunchedEffect(liveTrack?.albumId, liveTrack?.id) {
        if (shelf != null && liveTrack != null) {
            kotlinx.coroutines.delay(1500)
            runCatching { container.api.getHome(config) }
                .onSuccess { shelf = it }
        }
    }

    val playMix: (HomeMixCardSpec) -> Unit = { spec ->
        busyMixKey = spec.key
        scope.launch {
            runCatching {
                container.api.getMix(
                    config = config,
                    kind = spec.kind,
                    id = spec.id,
                    genre = spec.genre,
                    size = 40,
                )
            }.onSuccess { mix ->
                if (mix.tracks.isNotEmpty()) {
                    if (spec.kind == "albums" || spec.kind == "artist") {
                        container.sendCommand(ClientCommand.SetShuffle(false))
                    }
                    container.playTracks(mix.tracks, 0)
                }
            }
            busyMixKey = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to lerp(colors.bg, colors.accent, 0.06f),
                        0.30f to colors.bg,
                        1f to colors.bg,
                    ),
                ),
            ),
    ) {
        when {
            loading -> LoadingBox()
            err != null -> {
                val rows = remember(offlineAlbums) { offlineAlbums.chunked(2) }
                LazyColumn(
                    contentPadding = PaddingValues(top = topInset + 8.dp, bottom = 186.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (config.showMomentCard) {
                        item {
                            MomentCompactStrip(
                                clock = clock,
                                weather = weather,
                                onConfigureCity = onOpenSettings,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    item {
                        OfflineModeBanner(
                            downloadedCount = offlineAlbums.size,
                            onRetry = {
                                container.connect.start(config)
                                reloadTick += 1
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    if (offlineAlbums.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Nenhum álbum baixado ainda.",
                                    color = colors.ink,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Baixe álbuns enquanto estiver conectado ao servidor para ouvir offline.",
                                    color = colors.inkMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Baixados no dispositivo",
                                    color = colors.ink,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.accent.copy(alpha = 0.16f))
                                        .bounceClickable(pressedScale = 0.94f) {
                                            val allTracks = container.offlineStore.downloadedAlbums().flatMap { it.tracks }
                                            if (allTracks.isNotEmpty()) {
                                                container.playTracks(allTracks.shuffled(), 0)
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Shuffle,
                                        contentDescription = null,
                                        tint = colors.accentStrong,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Tocar tudo",
                                        color = colors.accentStrong,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        items(rows) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                val cardShape = RoundedCornerShape(14.dp)
                                for (album in row) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(cardShape)
                                            .bounceClickable(pressedScale = 0.96f) { onOpenAlbum(album.id) },
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(cardShape)
                                                .background(colors.surfaceElevated),
                                        ) {
                                            AsyncImage(
                                                model = rememberCoverRequest(container.api.coverUrl(config, album.coverArtId, 600)),
                                                contentDescription = album.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            album.audioFormat?.let { fmt ->
                                                AudioFormatBadge(
                                                    format = fmt,
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(7.dp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(7.dp))
                                        Text(
                                            album.name,
                                            color = colors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            album.artist,
                                            color = colors.inkMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (row.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            shelf != null -> {
                val s = shelf!!
                val discoveryTitle = stringResource(R.string.mix_discovery)
                val discoverySub = stringResource(R.string.mix_discovery_sub)
                val albumMixTitle = stringResource(R.string.mix_albums)
                val albumMixSub = stringResource(R.string.mix_albums_sub)
                val genreMixSub = stringResource(R.string.mix_genre_sub)
                val artistMixSub = stringResource(R.string.mix_artist_sub)

                val mixCards = remember(s, discoveryTitle, discoverySub, albumMixTitle, albumMixSub, genreMixSub, artistMixSub) {
                    buildList {
                        add(
                            HomeMixCardSpec(
                                key = "random",
                                title = discoveryTitle,
                                subtitle = discoverySub,
                                tintFactor = 0.28f,
                                coverArtId = s.random.firstOrNull()?.coverArtId,
                                kind = "random",
                            ),
                        )
                        add(
                            HomeMixCardSpec(
                                key = "albums",
                                title = albumMixTitle,
                                subtitle = albumMixSub,
                                tintFactor = 0.20f,
                                coverArtId = s.random.getOrNull(1)?.coverArtId ?: s.newest.firstOrNull()?.coverArtId,
                                kind = "albums",
                            ),
                        )
                        s.topGenres.take(2).forEachIndexed { idx, genre ->
                            add(
                                HomeMixCardSpec(
                                    key = "genre-${genre.name}",
                                    title = genre.name,
                                    subtitle = genreMixSub,
                                    tintFactor = if (idx == 0) 0.24f else 0.16f,
                                    kind = "genre",
                                    genre = genre.name,
                                ),
                            )
                        }
                        s.topArtists.take(2).forEachIndexed { idx, artist ->
                            add(
                                HomeMixCardSpec(
                                    key = "artist-${artist.id}",
                                    title = artist.name,
                                    subtitle = artistMixSub,
                                    tintFactor = if (idx == 0) 0.22f else 0.15f,
                                    coverArtId = artist.coverArtId,
                                    kind = "artist",
                                    id = artist.id,
                                ),
                            )
                        }
                    }
                }

                val leadAlbum = resolveLeadAlbum(s, liveTrack)
                val recentShelf = s.recent.filter { it.id != leadAlbum?.id }

                LazyColumn(
                    contentPadding = PaddingValues(top = topInset + 6.dp, bottom = 190.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    if (config.showMomentCard) {
                        item {
                            MomentCompactStrip(
                                clock = clock,
                                weather = weather,
                                onConfigureCity = onOpenSettings,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    if (leadAlbum != null) {
                        item {
                            HomeLeadGatefoldCard(
                                album = leadAlbum,
                                container = container,
                                config = config,
                                onOpenAlbum = onOpenAlbum,
                                liveTrack = liveTrack,
                                isPlaying = isPlaying,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Sessões do acervo",
                                color = colors.ink,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(mixCards, key = { it.key }) { spec ->
                                    MixHeroCard(
                                        spec = spec,
                                        container = container,
                                        config = config,
                                        busy = busyMixKey == spec.key,
                                        onClick = { playMix(spec) },
                                    )
                                }
                            }
                        }
                    }
                    if (recentShelf.isNotEmpty()) {
                        item {
                            AlbumCarousel(
                                title = stringResource(R.string.section_recently_played),
                                albums = recentShelf,
                                container = container,
                                config = config,
                                onOpenAlbum = onOpenAlbum,
                                edgeToEdge = true,
                            )
                        }
                    }
                    if (s.newest.isNotEmpty()) {
                        item {
                            AlbumCarousel(
                                title = stringResource(R.string.section_recently_added),
                                albums = s.newest,
                                container = container,
                                config = config,
                                onOpenAlbum = onOpenAlbum,
                                edgeToEdge = true,
                            )
                        }
                    }
                    if (s.frequent.isNotEmpty()) {
                        item {
                            HomeRankedLedger(
                                title = stringResource(R.string.section_most_played),
                                albums = s.frequent,
                                container = container,
                                config = config,
                                onOpenAlbum = onOpenAlbum,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    if (randomAlbums.isNotEmpty()) {
                        item {
                            AlbumCarousel(
                                title = stringResource(R.string.section_random_albums),
                                albums = randomAlbums,
                                container = container,
                                config = config,
                                onOpenAlbum = onOpenAlbum,
                                edgeToEdge = true,
                                trailingAction = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                            .bounceClickable(pressedScale = 0.94f, haptic = true) {
                                                if (!rerolling) {
                                                    rerollTurns += 1
                                                    rerolling = true
                                                    scope.launch {
                                                        runCatching { container.api.getAlbums(config, kind = "random", size = 14) }
                                                            .onSuccess { if (it.isNotEmpty()) randomAlbums = it }
                                                        rerolling = false
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = stringResource(R.string.action_reroll),
                                            tint = colors.accentStrong,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .graphicsLayer { rotationZ = rerollRotation },
                                        )
                                        Text(
                                            stringResource(R.string.action_reroll),
                                            color = colors.inkMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                },
                            )
                        }
                    }
                    if (s.topArtists.isNotEmpty()) {
                        item {
                            TopArtistsCarousel(
                                title = stringResource(R.string.section_top_artists),
                                artists = s.topArtists,
                                container = container,
                                config = config,
                                onOpenArtist = onOpenArtist,
                            )
                        }
                    }
                    if (s.topGenres.isNotEmpty()) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(s.topGenres, key = { it.name }) { genre ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                            .bounceClickable(pressedScale = 0.95f) { onOpenGenre(genre.name) }
                                            .padding(horizontal = 11.dp, vertical = 7.dp),
                                    ) {
                                        Box(modifier = Modifier.size(4.dp).background(colors.accent))
                                        Text(
                                            genre.name,
                                            color = colors.ink,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (offlineAlbums.isNotEmpty()) {
                        item {
                            AlbumCarousel(
                                title = "Baixados no dispositivo",
                                albums = offlineAlbums,
                                container = container,
                                config = config,
                                onOpenAlbum = onOpenAlbum,
                                edgeToEdge = true,
                            )
                        }
                    }
                    if (s.recent.isEmpty() && s.newest.isEmpty() && randomAlbums.isEmpty()) {
                        item {
                            Text(
                                emptyLibMsg,
                                color = colors.inkMuted,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun PortableDeviceBadgesRow(
    badges: List<PortableAlbumBadge>,
    compact: Boolean,
    centered: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (badges.isEmpty()) return
    val colors = LocalSarauColors.current
    val horizontalArr = if (centered) {
        Arrangement.spacedBy(if (compact) 4.dp else 6.dp, Alignment.CenterHorizontally)
    } else {
        Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    }
    FlowRow(
        horizontalArrangement = horizontalArr,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        badges.forEach { badge ->
            val bg = if (badge.synced) colors.ok.copy(alpha = 0.16f) else colors.surfaceElevated
            val fg = if (badge.synced) colors.ok else colors.inkSubtle
            val borderCol = if (badge.synced) colors.ok.copy(alpha = 0.42f) else colors.border.copy(alpha = 0.45f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(bg)
                    .border(1.dp, borderCol, RoundedCornerShape(4.dp))
                    .padding(
                        horizontal = if (compact) 5.dp else 8.dp,
                        vertical = if (compact) 2.dp else 4.dp,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 5.dp else 6.dp)
                        .clip(CircleShape)
                        .then(
                            if (badge.synced) Modifier.background(fg)
                            else Modifier.border(1.dp, fg, CircleShape),
                        ),
                )
                Text(
                    text = if (compact) {
                        badge.shortLabel
                    } else if (badge.synced) {
                        "No ${badge.shortLabel}"
                    } else {
                        "Na fila · ${badge.shortLabel}"
                    },
                    color = fg,
                    fontSize = if (compact) 9.sp else 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun AlbumCarousel(
    title: String,
    albums: List<Album>,
    container: SarauAppContainer,
    config: SarauConfig,
    onOpenAlbum: (String) -> Unit,
    edgeToEdge: Boolean = false,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val colors = LocalSarauColors.current
    val portableDevices by container.portableAlbumDevices.collectAsState()
    val horizontalPad = if (edgeToEdge) 16.dp else 0.dp
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = colors.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            trailingAction?.invoke()
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(albums, key = { it.id }) { album ->
                val shape = RoundedCornerShape(6.dp)
                Column(
                    modifier = Modifier
                        .width(164.dp)
                        .clip(shape)
                        .bounceClickable(pressedScale = 0.96f) { onOpenAlbum(album.id) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(shape)
                            .background(colors.surfaceElevated)
                            .border(1.dp, colors.ink.copy(alpha = 0.08f), shape),
                    ) {
                        AsyncImage(
                            model = rememberCoverRequest(container.api.coverUrl(config, album.coverArtId, 480)),
                            contentDescription = album.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        album.audioFormat?.let { fmt ->
                            AudioFormatBadge(
                                format = fmt,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(album.name, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            album.artist,
                            color = colors.inkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                        )
                        album.year?.takeIf { it > 0 }?.let { y ->
                            Text(
                                y.toString(),
                                color = colors.inkSubtle,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                    portableDevices[album.id]?.takeIf { it.isNotEmpty() }?.let { badges ->
                        Spacer(Modifier.height(4.dp))
                        PortableDeviceBadgesRow(badges = badges, compact = true)
                    }
                }
            }
        }
    }
}

internal val ALBUM_SORT_OPTIONS = listOf(
    "by_year_desc" to "Lançamento ↓",
    "by_year_asc" to "Ano ↑",
    "newest" to "Adicionados",
    "recent" to "Tocados",
    "frequent" to "Mais ouvidos",
    "alphabetical_name" to "Álbum A–Z",
    "alphabetical_artist" to "Artista A–Z",
    "random" to "Aleatório",
    "offline" to "Baixados",
)

@Composable
internal fun AlbumCatalogGrid(
    albums: List<Album>,
    container: SarauAppContainer,
    config: SarauConfig,
    columns: Int = 2,
    topPadding: androidx.compose.ui.unit.Dp = 6.dp,
    headerContent: (@Composable () -> Unit)? = null,
    onOpenAlbum: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val portableDevices by container.portableAlbumDevices.collectAsState()
    val coverSize = if (columns <= 2) 600 else 400
    val shape = RoundedCornerShape(6.dp)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = 190.dp),
        horizontalArrangement = Arrangement.spacedBy(if (columns <= 2) 14.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (columns <= 2) 20.dp else 18.dp),
    ) {
        if (headerContent != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                headerContent()
            }
        }
        items(albums, key = { it.id }) { album ->
            Column(
                modifier = Modifier
                    .clip(shape)
                    .bounceClickable(pressedScale = 0.96f) { onOpenAlbum(album.id) },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(shape)
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.ink.copy(alpha = 0.08f), shape),
                ) {
                    AsyncImage(
                        model = rememberCoverRequest(container.api.coverUrl(config, album.coverArtId, coverSize)),
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    album.audioFormat?.let { fmt ->
                        AudioFormatBadge(
                            format = fmt,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    album.name,
                    color = colors.ink,
                    fontSize = if (columns <= 2) 14.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        album.artist,
                        color = colors.inkMuted,
                        fontSize = if (columns <= 2) 12.sp else 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                    )
                    if (album.year != null && album.year > 0) {
                        Text(
                            album.year.toString(),
                            color = colors.inkSubtle,
                            fontSize = if (columns <= 2) 11.sp else 10.sp,
                            maxLines = 1,
                        )
                    }
                }
                portableDevices[album.id]?.takeIf { it.isNotEmpty() }?.let { badges ->
                    Spacer(Modifier.height(4.dp))
                    PortableDeviceBadgesRow(badges = badges, compact = true)
                }
            }
        }
    }
}

@Composable
private fun AlbumsTab(
    container: SarauAppContainer,
    config: SarauConfig,
    topInset: androidx.compose.ui.unit.Dp,
    onOpenAlbum: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val offlineIdx by container.offlineStore.index.collectAsState()
    var sortKind by remember { mutableStateOf("by_year_desc") }
    var gridColumns by remember { mutableStateOf(2) }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var offlineFallback by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var mixing by remember { mutableStateOf(false) }

    LaunchedEffect(config.hubUrl, config.authToken, sortKind, offlineIdx, reloadTick) {
        if (sortKind == "offline") {
            albums = container.offlineStore.offlineAlbums()
            offlineFallback = false
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching { container.api.getAlbums(config, kind = sortKind, size = 180) }
            .onSuccess {
                albums = it
                offlineFallback = false
            }
            .onFailure {
                albums = container.offlineStore.offlineAlbums()
                offlineFallback = true
            }
        loading = false
    }

    val controlsHeader: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (offlineFallback) {
                OfflineModeBanner(
                    downloadedCount = albums.size,
                    onRetry = {
                        container.connect.start(config)
                        reloadTick += 1
                    },
                )
            }
            LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent.copy(alpha = 0.16f))
                        .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        .bounceClickable(pressedScale = 0.94f) {
                            if (!mixing) {
                                mixing = true
                                scope.launch {
                                    runCatching { container.api.getMix(config, kind = "albums", size = 40) }
                                        .onSuccess {
                                            if (it.tracks.isNotEmpty()) {
                                                container.sendCommand(ClientCommand.SetShuffle(false))
                                                container.playTracks(it.tracks, 0)
                                            }
                                        }
                                    mixing = false
                                }
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    if (mixing) {
                        CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                    } else {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = null,
                            tint = colors.accentStrong,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        stringResource(R.string.action_mix),
                        color = colors.accentStrong,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .bounceClickable(pressedScale = 0.94f) { gridColumns = if (gridColumns == 2) 3 else 2 }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        if (gridColumns == 2) Icons.Default.GridView else Icons.Default.ViewModule,
                        contentDescription = stringResource(R.string.action_grid_density),
                        tint = colors.inkMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        "${gridColumns}×",
                        color = colors.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            items(ALBUM_SORT_OPTIONS, key = { it.first }) { (kind, label) ->
                val selected = sortKind == kind
                Text(
                    label,
                    color = if (selected) colors.accentInk else colors.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) colors.accent else colors.surface)
                        .border(
                            1.dp,
                            if (selected) colors.accent else colors.border.copy(alpha = 0.55f),
                            RoundedCornerShape(6.dp),
                        )
                        .bounceClickable(pressedScale = 0.94f) { sortKind = kind }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                )
            }
        }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to lerp(colors.bg, colors.accent, 0.06f),
                        0.26f to colors.bg,
                        1f to colors.bg,
                    ),
                ),
            ),
    ) {
        if (loading) {
            Column(modifier = Modifier.fillMaxSize().padding(top = topInset + 4.dp, start = 16.dp, end = 16.dp)) {
                controlsHeader()
                LoadingBox()
            }
        } else if (albums.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize().padding(top = topInset + 4.dp, start = 16.dp, end = 16.dp)) {
                controlsHeader()
                MessageBox("Nenhum álbum encontrado.")
            }
        } else {
            AlbumCatalogGrid(
                albums = albums,
                container = container,
                config = config,
                columns = gridColumns,
                topPadding = topInset + 4.dp,
                headerContent = controlsHeader,
                onOpenAlbum = onOpenAlbum,
            )
        }
    }
}

@Composable
private fun ArtistsTab(
    container: SarauAppContainer,
    config: SarauConfig,
    topInset: androidx.compose.ui.unit.Dp,
    onOpenArtist: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(config.hubUrl, config.authToken) {
        loading = true
        runCatching { container.api.getArtists(config) }
            .onSuccess { artists = it }
            .onFailure { artists = container.offlineStore.offlineArtists() }
        loading = false
    }

    when {
        loading -> LoadingBox()
        artists.isEmpty() -> MessageBox("Nenhum artista encontrado.")
        else -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topInset + 8.dp, bottom = 186.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(artists, key = { it.id }) { artist ->
                    val portraitShape = RoundedCornerShape(8.dp)
                    Column(
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier
                            .clip(portraitShape)
                            .bounceClickable(pressedScale = 0.95f) { onOpenArtist(artist.id) }
                            .padding(vertical = 2.dp),
                    ) {
                        val coverUrl = container.api.coverUrl(config, artist.coverArtId, 280)
                        if (coverUrl != null) {
                            AsyncImage(
                                model = rememberCoverRequest(coverUrl),
                                contentDescription = artist.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(portraitShape)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.border.copy(alpha = 0.5f), portraitShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(portraitShape)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.border.copy(alpha = 0.5f), portraitShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    artist.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                    color = colors.accentStrong,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            artist.name,
                            color = colors.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (artist.albumCount == 1) "1 álbum" else "${artist.albumCount} álbuns",
                            color = colors.inkSubtle,
                            fontSize = 10.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenresTab(
    container: SarauAppContainer,
    config: SarauConfig,
    topInset: androidx.compose.ui.unit.Dp,
    onOpenGenre: (String) -> Unit,
) {
    GenreTreeBrowser(
        container = container,
        config = config,
        topPadding = topInset + 8.dp,
        bottomPadding = 186.dp,
        onOpenGenre = onOpenGenre,
    )
}

@Composable
private fun GenreDetailScreen(
    container: SarauAppContainer,
    config: SarauConfig,
    genreName: String,
    topInset: androidx.compose.ui.unit.Dp,
    onOpenAlbum: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    var albums by remember(genreName) { mutableStateOf<List<Album>>(emptyList()) }
    var tree by remember(genreName) { mutableStateOf<GenreHierarchyResponse?>(null) }
    var loading by remember(genreName) { mutableStateOf(true) }
    var busyMode by remember(genreName) { mutableStateOf<String?>(null) }
    var organizerOpen by remember(genreName) { mutableStateOf(false) }
    var statusBanner by remember(genreName) { mutableStateOf<String?>(null) }

    LaunchedEffect(genreName, config.hubUrl) {
        loading = true
        runCatching { container.api.getAlbums(config, kind = "by_genre", size = 180, genre = genreName) }
            .onSuccess { albums = it }
        runCatching { container.api.getGenreTree(config) }
            .onSuccess { tree = it }
        loading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to lerp(colors.bg, colors.accent, 0.22f),
                        0.28f to colors.bg,
                        1f to colors.bg,
                    ),
                ),
            ),
    ) {
        when {
            loading -> LoadingBox()
            albums.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(top = topInset + 16.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(genreName, color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                GenreDetailHeaderExtras(
                    genreName = genreName,
                    tree = tree,
                    onOpenGenre = onOpenGenre,
                    onOpenOrganizer = { organizerOpen = true },
                )
                MessageBox("Nenhum álbum neste gênero.")
            }
            else -> AlbumCatalogGrid(
                albums = albums,
                container = container,
                config = config,
                columns = 2,
                topPadding = topInset + 4.dp,
                headerContent = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column {
                            Text(genreName, color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                            Text("${albums.size} álbuns", color = colors.inkMuted, fontSize = 13.sp)
                        }
                        GenreDetailHeaderExtras(
                            genreName = genreName,
                            tree = tree,
                            onOpenGenre = onOpenGenre,
                            onOpenOrganizer = { organizerOpen = true },
                        )
                        statusBanner?.let { msg ->
                            Text(
                                msg,
                                color = colors.ok,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.ok.copy(alpha = 0.12f))
                                    .clickable { statusBanner = null }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                enabled = busyMode == null,
                                onClick = {
                                    busyMode = "albums"
                                    scope.launch {
                                        runCatching {
                                            container.api.getMix(config, kind = "genre", mode = "albums", genre = genreName, size = 40)
                                        }.onSuccess {
                                            if (it.tracks.isNotEmpty()) {
                                                container.sendCommand(ClientCommand.SetShuffle(false))
                                                container.playTracks(it.tracks, 0)
                                            }
                                        }
                                        busyMode = null
                                    }
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                if (busyMode == "albums") {
                                    CircularProgressIndicator(color = colors.accentInk, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                } else {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.mix_by_albums), maxLines = 1)
                            }
                            OutlinedButton(
                                enabled = busyMode == null,
                                onClick = {
                                    busyMode = "tracks"
                                    scope.launch {
                                        runCatching {
                                            container.api.getMix(config, kind = "genre", mode = "tracks", genre = genreName, size = 40)
                                        }.onSuccess { if (it.tracks.isNotEmpty()) container.playTracks(it.tracks, 0) }
                                        busyMode = null
                                    }
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                if (busyMode == "tracks") {
                                    CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                } else {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.mix_by_tracks), maxLines = 1)
                            }
                        }
                    }
                },
                onOpenAlbum = onOpenAlbum,
            )
        }
    }

    if (organizerOpen && tree != null) {
        GenreHierarchyManagerSheet(
            container = container,
            config = config,
            tree = tree!!,
            initialGenre = genreName,
            onDismiss = { organizerOpen = false },
            onUpdated = { updatedTree, msg ->
                tree = updatedTree
                if (!msg.isNullOrBlank()) statusBanner = msg
                scope.launch {
                    runCatching { container.api.getAlbums(config, kind = "by_genre", size = 180, genre = genreName) }
                        .onSuccess { albums = it }
                }
            },
        )
    }
}

@Composable
private fun SearchTab(
    container: SarauAppContainer,
    config: SarauConfig,
    topInset: androidx.compose.ui.unit.Dp,
    slskdEnabled: Boolean,
    downloadJobs: List<DownloadJob>,
    onRequestDownload: (RequestDownloadBody) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    var externalAlbums by remember { mutableStateOf<List<ExternalAlbum>>(emptyList()) }
    var discoverLoading by remember { mutableStateOf(false) }
    var lyricsRes by remember { mutableStateOf<LyricsSearchResponse?>(null) }
    var indexStatus by remember { mutableStateOf<LyricsIndexStatus?>(null) }

    LaunchedEffect(config.hubUrl) {
        runCatching { container.api.getLyricsIndexStatus(config) }.onSuccess { indexStatus = it }
    }

    LaunchedEffect(indexStatus?.running) {
        if (indexStatus?.running == true) {
            while (true) {
                kotlinx.coroutines.delay(2500L)
                val updated = runCatching { container.api.getLyricsIndexStatus(config) }.getOrNull()
                if (updated != null) {
                    indexStatus = updated
                    if (!updated.running) break
                } else {
                    break
                }
            }
        }
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = null
            lyricsRes = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(180L)
        runCatching { container.api.search(config, q) }
            .onSuccess { results = it }
            .onFailure { results = container.offlineStore.searchOffline(q) }
        if (q.length >= 3) {
            runCatching { container.api.searchLyrics(config, q, 12) }.onSuccess { lyricsRes = it }
        } else {
            lyricsRes = null
        }
    }

    LaunchedEffect(query, slskdEnabled) {
        val q = query.trim()
        if (!slskdEnabled || q.length < 2) {
            externalAlbums = emptyList()
            discoverLoading = false
            return@LaunchedEffect
        }
        discoverLoading = true
        kotlinx.coroutines.delay(350L)
        try {
            runCatching { container.api.discoverExternalAlbums(config, q) }
                .onSuccess { externalAlbums = it }
                .onFailure { externalAlbums = emptyList() }
        } finally {
            discoverLoading = false
        }
    }

    val playLyricHit: (LyricsSearchHit) -> Unit = { hit ->
        scope.launch {
            val albumId = hit.albumId
            if (!albumId.isNullOrBlank()) {
                val detail = runCatching { container.api.getAlbumDetail(config, albumId) }.getOrNull()
                val idx = detail?.tracks?.indexOfFirst { it.id == hit.trackId } ?: -1
                if (detail != null && idx >= 0) {
                    container.playTracks(detail.tracks, idx)
                    return@launch
                }
            }
            val synthetic = Track(
                id = hit.trackId,
                title = hit.title,
                artist = hit.artist,
                artistId = hit.artistId,
                album = hit.album,
                albumId = hit.albumId,
                coverArtId = hit.coverArtId,
            )
            container.playTracks(listOf(synthetic), 0)
        }
    }

    val indexedCount = indexStatus?.indexedCount ?: lyricsRes?.indexedCount ?: 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topInset + 8.dp, start = 16.dp, end = 16.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Artistas, álbuns, faixas ou trechos de letra...", color = colors.inkSubtle) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.accent,
                focusedLabelColor = colors.accentStrong,
                cursorColor = colors.accent,
                unfocusedBorderColor = colors.border,
                focusedTextColor = colors.ink,
                unfocusedTextColor = colors.ink,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (indexStatus?.running == true) {
                    "Indexando ${indexStatus?.processedAlbums ?: 0}/${indexStatus?.totalAlbums ?: 0} · $indexedCount letras"
                } else {
                    "$indexedCount letras indexadas"
                },
                fontSize = 11.sp,
                color = colors.inkSubtle,
            )
            Text(
                text = if (indexStatus?.running == true) "Indexando..." else "Indexar letras",
                color = colors.accentStrong,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border.copy(alpha = 0.4f), CircleShape)
                    .clickable(enabled = indexStatus?.running != true) {
                        scope.launch {
                            runCatching { container.api.startLyricsIndex(config) }
                                .onSuccess { indexStatus = it }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        val data = results
        val hits = lyricsRes?.hits.orEmpty()
        val ownedTitles = data?.albums?.map { it.name.trim().lowercase(Locale.ROOT) }?.toSet().orEmpty()
        val filteredExternal = if (slskdEnabled) {
            externalAlbums.filterNot { it.title.trim().lowercase(Locale.ROOT) in ownedTitles }
        } else {
            emptyList()
        }
        if (data != null || hits.isNotEmpty() || (slskdEnabled && (discoverLoading || filteredExternal.isNotEmpty()))) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 186.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (data != null && data.artists.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Artistas", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(data.artists, key = { it.id }) { artist ->
                                    Text(
                                        artist.name,
                                        color = colors.ink,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(colors.surfaceElevated)
                                            .bounceClickable(pressedScale = 0.95f) { onOpenArtist(artist.id) }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (data != null && data.albums.isNotEmpty()) {
                    item { AlbumCarousel("Álbuns", data.albums, container, config, onOpenAlbum) }
                }
                if (hits.isNotEmpty()) {
                    item {
                        LyricsHitsSection(
                            hits = hits,
                            container = container,
                            config = config,
                            onPlayHit = playLyricHit,
                        )
                    }
                }
                if (data != null) {
                    itemsIndexed(data.tracks, key = { idx, t -> "${t.id}-$idx" }) { idx, track ->
                        TrackRowItem(track, idx, data.tracks, container)
                    }
                }
                if (slskdEnabled && (discoverLoading || filteredExternal.isNotEmpty())) {
                    item {
                        ExternalAlbumsSection(
                            albums = filteredExternal,
                            downloadJobs = downloadJobs,
                            loading = discoverLoading,
                            onDownload = { ext ->
                                onRequestDownload(
                                    RequestDownloadBody(
                                        artist = ext.artist,
                                        album = ext.title,
                                        year = ext.year,
                                        mbid = ext.mbid,
                                        coverUrl = ext.coverUrl,
                                    ),
                                )
                            },
                            onOpenDownloadedAlbum = onOpenAlbum,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistDetailScreen(
    container: SarauAppContainer,
    config: SarauConfig,
    id: String,
    topInset: androidx.compose.ui.unit.Dp,
    slskdEnabled: Boolean,
    downloadJobs: List<DownloadJob>,
    onRequestDownload: (RequestDownloadBody) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember(id) { mutableStateOf<ArtistDetail?>(null) }
    var discography by remember(id) { mutableStateOf<app.sarau.model.ArtistDiscographyCheck?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var editingGenres by remember(id) { mutableStateOf(false) }
    var genreNotice by remember(id) { mutableStateOf<String?>(null) }
    var mixing by remember(id) { mutableStateOf(false) }
    var starred by remember(id) { mutableStateOf(false) }
    var targetGlow by remember(id) { mutableStateOf(colors.accent) }

    LaunchedEffect(id) {
        loading = true
        discography = null
        runCatching { container.api.getArtistDetail(config, id) }
            .onSuccess {
                detail = it
                starred = it.artist.starred
            }
            .onFailure {
                val offline = container.offlineStore.offlineArtistDetail(id)
                if (offline != null) {
                    detail = offline
                    starred = false
                }
            }
        loading = false
        val lang = Locale.getDefault().language.ifBlank { "pt" }
        runCatching { container.api.getArtistDiscography(config, id, lang) }
            .onSuccess { discography = it }
    }

    LaunchedEffect(detail?.artist?.coverArtId) {
        val coverId = detail?.artist?.coverArtId ?: return@LaunchedEffect
        val coverUrl = container.api.coverUrl(config, coverId, 160) ?: return@LaunchedEffect
        DynamicTintExtractor.extractAccent(context, coverUrl)?.let { targetGlow = it }
    }

    val animatedGlow by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "artistGlow",
    )

    if (loading) {
        LoadingBox()
    } else {
        val d = detail ?: return MessageBox("Artista não encontrado.")
        val totalTracks = d.albums.sumOf { it.songCount }
        val years = d.albums.mapNotNull { it.year?.takeIf { y -> y > 0 } }
        val era = when {
            years.isEmpty() -> null
            years.min() == years.max() -> "${years.min()}"
            else -> "${years.min()}–${years.max()}"
        }
        val bio = d.biography?.takeIf { it.isNotBlank() } ?: discography?.biography?.takeIf { it.isNotBlank() }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 186.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(lerp(colors.bg, animatedGlow, 0.22f), colors.bg),
                            ),
                        )
                        .padding(top = topInset + 10.dp, start = 16.dp, end = 16.dp, bottom = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AsyncImage(
                            model = rememberCoverRequest(container.api.coverUrl(config, d.artist.coverArtId, 520)),
                            contentDescription = d.artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(116.dp)
                                .shadow(16.dp, RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceElevated)
                                .border(1.dp, colors.ink.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                d.artist.name,
                                color = colors.ink,
                                fontSize = 25.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    "${d.albums.size} ${if (d.albums.size == 1) "álbum" else "álbuns"}",
                                    color = colors.inkMuted,
                                    fontSize = 12.sp,
                                )
                                if (totalTracks > 0) {
                                    Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                                    Text("$totalTracks faixas", color = colors.inkMuted, fontSize = 12.sp)
                                }
                                era?.let {
                                    Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                                    Text(it, color = colors.inkSubtle, fontSize = 12.sp)
                                }
                            }
                            discography?.takeIf { it.totalStudioAlbums > 0 }?.let { disc ->
                                Text(
                                    "${disc.ownedStudioAlbums}/${disc.totalStudioAlbums} de estúdio",
                                    fontSize = 11.sp,
                                    color = colors.accentStrong,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (d.topTracks.isNotEmpty()) {
                            Button(
                                onClick = { container.playTracks(d.topTracks, 0) },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Populares", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            enabled = !mixing,
                            shape = RoundedCornerShape(8.dp),
                            onClick = {
                                mixing = true
                                scope.launch {
                                    runCatching {
                                        container.api.getMix(config, kind = "artist", id = d.artist.id, size = 40)
                                    }.onSuccess {
                                        if (it.tracks.isNotEmpty()) {
                                            container.sendCommand(ClientCommand.SetShuffle(false))
                                            container.playTracks(it.tracks, 0)
                                        }
                                    }
                                    mixing = false
                                }
                            },
                        ) {
                            if (mixing) {
                                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                            } else {
                                Icon(Icons.Default.Shuffle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_mix), color = colors.ink)
                        }
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (starred) colors.accent.copy(alpha = 0.16f) else colors.surface)
                                .border(1.dp, if (starred) colors.accent.copy(alpha = 0.5f) else colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .bounceClickable(pressedScale = 0.92f) {
                                    val next = !starred
                                    starred = next
                                    scope.launch {
                                        runCatching { container.api.setStarred(config, d.artist.id, next) }
                                            .onFailure { starred = !next }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedHeartIcon(
                                starred = starred,
                                contentDescription = "Favoritar artista",
                                activeTint = colors.accent,
                                inactiveTint = colors.inkMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .bounceClickable(pressedScale = 0.92f) { editingGenres = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Editar gêneros do artista",
                                tint = colors.inkMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    genreNotice?.let { msg ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            msg,
                            color = colors.ok,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.ok.copy(alpha = 0.14f))
                                .clickable { genreNotice = null }
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            if (d.topTracks.isNotEmpty()) {
                item {
                    ArtistTopTracksSection(
                        tracks = d.topTracks,
                        container = container,
                        config = config,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            item {
                AlbumCarousel("Discografia", d.albums, container, config, onOpenAlbum, edgeToEdge = true)
            }
            discography?.takeIf { it.missingAlbums.isNotEmpty() }?.let { disc ->
                item {
                    ArtistMissingDiscographyRow(
                        missingAlbums = disc.missingAlbums,
                        ownedStudio = disc.ownedStudioAlbums,
                        totalStudio = disc.totalStudioAlbums,
                        edgeToEdge = true,
                        artistName = d.artist.name,
                        slskdEnabled = slskdEnabled,
                        downloadJobs = downloadJobs,
                        onDownloadMissing = { m ->
                            onRequestDownload(
                                RequestDownloadBody(
                                    artist = d.artist.name,
                                    album = m.title,
                                    year = m.year,
                                    mbid = m.mbid,
                                    coverUrl = m.coverUrl,
                                ),
                            )
                        },
                        onOpenDownloadedAlbum = onOpenAlbum,
                    )
                }
            }
            if (d.similarArtists.isNotEmpty()) {
                item {
                    ArtistSimilarRow(
                        artists = d.similarArtists,
                        container = container,
                        config = config,
                        onOpenArtist = onOpenArtist,
                        edgeToEdge = true,
                    )
                }
            }
            if (bio != null) {
                item {
                    ArtistBioCard(
                        biography = bio,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
        if (editingGenres) {
            GenreEditorSheet(
                container = container,
                config = config,
                target = GenreEditorTarget.ArtistTarget(d.artist, d.albums.size),
                onDismiss = { editingGenres = false },
                onSaved = { res ->
                    editingGenres = false
                    genreNotice = "${res.updatedFiles} faixas em ${res.updatedAlbums} álbuns atualizadas"
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbumDetailScreen(
    container: SarauAppContainer,
    config: SarauConfig,
    id: String,
    topInset: androidx.compose.ui.unit.Dp,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<AlbumDetail?>(null) }
    var linerNotes by remember(id) { mutableStateOf<AlbumLinerNotes?>(null) }
    var starred by remember(id) { mutableStateOf(false) }
    var shareOpen by remember(id) { mutableStateOf(false) }
    var editingAlbumGenres by remember(id) { mutableStateOf(false) }
    var editingTrackGenres by remember(id) { mutableStateOf<Track?>(null) }
    var genreNotice by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var targetGlow by remember(id) { mutableStateOf(colors.accent) }
    val snapshot by container.snapshot.collectAsState()
    val currentPlayingTrackId = snapshot?.let { container.currentTrack(it)?.id }

    LaunchedEffect(id) {
        loading = true
        linerNotes = null
        runCatching { container.api.getAlbumDetail(config, id) }
            .onSuccess {
                detail = it
                starred = it.album.starred
            }
            .onFailure {
                val offline = container.offlineStore.downloadedAlbums().firstOrNull { it.album.id == id }
                if (offline != null) {
                    detail = offline
                    starred = offline.album.starred
                }
            }
        loading = false
        val lang = Locale.getDefault().language.ifBlank { "pt" }
        runCatching { container.api.getAlbumNotes(config, id, lang) }
            .onSuccess { linerNotes = it }
    }

    val offlineIdx by container.offlineStore.index.collectAsState()
    val dlProgressMap by container.offlineStore.downloadingAlbums.collectAsState()
    val portableDevices by container.portableAlbumDevices.collectAsState()
    val albumDeviceBadges = portableDevices[id].orEmpty()
    val isOffline = offlineIdx.albums.containsKey(id)
    val dlProgress = dlProgressMap[id]

    LaunchedEffect(detail?.album?.coverArtId) {
        val coverId = detail?.album?.coverArtId ?: return@LaunchedEffect
        val coverUrl = container.api.coverUrl(config, coverId, 160) ?: return@LaunchedEffect
        DynamicTintExtractor.extractAccent(context, coverUrl)?.let { targetGlow = it }
    }

    val animatedGlow by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "albumGlow",
    )

    if (loading) {
        LoadingBox()
    } else {
        val d = detail ?: return MessageBox("Álbum não encontrado.")
        val trackCount = if (d.tracks.isNotEmpty()) d.tracks.size else d.album.songCount
        val totalDurationMs = if (d.album.durationMs > 0L) {
            d.album.durationMs
        } else {
            d.tracks.sumOf { it.durationMs }
        }
        val releaseLabel = remember(d.album.releaseDate, d.album.year) {
            formatReleaseDate(d.album.releaseDate, d.album.year)
        }
        val durationLabel = remember(totalDurationMs) { formatAlbumDuration(totalDurationMs) }
        val trackCountLabel = when {
            trackCount == 1 -> stringResource(R.string.album_tracks_one)
            trackCount > 1 -> stringResource(R.string.album_tracks_many, trackCount)
            else -> ""
        }
        val metaParts = listOfNotNull(
            releaseLabel?.takeIf { it.isNotBlank() },
            trackCountLabel.takeIf { it.isNotBlank() },
            durationLabel.takeIf { it.isNotBlank() },
        )
        val qualityBadge = remember(d.tracks) { formatAlbumQuality(d.tracks) }
        val genreList = remember(d.album.genres, d.album.genre) {
            d.album.genres.ifEmpty { listOfNotNull(d.album.genre?.takeIf { it.isNotBlank() }) }
        }

        val listState = rememberLazyListState()
        val reducedMotion = rememberReducedMotion()
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 190.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                // Left-Aligned Asymmetric LP Gatefold Header
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(lerp(colors.bg, animatedGlow, 0.26f), colors.bg),
                            ),
                        )
                        .padding(top = topInset + 8.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
                ) {
                    AsyncImage(
                        model = rememberCoverRequest(container.api.coverUrl(config, d.album.coverArtId, 1000)),
                        contentDescription = d.album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 390.dp)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                if (!reducedMotion) {
                                    val offset = if (listState.firstVisibleItemIndex == 0) {
                                        listState.firstVisibleItemScrollOffset.toFloat()
                                    } else {
                                        900f
                                    }
                                    val progress = (offset / 760f).coerceIn(0f, 1f)
                                    val s = 1f - 0.08f * progress
                                    scaleX = s
                                    scaleY = s
                                    translationY = offset * 0.18f
                                    alpha = 1f - 0.50f * progress
                                }
                            }
                            .shadow(
                                elevation = 22.dp,
                                shape = RoundedCornerShape(8.dp),
                                ambientColor = animatedGlow.copy(alpha = 0.36f),
                                spotColor = animatedGlow.copy(alpha = 0.36f),
                            )
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceElevated)
                            .border(1.dp, colors.ink.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        d.album.name,
                        color = colors.ink,
                        fontSize = 26.sp,
                        lineHeight = 31.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        d.album.artist,
                        color = colors.inkMuted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = d.album.artistId != null) {
                                d.album.artistId?.let(onOpenArtist)
                            }
                            .padding(vertical = 2.dp),
                    )
                    if (metaParts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            metaParts.forEachIndexed { idx, part ->
                                if (idx > 0) {
                                    Box(modifier = Modifier.width(1.dp).height(10.dp).background(colors.border))
                                }
                                Text(part, color = colors.inkSubtle, fontSize = 12.sp)
                            }
                        }
                    }
                    if (qualityBadge.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Box(modifier = Modifier.size(4.dp).background(colors.accent))
                            Text(qualityBadge, color = colors.inkMuted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        genreList.forEach { genre ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                    .bounceClickable(pressedScale = 0.94f) { onOpenGenre(genre) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                            ) {
                                Box(modifier = Modifier.size(4.dp).background(colors.accent))
                                Text(
                                    genre,
                                    color = colors.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.surfaceElevated)
                                .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                .bounceClickable(pressedScale = 0.94f) { editingAlbumGenres = true }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.accent, modifier = Modifier.size(12.dp))
                            Text(
                                if (genreList.isEmpty()) "Adicionar gêneros" else "Editar gêneros",
                                color = colors.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    if (albumDeviceBadges.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        PortableDeviceBadgesRow(
                            badges = albumDeviceBadges,
                            compact = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    genreNotice?.let { msg ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            msg,
                            color = colors.ok,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.ok.copy(alpha = 0.14f))
                                .clickable { genreNotice = null }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                if (d.tracks.isNotEmpty()) {
                                    container.sendCommand(ClientCommand.SetShuffle(false))
                                    container.playTracks(d.tracks, 0)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                            modifier = Modifier.weight(1f).height(44.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.action_play),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (starred) colors.accent.copy(alpha = 0.16f)
                                    else colors.surface,
                                )
                                .border(
                                    1.dp,
                                    if (starred) colors.accent.copy(alpha = 0.55f)
                                    else colors.border.copy(alpha = 0.6f),
                                    RoundedCornerShape(8.dp),
                                )
                                .bounceClickable(pressedScale = 0.90f, haptic = true) {
                                    val next = !starred
                                    starred = next
                                    scope.launch {
                                        runCatching { container.api.setStarred(config, d.album.id, next) }
                                            .onFailure { starred = !next }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedHeartIcon(
                                starred = starred,
                                contentDescription = stringResource(R.string.action_favorite_album),
                                activeTint = colors.accent,
                                inactiveTint = colors.inkMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isOffline) colors.ok.copy(alpha = 0.15f)
                                    else colors.surface,
                                )
                                .border(
                                    1.dp,
                                    if (isOffline) colors.ok.copy(alpha = 0.5f)
                                    else colors.border.copy(alpha = 0.6f),
                                    RoundedCornerShape(8.dp),
                                )
                                .bounceClickable(pressedScale = 0.90f, haptic = true) {
                                    when {
                                        isOffline -> container.offlineStore.removeAlbum(d.album.id)
                                        dlProgress == null -> container.offlineStore.downloadAlbum(config, d)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                dlProgress != null -> CircularProgressIndicator(
                                    progress = { dlProgress },
                                    strokeWidth = 2.5.dp,
                                    color = colors.accentStrong,
                                    modifier = Modifier.size(20.dp),
                                )
                                isOffline -> Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Remover offline",
                                    tint = colors.ok,
                                    modifier = Modifier.size(19.dp),
                                )
                                else -> Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = "Baixar offline",
                                    tint = colors.inkMuted,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .bounceClickable(pressedScale = 0.90f, haptic = true) {
                                    shareOpen = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = "Compartilhar Story",
                                tint = colors.inkMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.border.copy(alpha = 0.65f)),
                    )
                }
            }
            itemsIndexed(d.tracks, key = { idx, t -> "${t.id}-$idx" }) { idx, track ->
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TrackRowItem(
                        track = track,
                        index = idx,
                        all = d.tracks,
                        container = container,
                        onEditGenres = { editingTrackGenres = it },
                    )
                }
            }
            linerNotes?.let { notes ->
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        AlbumLinerNotesCard(notes = notes)
                    }
                }
            }
        }
        if (shareOpen) {
            AlbumShareSheet(
                api = container.api,
                config = config,
                detail = d,
                currentPlayingTrackId = currentPlayingTrackId,
                onDismiss = { shareOpen = false },
            )
        }
        if (editingAlbumGenres) {
            GenreEditorSheet(
                container = container,
                config = config,
                target = GenreEditorTarget.AlbumTarget(d.album, trackCount),
                onDismiss = { editingAlbumGenres = false },
                onSaved = { res ->
                    editingAlbumGenres = false
                    genreNotice = "${res.updatedFiles} faixas gravadas nas tags"
                    scope.launch {
                        runCatching { container.api.getAlbumDetail(config, id) }
                            .onSuccess { detail = it }
                    }
                },
            )
        }
        editingTrackGenres?.let { tr ->
            GenreEditorSheet(
                container = container,
                config = config,
                target = GenreEditorTarget.TrackTarget(tr),
                onDismiss = { editingTrackGenres = null },
                onSaved = {
                    editingTrackGenres = null
                    genreNotice = "Tag de \"${tr.title}\" atualizada"
                    scope.launch {
                        runCatching { container.api.getAlbumDetail(config, id) }
                            .onSuccess { detail = it }
                    }
                },
            )
        }
    }
}

@Composable
private fun PlaylistDetailScreen(container: SarauAppContainer, config: SarauConfig, id: String) {
    val colors = LocalSarauColors.current
    var detail by remember { mutableStateOf<PlaylistDetail?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(id) {
        loading = true
        runCatching { container.api.getPlaylistDetail(config, id) }.onSuccess { detail = it }
        loading = false
    }

    if (loading) {
        LoadingBox()
    } else {
        val d = detail ?: return MessageBox("Playlist não encontrada.")
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Column(modifier = Modifier.padding(bottom = 12.dp)) {
                    Text(d.playlist.name, color = colors.ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Text("${d.tracks.size} faixas", color = colors.inkMuted, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { container.playTracks(d.tracks, 0) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Tocar playlist")
                    }
                }
            }
            itemsIndexed(d.tracks, key = { idx, t -> "${t.id}-$idx" }) { idx, track ->
                TrackRowItem(track, idx, d.tracks, container)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRowItem(
    track: Track,
    index: Int,
    all: List<Track>,
    container: SarauAppContainer,
    onEditGenres: ((Track) -> Unit)? = null,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val config by container.config.collectAsState()
    val snapshot by container.snapshot.collectAsState()
    var starred by remember(track.id) { mutableStateOf(track.starred) }
    val isCurrent = snapshot?.let { container.currentTrack(it)?.id == track.id } ?: false
    val isCurrentPlaying = isCurrent && snapshot?.status == PlaybackStatus.PLAYING

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(if (isCurrent) colors.surfaceActive else colors.bg)
                .combinedClickable(
                    onClick = { container.playTracks(all, index) },
                    onLongClick = if (onEditGenres != null) { { onEditGenres(track) } } else null,
                )
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(22.dp)
                        .background(colors.accent),
                )
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.width(22.dp), contentAlignment = Alignment.CenterStart) {
                    EqualizerBars(isPlaying = isCurrentPlaying, color = colors.accentStrong)
                }
            } else {
                Text(
                    String.format(Locale.US, "%02d", track.trackNumber ?: index + 1),
                    color = colors.inkSubtle,
                    fontSize = 12.sp,
                    modifier = Modifier.width(28.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    track.title,
                    color = if (isCurrent) colors.accentStrong else colors.ink,
                    fontSize = 14.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(track.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(
                onClick = {
                    val next = !starred
                    starred = next
                    scope.launch {
                        runCatching { container.api.setStarred(config, track.id, next) }
                            .onFailure { starred = !next }
                    }
                },
                modifier = Modifier.size(32.dp),
            ) {
                AnimatedHeartIcon(
                    starred = starred,
                    contentDescription = "Favoritar",
                    activeTint = colors.accent,
                    inactiveTint = colors.inkSubtle,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(formatDuration(track.durationMs), color = colors.inkMuted, fontSize = 12.sp)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border.copy(alpha = 0.30f)),
        )
    }
}

@Composable
internal fun MiniPlayerProgressBar(container: SarauAppContainer, durationMs: Long) {
    val colors = LocalSarauColors.current
    val positionMs by container.positionMs.collectAsState()
    val progress = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    LinearProgressIndicator(
        progress = { progress },
        color = colors.accent,
        trackColor = colors.border,
        modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp),
    )
}

@Composable
internal fun NowPlayingScrubSection(container: SarauAppContainer, track: Track) {
    val colors = LocalSarauColors.current
    val positionMs by container.positionMs.collectAsState()
    var isDragging by remember { mutableStateOf(false) }
    var dragPosMs by remember { mutableLongStateOf(positionMs) }
    val displayedPos = if (isDragging) dragPosMs else positionMs
    val maxMs = track.durationMs.coerceAtLeast(1L)
    val progressFraction = (displayedPos.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)

    SarauScrubBar(
        progress = progressFraction,
        isDragging = isDragging,
        onScrubStart = { frac ->
            isDragging = true
            dragPosMs = (frac * maxMs).toLong()
        },
        onScrub = { frac ->
            isDragging = true
            dragPosMs = (frac * maxMs).toLong()
        },
        onScrubEnd = { frac ->
            val target = (frac * maxMs).toLong()
            isDragging = false
            dragPosMs = target
            container.seekTo(target)
        },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(formatDuration(displayedPos), color = colors.inkMuted, fontSize = 12.sp)
        Text(formatDuration(track.durationMs), color = colors.inkMuted, fontSize = 12.sp)
    }
}

@Composable
internal fun NowPlayingLyricsBox(
    container: SarauAppContainer,
    lyrics: Lyrics?,
    loadingLyrics: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    val positionMs by container.positionMs.collectAsState()
    val lyricsListState = rememberLazyListState()

    val activeLineIdx = lyrics?.let { l ->
        if (l.synced) l.lines.indexOfLast { (it.startMs ?: Long.MAX_VALUE) <= positionMs } else -1
    } ?: -1

    LaunchedEffect(activeLineIdx) {
        if (activeLineIdx >= 0) {
            lyricsListState.animateScrollToItem((activeLineIdx - 2).coerceAtLeast(0))
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.10f to Color.Black,
                        0.88f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            loadingLyrics -> CircularProgressIndicator(color = colors.accent)
            lyrics == null || lyrics.lines.isEmpty() -> Text(
                stringResource(R.string.no_lyrics),
                color = colors.inkMuted,
            )
            else -> {
                LazyColumn(
                    state = lyricsListState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    itemsIndexed(lyrics.lines, key = { idx, line -> "${idx}-${line.startMs ?: -1}" }) { idx, line ->
                        val isCurr = idx == activeLineIdx
                        val lineScale by animateFloatAsState(
                            targetValue = when {
                                isCurr -> 1.06f
                                !lyrics.synced -> 1f
                                else -> 0.94f
                            },
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = 360f),
                            label = "lyricScale",
                        )
                        val lineAlpha by animateFloatAsState(
                            targetValue = when {
                                isCurr -> 1f
                                !lyrics.synced -> 0.85f
                                else -> 0.34f
                            },
                            animationSpec = tween(220),
                            label = "lyricAlpha",
                        )
                        Text(
                            line.text.ifBlank { " " },
                            color = colors.ink,
                            fontSize = 22.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    alpha = lineAlpha
                                }
                                .clickable(enabled = line.startMs != null) {
                                    line.startMs?.let { container.seekTo(it) }
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingFullScreen(
    container: SarauAppContainer,
    config: SarauConfig,
    track: Track,
    isPlaying: Boolean,
    shuffle: Boolean,
    repeat: RepeatMode,
    activeDeviceName: String,
    onDismiss: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
) {
    BackHandler(enabled = true, onBack = onDismiss)

    val colors = LocalSarauColors.current
    val reducedMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 100.dp.toPx() } }
    val queueThresholdPx = remember(density) { with(density) { 72.dp.toPx() } }
    val skipThresholdPx = remember(density) { with(density) { 76.dp.toPx() } }
    val dragOffsetY = remember { Animatable(0f) }
    val queuePullUp = remember { Animatable(0f) }
    var lastDragDown by remember { mutableStateOf(0f) }
    var dragUpTotal by remember { mutableStateOf(0f) }
    var lastDragY by remember { mutableStateOf(0f) }
    val coverDragX = remember { Animatable(0f) }
    var lastDragX by remember { mutableStateOf(0f) }
    var swipeDirection by remember { mutableIntStateOf(0) }

    var showLyrics by remember { mutableStateOf(false) }
    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    var loadingLyrics by remember { mutableStateOf(false) }
    val audioBadge = formatAudioBadge(track)

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.93f,
        animationSpec = SarauMotion.CoverScaleSpring,
        label = "coverScale",
    )

    val swipeSkipModifier = Modifier.pointerInput(track.id) {
        detectHorizontalDragGestures(
            onDragStart = { lastDragX = 0f },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                lastDragX = dragAmount
                val next = (coverDragX.value + dragAmount).coerceIn(-360f, 360f)
                scope.launch { coverDragX.snapTo(next) }
            },
            onDragEnd = {
                scope.launch {
                    when {
                        coverDragX.value < -skipThresholdPx || lastDragX < -24f -> {
                            swipeDirection = 1
                            container.nextTrack()
                            coverDragX.snapTo(0f)
                        }
                        coverDragX.value > skipThresholdPx || lastDragX > 24f -> {
                            swipeDirection = -1
                            container.previousTrack()
                            coverDragX.snapTo(0f)
                        }
                        else -> {
                            coverDragX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 460f))
                        }
                    }
                    lastDragX = 0f
                }
            },
            onDragCancel = {
                scope.launch {
                    lastDragX = 0f
                    coverDragX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 460f))
                }
            },
        )
    }

    val swipeModifier = Modifier.pointerInput(onDismiss, onOpenQueue) {
        detectVerticalDragGestures(
            onDragStart = {
                lastDragDown = 0f
                dragUpTotal = 0f
                lastDragY = 0f
            },
            onVerticalDrag = { change, dragAmount ->
                if (dragOffsetY.value > 0f || dragAmount > 0f && dragUpTotal == 0f) {
                    change.consume()
                    lastDragDown = dragAmount
                    lastDragY = dragAmount
                    val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                    scope.launch { dragOffsetY.snapTo(next) }
                } else if (dragOffsetY.value == 0f && dragAmount < 0f || dragUpTotal < 0f) {
                    change.consume()
                    lastDragY = dragAmount
                    dragUpTotal = (dragUpTotal + dragAmount).coerceAtMost(0f)
                    if (!reducedMotion) {
                        val damped = -(sqrt(abs(dragUpTotal)) * 3.2f)
                        scope.launch { queuePullUp.snapTo(damped) }
                    }
                }
            },
            onDragEnd = {
                scope.launch {
                    when {
                        dragOffsetY.value > dismissThresholdPx || lastDragDown > 28f -> {
                            queuePullUp.snapTo(0f)
                            dragOffsetY.animateTo(1800f, tween(200, easing = FastOutSlowInEasing))
                            onDismiss()
                        }
                        dragUpTotal < -queueThresholdPx || lastDragY < -24f -> {
                            dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                            launch { queuePullUp.animateTo(0f, spring(dampingRatio = 0.76f, stiffness = 460f)) }
                            onOpenQueue()
                        }
                        else -> {
                            launch { queuePullUp.animateTo(0f, spring(dampingRatio = 0.76f, stiffness = 460f)) }
                            dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                        }
                    }
                    lastDragDown = 0f
                    dragUpTotal = 0f
                    lastDragY = 0f
                }
            },
            onDragCancel = {
                scope.launch {
                    lastDragDown = 0f
                    dragUpTotal = 0f
                    lastDragY = 0f
                    launch { queuePullUp.animateTo(0f, spring(dampingRatio = 0.76f, stiffness = 460f)) }
                    dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                }
            },
        )
    }

    val swipeUpQueueModifier = Modifier.pointerInput(onOpenQueue) {
        var totalUp = 0f
        var lastY = 0f
        detectVerticalDragGestures(
            onDragStart = {
                totalUp = 0f
                lastY = 0f
            },
            onVerticalDrag = { change, dragAmount ->
                if (dragAmount < 0f || totalUp < 0f) {
                    change.consume()
                    lastY = dragAmount
                    totalUp = (totalUp + dragAmount).coerceAtMost(0f)
                }
            },
            onDragEnd = {
                if (totalUp < -queueThresholdPx || lastY < -24f) {
                    onOpenQueue()
                }
                totalUp = 0f
                lastY = 0f
            },
            onDragCancel = {
                totalUp = 0f
                lastY = 0f
            },
        )
    }

    LaunchedEffect(showLyrics, track.id) {
        if (showLyrics && lyrics == null) {
            loadingLyrics = true
            runCatching { container.api.getLyrics(config, track.id, track.artist, track.title) }
                .onSuccess { lyrics = it }
                .onFailure { lyrics = Lyrics() }
            loadingLyrics = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val scale = (1f - dragOffsetY.value / 4200f).coerceIn(0.94f, 1f)
                translationY = dragOffsetY.value + queuePullUp.value
                scaleX = scale
                scaleY = scale
                alpha = (1f - dragOffsetY.value / 1400f).coerceIn(0.55f, 1f)
            }
            .background(colors.bg)
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(colors.bg, colors.accent, 0.36f),
                        lerp(colors.bg, colors.accent, 0.14f),
                        colors.bg,
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .then(if (!showLyrics) swipeModifier else Modifier)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top drag handle + bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .then(if (showLyrics) swipeModifier else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp, bottom = 6.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.inkMuted.copy(alpha = 0.45f)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimizar player",
                        tint = colors.ink,
                        modifier = Modifier.size(30.dp),
                    )
                }

                SlidingSegmentedPill(
                    options = listOf(stringResource(R.string.tab_cover), stringResource(R.string.tab_lyrics)),
                    selectedIndex = if (showLyrics) 1 else 0,
                    onSelect = { idx -> showLyrics = idx == 1 },
                    containerColor = colors.surface,
                    pillColor = colors.accent,
                    activeTextColor = colors.accentInk,
                    inactiveTextColor = colors.inkMuted,
                    modifier = Modifier.width(168.dp),
                )

                    IconButton(onClick = onOpenDevices) {
                        Icon(
                            Icons.Default.Cast,
                            contentDescription = activeDeviceName,
                            tint = colors.accentStrong,
                        )
                    }
                }
            }

            // Center stage: Capa / Letra via top pill; horizontal swipe on Cover skips tracks
            AnimatedContent(
                targetState = showLyrics,
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220, easing = FastOutSlowInEasing))) togetherWith
                        fadeOut(tween(140))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "coverLyricsSwitch",
            ) { lyricsMode ->
                if (!lyricsMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(swipeSkipModifier),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically),
                    ) {
                        AnimatedContent(
                            targetState = track.id,
                            transitionSpec = {
                                when (swipeDirection) {
                                    1 -> (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(200))) togetherWith
                                        (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(150)))
                                    -1 -> (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 2 } + fadeIn(tween(200))) togetherWith
                                        (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(150)))
                                    else -> (fadeIn(tween(240)) + scaleIn(initialScale = 0.95f, animationSpec = tween(240, easing = FastOutSlowInEasing))) togetherWith
                                        fadeOut(tween(160))
                                }
                            },
                            label = "coverTrackSwitch",
                        ) {
                            AsyncImage(
                                model = rememberCoverRequest(container.api.coverUrl(config, track.coverArtId, 1000)),
                                contentDescription = track.album,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        scaleX = coverScale
                                        scaleY = coverScale
                                        translationX = coverDragX.value
                                        rotationZ = (coverDragX.value / 48f).coerceIn(-5f, 5f)
                                        alpha = (1f - kotlin.math.abs(coverDragX.value) / 950f).coerceIn(0.68f, 1f)
                                    }
                                    .shadow(
                                        elevation = 22.dp,
                                        shape = RoundedCornerShape(8.dp),
                                        ambientColor = colors.accent.copy(alpha = 0.34f),
                                        spotColor = colors.accent.copy(alpha = 0.34f),
                                    )
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.ink.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        AnimatedContent(
                            targetState = track.id,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                                } else {
                                    when (swipeDirection) {
                                        1 -> (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { 28 } + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(tween(120, easing = FastOutSlowInEasing)) { -28 } + fadeOut(tween(120)))
                                        -1 -> (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { -28 } + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(tween(120, easing = FastOutSlowInEasing)) { 28 } + fadeOut(tween(120)))
                                        else -> fadeIn(tween(200)) togetherWith fadeOut(tween(120))
                                    }
                                }
                            },
                            label = "coverTrackMeta",
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                horizontalAlignment = Alignment.Start,
                            ) {
                                Text(
                                    track.title,
                                    color = colors.ink,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    track.artist,
                                    color = colors.inkMuted,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable(enabled = track.artistId != null) {
                                            track.artistId?.let(onOpenArtist)
                                        }
                                        .padding(vertical = 1.dp),
                                )
                                Text(
                                    track.album,
                                    color = colors.inkSubtle,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable(enabled = track.albumId != null) {
                                            track.albumId?.let(onOpenAlbum)
                                        }
                                        .padding(vertical = 1.dp),
                                )
                                if (audioBadge.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Box(modifier = Modifier.size(4.dp).background(colors.accent))
                                        Text(
                                            audioBadge,
                                            color = colors.inkMuted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            track.title,
                            color = colors.ink,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            track.artist,
                            color = colors.inkMuted,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = track.artistId != null) {
                                    track.artistId?.let(onOpenArtist)
                                }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        NowPlayingLyricsBox(
                            container = container,
                            lyrics = lyrics,
                            loadingLyrics = loadingLyrics,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Bottom transport controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(swipeUpQueueModifier)
                    .padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NowPlayingScrubSection(container = container, track = track)

                Spacer(Modifier.height(10.dp))
                val shuffleTint by animateColorAsState(
                    targetValue = if (shuffle) colors.accent else colors.inkMuted,
                    animationSpec = tween(180),
                    label = "shuffleTint",
                )
                val repeatTint by animateColorAsState(
                    targetValue = if (repeat != RepeatMode.OFF) colors.accent else colors.inkMuted,
                    animationSpec = tween(180),
                    label = "repeatTint",
                )
                val heroCorner by animateDpAsState(
                    targetValue = if (isPlaying && !reducedMotion) 22.dp else 33.dp,
                    animationSpec = SarauMotion.MorphCornerSpring,
                    label = "heroPlayCorner",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .bounceClickable(pressedScale = 0.88f, haptic = true) { container.toggleShuffle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Shuffle,
                                contentDescription = "Aleatório",
                                tint = shuffleTint,
                            )
                            AnimatedVisibility(
                                visible = shuffle,
                                enter = scaleIn(initialScale = 0.4f) + fadeIn(tween(140)),
                                exit = scaleOut(targetScale = 0.4f) + fadeOut(tween(100)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 3.dp)
                                        .size(4.dp)
                                        .background(colors.accent),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .bounceClickable(pressedScale = 0.88f, haptic = true) {
                                swipeDirection = -1
                                container.previousTrack()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.SkipPrevious,
                            contentDescription = "Anterior",
                            tint = colors.ink,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accent)
                            .bounceClickable(pressedScale = 0.92f, haptic = true) { container.togglePlayPause() },
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                (scaleIn(initialScale = 0.9f, animationSpec = tween(110)) + fadeIn(tween(110))) togetherWith
                                    (scaleOut(targetScale = 0.9f, animationSpec = tween(90)) + fadeOut(tween(90)))
                            },
                            label = "heroPlayIcon",
                        ) { playing ->
                            Icon(
                                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playing) "Pausar" else "Tocar",
                                tint = colors.accentInk,
                                modifier = Modifier
                                    .size(34.dp)
                                    .graphicsLayer {
                                        translationX = if (!playing) 2.dp.toPx() else 0f
                                    },
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .bounceClickable(pressedScale = 0.88f, haptic = true) {
                                swipeDirection = 1
                                container.nextTrack()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = "Próxima",
                            tint = colors.ink,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .bounceClickable(pressedScale = 0.88f, haptic = true) { container.cycleRepeat() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                if (repeat == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                contentDescription = "Repetir",
                                tint = repeatTint,
                            )
                            AnimatedVisibility(
                                visible = repeat != RepeatMode.OFF,
                                enter = scaleIn(initialScale = 0.4f) + fadeIn(tween(140)),
                                exit = scaleOut(targetScale = 0.4f) + fadeOut(tween(100)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 3.dp)
                                        .size(4.dp)
                                        .background(colors.accent),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                var showSleepDialog by remember { mutableStateOf(false) }
                var nowClockMs by remember { mutableStateOf(System.currentTimeMillis()) }
                val currentSnap by container.snapshot.collectAsState()
                val sleepTimer = currentSnap?.sleepTimer
                val radioOn = currentSnap?.radioEnabled == true
                LaunchedEffect(sleepTimer) {
                    if (sleepTimer?.endsAtMs != null) {
                        while (true) {
                            nowClockMs = System.currentTimeMillis()
                            kotlinx.coroutines.delay(1000)
                        }
                    }
                }
                val sleepBadge = formatSleepTimerBadge(sleepTimer, nowClockMs)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onOpenDevices) {
                        Icon(
                            Icons.Default.Cast,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(activeDeviceName, color = colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { container.toggleRadio() }) {
                            Icon(
                                Icons.Rounded.Radio,
                                contentDescription = "Rádio infinita",
                                tint = if (radioOn) colors.accentStrong else colors.inkMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        TextButton(onClick = { showSleepDialog = true }) {
                            Icon(
                                Icons.Rounded.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (sleepTimer != null) colors.accentStrong else colors.inkMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            if (sleepBadge != null) {
                                Spacer(Modifier.width(3.dp))
                                Text(sleepBadge, color = colors.accentStrong, fontSize = 11.sp)
                            }
                        }
                        IconButton(onClick = onOpenQueue) {
                            Icon(
                                Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = stringResource(R.string.action_queue),
                                tint = colors.inkMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
                if (showSleepDialog) {
                    SleepTimerDialog(
                        current = sleepTimer,
                        onSelect = { container.setSleepTimer(it) },
                        onDismiss = { showSleepDialog = false },
                    )
                }
                Spacer(Modifier.height(36.dp))
            }
        }
    }
}

@Composable
internal fun RemoteVolumeHudOverlay(
    hud: Pair<String, Int>?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    AnimatedVisibility(
        visible = hud != null,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(140)),
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 12.dp, start = 20.dp, end = 20.dp),
    ) {
        if (hud != null) {
            val (deviceName, volume) = hud
            val icon = if (volume <= 0) {
                Icons.AutoMirrored.Filled.VolumeOff
            } else {
                Icons.AutoMirrored.Filled.VolumeUp
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surfaceElevated.copy(alpha = 0.96f))
                    .border(1.dp, colors.border.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(icon, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.width(160.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            deviceName,
                            color = colors.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$volume%",
                            color = colors.accentStrong,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (volume / 100f).coerceIn(0f, 1f) },
                        color = colors.accent,
                        trackColor = colors.surfaceActive,
                        modifier = Modifier
                            .width(160.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DeviceSheetContent(
    devices: List<DeviceInfo>,
    activeDeviceId: String?,
    myDeviceId: String,
    volume: Int,
    onVolumeChange: (Int) -> Unit,
    onSelect: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val activeDev = devices.firstOrNull { it.id == activeDeviceId }
    val showRemoteVolume = activeDev != null &&
        activeDev.id != myDeviceId &&
        activeDev.capabilities.canControlVolume
    var sliderVol by remember(activeDeviceId) { mutableStateOf(volume.toFloat()) }
    var isDraggingVol by remember { mutableStateOf(false) }
    var lastCommitMs by remember { mutableLongStateOf(0L) }
    var lastNonZeroVol by remember { mutableIntStateOf(if (volume > 0) volume else 50) }

    LaunchedEffect(volume, isDraggingVol) {
        if (!isDraggingVol) {
            sliderVol = volume.toFloat()
            if (volume > 0) lastNonZeroVol = volume
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.devices_title), color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.devices_subtitle), color = colors.inkMuted, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))

        devices.forEach { dev ->
            val isActive = dev.id == activeDeviceId
            val icon = when (dev.kind) {
                DeviceKind.DESKTOP -> Icons.Default.Computer
                DeviceKind.WEB -> Icons.Default.Language
                DeviceKind.ANDROID -> Icons.Default.Smartphone
                DeviceKind.FIRE_TV -> Icons.Default.Tv
                DeviceKind.ALEXA -> Icons.Default.Speaker
                DeviceKind.DAEMON -> Icons.Default.Memory
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isActive) colors.accent.copy(alpha = 0.16f) else colors.surface)
                    .clickable(enabled = dev.capabilities.canPlayAudio) { onSelect(dev.id) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, tint = if (isActive) colors.accentStrong else colors.inkMuted)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(dev.name, color = if (isActive) colors.accentStrong else colors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    if (dev.id == myDeviceId) {
                        Text("Este dispositivo", color = colors.inkMuted, fontSize = 11.sp)
                    }
                }
                if (isActive) Icon(Icons.Default.Check, contentDescription = "Ativo", tint = colors.accent)
            }
            Spacer(Modifier.height(8.dp))
        }

        if (showRemoteVolume && activeDev != null) {
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Volume · ${activeDev.name}",
                        color = colors.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${sliderVol.roundToInt()}%",
                        color = colors.accentStrong,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val isMuted = sliderVol.roundToInt() <= 0
                    IconButton(
                        onClick = {
                            val target = if (isMuted) lastNonZeroVol.coerceIn(10, 100) else 0
                            sliderVol = target.toFloat()
                            if (target > 0) lastNonZeroVol = target
                            onVolumeChange(target)
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMuted) "Ativar som" else "Silenciar",
                            tint = if (isMuted) colors.inkSubtle else colors.accentStrong,
                        )
                    }
                    Slider(
                        value = sliderVol,
                        valueRange = 0f..100f,
                        onValueChange = { v ->
                            isDraggingVol = true
                            sliderVol = v
                            val rounded = v.roundToInt()
                            if (rounded > 0) lastNonZeroVol = rounded
                            val now = System.currentTimeMillis()
                            if (now - lastCommitMs >= 200L) {
                                lastCommitMs = now
                                onVolumeChange(rounded)
                            }
                        },
                        onValueChangeFinished = {
                            isDraggingVol = false
                            val rounded = sliderVol.roundToInt()
                            lastCommitMs = System.currentTimeMillis()
                            if (rounded > 0) lastNonZeroVol = rounded
                            onVolumeChange(rounded)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accentStrong,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.surfaceActive,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(20.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(container: SarauAppContainer, config: SarauConfig, onDismiss: () -> Unit) {
    val colors = LocalSarauColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dynamicAccent by container.dynamicAccent.collectAsState()
    val weather by container.weather.collectAsState()
    var hubUrl by remember { mutableStateOf(config.hubUrl) }
    var deviceName by remember { mutableStateOf(config.deviceName) }
    var authToken by remember { mutableStateOf(config.authToken) }
    var cityQuery by remember { mutableStateOf("") }
    var cityResults by remember { mutableStateOf<List<WeatherLocation>>(emptyList()) }
    var weatherBusy by remember { mutableStateOf(false) }
    var alexaStatus by remember { mutableStateOf<AlexaRemoteStatusResponse?>(null) }
    var alexaBusy by remember { mutableStateOf(false) }
    var alexaError by remember { mutableStateOf<String?>(null) }
    var lbStatus by remember { mutableStateOf<ListenBrainzStatus?>(null) }
    var lbToken by remember { mutableStateOf("") }
    var lbApiUrl by remember { mutableStateOf("https://api.listenbrainz.org") }
    var lbBusy by remember { mutableStateOf(false) }
    var lbMsg by remember { mutableStateOf<String?>(null) }
    val offlineIdx by container.offlineStore.index.collectAsState()

    LaunchedEffect(config.hubUrl, config.authToken) {
        runCatching { container.api.getAlexaRemoteStatus(config) }
            .onSuccess { alexaStatus = it }
        runCatching { container.api.getListenBrainzStatus(config) }
            .onSuccess {
                lbStatus = it
                lbApiUrl = it.apiUrl
            }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        focusedLabelColor = colors.accentStrong,
        cursorColor = colors.accent,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.ink,
        unfocusedTextColor = colors.ink,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Configurações", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = hubUrl,
                onValueChange = { hubUrl = it },
                label = { Text("Endereço do Hub") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                label = { Text("Nome deste dispositivo") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = authToken,
                onValueChange = { authToken = it },
                label = { Text("Token (opcional)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Cor de destaque", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AccentTint.entries) { tint ->
                    val (swatch, _, _) = accentForTint(tint, dynamicAccent)
                    val selected = config.tint == tint
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) colors.accent else colors.border,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { container.setTint(tint) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(swatch))
                        Spacer(Modifier.width(6.dp))
                        Text(tint.label, color = colors.ink, fontSize = 12.sp)
                    }
                }
            }
            Button(
                onClick = {
                    container.updateConfig(config.copy(hubUrl = hubUrl, deviceName = deviceName, authToken = authToken))
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Salvar e conectar")
            }

            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.weather_section), color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .clickable { container.setShowMomentCard(!config.showMomentCard) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.weather_show_card), color = colors.ink, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (config.showMomentCard) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                }
            }
            weather?.location?.let { loc ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        buildString {
                            append(loc.name)
                            loc.region?.takeIf { it.isNotBlank() }?.let { append(", $it") }
                            append(" · ")
                        } + stringResource(R.string.weather_synced),
                        color = colors.accentStrong,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = !weatherBusy,
                        onClick = {
                            weatherBusy = true
                            scope.launch {
                                runCatching { container.api.clearWeatherConfig(config) }
                                    .onSuccess { container.refreshWeather(force = true) }
                                weatherBusy = false
                            }
                        },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.weather_clear), tint = colors.accentStrong, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = cityQuery,
                    onValueChange = { cityQuery = it },
                    label = { Text(stringResource(R.string.weather_city_hint)) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    enabled = !weatherBusy && cityQuery.trim().length >= 2,
                    onClick = {
                        weatherBusy = true
                        scope.launch {
                            val lang = java.util.Locale.getDefault().language
                            runCatching { container.api.searchWeatherCities(config, cityQuery.trim(), lang) }
                                .onSuccess { cityResults = it }
                            weatherBusy = false
                        }
                    },
                ) {
                    Text(stringResource(R.string.weather_search))
                }
            }
            if (cityResults.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cityResults, key = { "${it.name}-${it.latitude}-${it.longitude}" }) { loc ->
                        Text(
                            buildString {
                                append(loc.name)
                                loc.region?.takeIf { it.isNotBlank() }?.let { append(", $it") }
                                loc.country?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                            },
                            color = colors.ink,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.border, CircleShape)
                                .clickable(enabled = !weatherBusy) {
                                    weatherBusy = true
                                    scope.launch {
                                        runCatching { container.api.saveWeatherConfig(config, loc) }
                                            .onSuccess {
                                                cityResults = emptyList()
                                                cityQuery = ""
                                                container.refreshWeather(force = true)
                                            }
                                        weatherBusy = false
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text("Alexa Direta", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            val status = alexaStatus
            if (status?.remoteConnected == true) {
                val names = status.echoes.joinToString(", ") { it.name }.ifBlank { "nenhum Echo online" }
                Text(
                    "Conectada (${status.domain ?: "amazon"}): $names",
                    color = colors.ok,
                    fontSize = 12.sp,
                )
            } else {
                Text(
                    "Entre na Amazon para controlar seus Echos direto pelo app.",
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                )
            }
            if (alexaError != null) {
                Text(alexaError.orEmpty(), color = colors.danger, fontSize = 12.sp)
            }
            OutlinedButton(
                enabled = !alexaBusy,
                onClick = {
                    alexaBusy = true
                    alexaError = null
                    scope.launch {
                        runCatching { container.api.startAlexaAuth(config) }
                            .onSuccess { start ->
                                val loginUrl = "${config.hubUrl}${start.loginPath}"
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(loginUrl)))
                                }.onFailure {
                                    alexaError = "Não foi possível abrir o navegador."
                                }
                            }
                            .onFailure { alexaError = it.message ?: "Falha ao iniciar login Amazon." }
                        alexaBusy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Speaker, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (alexaBusy) "Abrindo Amazon..." else if (status?.remoteConnected == true) "Reconectar Amazon" else "Entrar com Amazon")
            }

            // Offline Cache & Auto-cache
            Spacer(Modifier.height(6.dp))
            Text("Cache Offline (Lossless)", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            val totalMb = (container.offlineStore.totalBytes() / (1024L * 1024L))
            val autoMb = (container.offlineStore.totalAutoCacheBytes() / (1024L * 1024L))
            Text(
                "${offlineIdx.albums.size} álbum(ns) baixados · ${totalMb} MB no dispositivo (${autoMb} MB auto-cache)",
                color = colors.inkMuted,
                fontSize = 12.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        container.setAutoCacheSettings(!config.autoCacheEnabled, config.maxCacheGb)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (config.autoCacheEnabled) "Auto-cache: ON" else "Auto-cache: OFF", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        val nextGb = when (config.maxCacheGb) {
                            1 -> 2; 2 -> 5; 5 -> 10; else -> 1
                        }
                        container.setAutoCacheSettings(config.autoCacheEnabled, nextGb)
                    },
                ) {
                    Text("Máx ${config.maxCacheGb} GB", fontSize = 12.sp)
                }
                IconButton(onClick = { container.offlineStore.clearAutoCache() }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Limpar auto-cache", tint = colors.inkMuted)
                }
            }

            // ListenBrainz
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("ListenBrainz / Maloja", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (lbStatus?.configured == true) {
                    Text(
                        lbStatus?.username?.let { "@$it" } ?: "Ativo",
                        color = colors.ok,
                        fontSize = 12.sp,
                    )
                }
            }
            OutlinedTextField(
                value = lbApiUrl,
                onValueChange = { lbApiUrl = it },
                label = { Text("API URL") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = lbToken,
                onValueChange = { lbToken = it },
                label = { Text("User Token") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            lbMsg?.let { Text(it, color = colors.inkMuted, fontSize = 12.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !lbBusy && lbToken.isNotBlank(),
                    onClick = {
                        scope.launch {
                            lbBusy = true
                            lbMsg = null
                            runCatching { container.api.saveListenBrainzConfig(config, lbApiUrl, lbToken) }
                                .onSuccess {
                                    lbStatus = it
                                    lbToken = ""
                                    lbMsg = it.username?.let { u -> "Conectado como @$u" } ?: "Salvo!"
                                }
                                .onFailure { lbMsg = it.message }
                            lbBusy = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (lbBusy) "Validando..." else "Salvar")
                }
                if (lbStatus?.configured == true) {
                    OutlinedButton(
                        enabled = !lbBusy,
                        onClick = {
                            scope.launch {
                                lbBusy = true
                                runCatching { container.api.clearListenBrainzConfig(config) }
                                    .onSuccess { lbStatus = it; lbMsg = "Desconectado." }
                                lbBusy = false
                            }
                        },
                    ) {
                        Text("Desconectar")
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SarauScrubBar(
    progress: Float,
    isDragging: Boolean,
    onScrubStart: (Float) -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
) {
    val colors = LocalSarauColors.current
    val haptics = LocalHapticFeedback.current
    val clamped = progress.coerceIn(0f, 1f)
    val trackHeightDp by animateDpAsState(
        targetValue = if (isDragging) 7.dp else 4.dp,
        animationSpec = spring(stiffness = 650f),
        label = "scrubTrackH",
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 9.5.dp else 6.dp,
        animationSpec = spring(stiffness = 650f),
        label = "scrubThumbR",
    )
    val haloFactor by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "scrubHalo",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onScrubEnd(frac)
                }
            }
            .pointerInput(Unit) {
                var latestFrac = clamped
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        latestFrac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScrubStart(latestFrac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        latestFrac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onScrub(latestFrac)
                    },
                    onDragEnd = {
                        onScrubEnd(latestFrac)
                    },
                    onDragCancel = {
                        onScrubEnd(latestFrac)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
        ) {
            val trackHeight = (if (isDragging) 4.dp else 3.dp).toPx()
            val trackY = (size.height - trackHeight) / 2f
            val fillWidth = (size.width * clamped).coerceIn(0f, size.width)
            val playheadW = (if (isDragging) 4.dp else 3.dp).toPx()
            val playheadH = (if (isDragging) 18.dp else 13.dp).toPx()
            val playheadX = (fillWidth - playheadW / 2f).coerceIn(0f, (size.width - playheadW).coerceAtLeast(0f))
            val playheadY = (size.height - playheadH) / 2f

            drawRect(
                color = colors.border,
                topLeft = Offset(0f, trackY),
                size = Size(size.width, trackHeight),
            )
            if (fillWidth > 0f) {
                drawRect(
                    color = if (isDragging) colors.accentStrong else colors.ink,
                    topLeft = Offset(0f, trackY),
                    size = Size(fillWidth, trackHeight),
                )
            }
            if (haloFactor > 0.01f) {
                drawRect(
                    color = colors.accent.copy(alpha = 0.22f * haloFactor),
                    topLeft = Offset(playheadX - 4.dp.toPx(), playheadY - 2.dp.toPx()),
                    size = Size(playheadW + 8.dp.toPx(), playheadH + 4.dp.toPx()),
                )
            }
            drawRect(
                color = if (isDragging) colors.accentStrong else colors.accent,
                topLeft = Offset(playheadX, playheadY),
                size = Size(playheadW, playheadH),
            )
        }
    }
}

@Composable
internal fun rememberCoverRequest(url: String?): ImageRequest {
    val context = LocalContext.current
    return remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(200)
            .build()
    }
}

@Composable
internal fun CoverThumb(url: String?, size: androidx.compose.ui.unit.Dp) {
    val colors = LocalSarauColors.current
    val shape = RoundedCornerShape(4.dp)
    AsyncImage(
        model = rememberCoverRequest(url),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(colors.surfaceElevated)
            .border(1.dp, colors.ink.copy(alpha = 0.08f), shape),
    )
}

@Composable
internal fun LoadingBox() {
    val colors = LocalSarauColors.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = colors.accent)
    }
}

@Composable
internal fun MessageBox(text: String) {
    val colors = LocalSarauColors.current
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = colors.inkMuted, textAlign = TextAlign.Center)
    }
}
