package app.sarau.ui.tablet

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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInFull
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
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.R
import app.sarau.connect.ConnectionState
import app.sarau.data.SarauConfig
import app.sarau.model.Album
import app.sarau.model.AlbumDetail
import app.sarau.model.AlbumLinerNotes
import app.sarau.model.Artist
import app.sarau.model.ArtistDetail
import app.sarau.model.ClientCommand
import app.sarau.model.DownloadJob
import app.sarau.model.ExternalAlbum
import app.sarau.model.Genre
import app.sarau.model.HomeShelf
import app.sarau.model.Lyrics
import app.sarau.model.LyricsIndexStatus
import app.sarau.model.LyricsSearchHit
import app.sarau.model.GenreHierarchyResponse
import app.sarau.model.LyricsSearchResponse
import app.sarau.model.PlaybackStatus
import app.sarau.model.RepeatMode
import app.sarau.model.RequestDownloadBody
import app.sarau.model.SearchResults
import app.sarau.model.Track
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.components.AlbumLinerNotesCard
import app.sarau.ui.components.AlbumShareSheet
import app.sarau.ui.components.AudioVisualizerCanvas
import app.sarau.ui.components.DownloadsScreen
import app.sarau.ui.components.ExternalAlbumsSection
import app.sarau.ui.components.GenreDetailHeaderExtras
import app.sarau.ui.components.GenreEditorSheet
import app.sarau.ui.components.GenreEditorTarget
import app.sarau.ui.components.GenreHierarchyManagerSheet
import app.sarau.ui.components.GenreTreeBrowser
import app.sarau.ui.components.LyricsHitsSection
import app.sarau.ui.components.MomentAmbientCorner
import app.sarau.ui.components.ArtistBioCard
import app.sarau.ui.components.ArtistMissingDiscographyRow
import app.sarau.ui.components.ArtistSimilarRow
import app.sarau.ui.components.ArtistTopTracksSection
import app.sarau.ui.components.MomentCompactStrip
import app.sarau.ui.components.PartyDialog
import app.sarau.ui.components.SarauBrandLockup
import app.sarau.ui.components.SleepTimerDialog
import app.sarau.ui.components.StatsScreen
import app.sarau.ui.components.formatSleepTimerBadge
import app.sarau.ui.components.SarauBrandMark
import app.sarau.ui.components.VisualizerStyle
import app.sarau.ui.components.rememberLiveClock
import app.sarau.ui.phone.ALBUM_SORT_OPTIONS
import app.sarau.ui.phone.AlbumCarousel
import app.sarau.ui.phone.PortableDeviceBadgesRow
import app.sarau.ui.phone.CoverThumb
import app.sarau.ui.phone.DeviceSheetContent
import app.sarau.ui.phone.HomeLeadGatefoldCard
import app.sarau.ui.phone.HomeMixCardSpec
import app.sarau.ui.phone.LoadingBox
import app.sarau.ui.phone.MessageBox
import app.sarau.ui.phone.MiniPlayerProgressBar
import app.sarau.ui.phone.MixHeroCard
import app.sarau.ui.phone.NowPlayingLyricsBox
import app.sarau.ui.phone.NowPlayingScrubSection
import app.sarau.ui.phone.OfflineModeBanner
import app.sarau.ui.phone.PhoneScreen
import app.sarau.ui.phone.RemoteVolumeHudOverlay
import app.sarau.ui.phone.SarauMotion
import app.sarau.ui.phone.SettingsSheet
import app.sarau.ui.phone.SlidingSegmentedPill
import app.sarau.ui.phone.TopArtistsCarousel
import app.sarau.ui.phone.TrackRowItem
import app.sarau.ui.phone.bounceClickable
import app.sarau.ui.phone.formatAlbumDuration
import app.sarau.ui.phone.formatAlbumQuality
import app.sarau.ui.phone.formatAudioBadge
import app.sarau.ui.phone.formatReleaseDate
import app.sarau.ui.phone.rememberCoverRequest
import app.sarau.ui.phone.rememberReducedMotion
import app.sarau.ui.phone.resolveLeadAlbum
import app.sarau.ui.phone.slidingVerticalRailBackground
import app.sarau.ui.theme.DynamicTintExtractor
import app.sarau.ui.theme.LocalSarauColors
import app.sarau.ui.theme.formatDuration
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabletApp(container: SarauAppContainer) {
    val colors = LocalSarauColors.current
    val cfg = LocalConfiguration.current
    val wideSidebar = cfg.screenWidthDp >= 900
    val splitDetail = cfg.screenWidthDp >= 840

    val config by container.config.collectAsState()
    val connection by container.connection.collectAsState()
    val snapshot by container.snapshot.collectAsState()
    val remoteVolumeHud by container.remoteVolumeHud.collectAsState()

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
    val selectTab: (PhoneScreen) -> Unit = { tab ->
        val nextIdx = rootTabs.indexOf(tab).coerceAtLeast(0)
        if (nextIdx != activeRootTabIndex) {
            tabDirection = if (nextIdx > activeRootTabIndex) 1 else -1
        }
        isForwardNav = true
        backStack = listOf(tab)
    }
    val popScreen: () -> Unit = {
        if (backStack.size > 1) backStack = backStack.dropLast(1)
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
    val isDetail = screen is PhoneScreen.AlbumView || screen is PhoneScreen.ArtistView || screen is PhoneScreen.GenreView

    val navItems = listOf(
        Triple(PhoneScreen.Home, stringResource(R.string.nav_home), Icons.Default.Home),
        Triple(PhoneScreen.Albums, stringResource(R.string.nav_albums), Icons.Default.Album),
        Triple(PhoneScreen.Artists, stringResource(R.string.nav_artists), Icons.Default.Person),
        Triple(PhoneScreen.Genres, stringResource(R.string.nav_genres), Icons.Default.Style),
        Triple(PhoneScreen.Search, stringResource(R.string.nav_search), Icons.Default.Search),
    )

    Box(modifier = Modifier.fillMaxSize().background(colors.bg)) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Persistent adaptive Sidebar (landscape >= 900dp) or Rail (portrait 600..899dp)
            Column(
                modifier = Modifier
                    .width(if (wideSidebar) 224.dp else 84.dp)
                    .fillMaxHeight()
                    .background(colors.surface)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = if (wideSidebar) 14.dp else 10.dp, vertical = 18.dp),
                horizontalAlignment = if (wideSidebar) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = if (wideSidebar) 8.dp else 0.dp, vertical = 6.dp),
                ) {
                    if (wideSidebar) {
                        SarauBrandLockup(
                            iconSize = 26.dp,
                            wordmarkHeight = 16.dp,
                            spacing = 8.dp,
                            inkColor = colors.ink,
                            accentColor = colors.accent,
                            tileColor = colors.surfaceElevated,
                        )
                    } else {
                        SarauBrandMark(
                            size = 34.dp,
                            accentColor = colors.accent,
                            tileColor = colors.surfaceElevated,
                            inkColor = colors.ink,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .slidingVerticalRailBackground(
                            itemCount = navItems.size,
                            activeIndex = activeRootTabIndex,
                            itemSpacingDp = 6.dp,
                            accentColor = colors.accent,
                            accentStrong = colors.accentStrong,
                            pillCornerDp = 8.dp,
                            pillAlpha = if (isDetail) 0.55f else 1f,
                        ),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    navItems.forEach { (target, label, icon) ->
                        val selected = backStack.first() == target
                        val itemTint by animateColorAsState(
                            targetValue = if (selected) colors.accentStrong else colors.inkMuted,
                            animationSpec = tween(180),
                            label = "tabRailTint",
                        )
                        val textTint by animateColorAsState(
                            targetValue = if (selected) colors.ink else colors.inkMuted,
                            animationSpec = tween(180),
                            label = "tabRailText",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .bounceClickable(pressedScale = 0.95f, haptic = true) { selectTab(target) }
                                .padding(horizontal = if (wideSidebar) 14.dp else 0.dp),
                            horizontalArrangement = if (wideSidebar) Arrangement.Start else Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = itemTint,
                                modifier = Modifier.size(22.dp),
                            )
                            if (wideSidebar) {
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    label,
                                    color = textTint,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                if (slskdEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .bounceClickable(pressedScale = 0.95f) { pushScreen(PhoneScreen.Downloads) }
                            .padding(horizontal = if (wideSidebar) 14.dp else 0.dp, vertical = 10.dp),
                        horizontalArrangement = if (wideSidebar) Arrangement.Start else Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = "Downloads",
                                tint = if (screen == PhoneScreen.Downloads || activeDownloadCount > 0) colors.accentStrong else colors.inkMuted,
                                modifier = Modifier.size(20.dp),
                            )
                            if (activeDownloadCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent),
                                )
                            }
                        }
                        if (wideSidebar) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (activeDownloadCount > 0) "Downloads ($activeDownloadCount)" else "Downloads",
                                color = if (screen == PhoneScreen.Downloads || activeDownloadCount > 0) colors.accentStrong else colors.inkMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClickable(pressedScale = 0.95f) { pushScreen(PhoneScreen.Stats) }
                        .padding(horizontal = if (wideSidebar) 14.dp else 0.dp, vertical = 10.dp),
                    horizontalArrangement = if (wideSidebar) Arrangement.Start else Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.BarChart,
                        contentDescription = "Resumo",
                        tint = if (screen == PhoneScreen.Stats) colors.accentStrong else colors.inkMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    if (wideSidebar) {
                        Spacer(Modifier.width(12.dp))
                        Text("Resumo", color = if (screen == PhoneScreen.Stats) colors.accentStrong else colors.inkMuted, fontSize = 13.sp, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClickable(pressedScale = 0.95f) { showParty = true }
                        .padding(horizontal = if (wideSidebar) 14.dp else 0.dp, vertical = 10.dp),
                    horizontalArrangement = if (wideSidebar) Arrangement.Start else Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Celebration,
                        contentDescription = "Modo Festa",
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    if (wideSidebar) {
                        Spacer(Modifier.width(12.dp))
                        Text("Modo Festa", color = colors.inkMuted, fontSize = 13.sp, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isPlayingElsewhere) colors.accent.copy(alpha = 0.16f) else Color.Transparent)
                        .bounceClickable(pressedScale = 0.95f) { showDevices = true }
                        .padding(horizontal = if (wideSidebar) 14.dp else 0.dp, vertical = 11.dp),
                    horizontalArrangement = if (wideSidebar) Arrangement.Start else Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.Cast,
                        contentDescription = stringResource(R.string.action_devices),
                        tint = if (isPlayingElsewhere) colors.accentStrong else colors.inkMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    if (wideSidebar) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            activeDevice?.name ?: stringResource(R.string.action_devices),
                            color = if (isPlayingElsewhere) colors.accentStrong else colors.inkMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClickable(pressedScale = 0.95f) { showSettings = true }
                        .padding(horizontal = if (wideSidebar) 14.dp else 0.dp, vertical = 11.dp),
                    horizontalArrangement = if (wideSidebar) Arrangement.Start else Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.nav_settings),
                        tint = colors.inkMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    if (wideSidebar) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.nav_settings),
                            color = colors.inkMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Main content stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to lerp(colors.bg, colors.accent, 0.14f),
                                0.30f to colors.bg,
                                1f to colors.bg,
                            ),
                        ),
                    ),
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
                                (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 14 } +
                                    scaleIn(initialScale = 0.98f, animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                    fadeIn(tween(190))) togetherWith
                                    (scaleOut(targetScale = 0.98f, animationSpec = tween(160)) + fadeOut(tween(120)))
                            } else {
                                (slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 16 } +
                                    scaleIn(initialScale = 0.98f, animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                                    fadeIn(tween(180))) togetherWith
                                    (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 14 } + fadeOut(tween(120)))
                            }
                        } else {
                            val dir = if (tabDirection >= 0) 1 else -1
                            (slideInVertically(tween(190, easing = FastOutSlowInEasing)) { dir * 18 } + fadeIn(tween(190))) togetherWith
                                (slideOutVertically(tween(120, easing = FastOutSlowInEasing)) { -dir * 12 } + fadeOut(tween(110)))
                        }
                    },
                    label = "tabletScreen",
                ) { currentScreen ->
                    when (currentScreen) {
                        PhoneScreen.Home -> TabletHomeView(
                            container = container,
                            config = config,
                            onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                            onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                            onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                            onOpenSettings = { showSettings = true },
                        )
                        PhoneScreen.Albums -> TabletAlbumsView(container, config) {
                            pushScreen(PhoneScreen.AlbumView(it))
                        }
                        PhoneScreen.Artists -> TabletArtistsView(container, config) {
                            pushScreen(PhoneScreen.ArtistView(it))
                        }
                        PhoneScreen.Genres -> TabletGenresView(container, config) {
                            pushScreen(PhoneScreen.GenreView(it))
                        }
                        PhoneScreen.Search -> TabletSearchView(
                            container = container,
                            config = config,
                            slskdEnabled = slskdEnabled,
                            downloadJobs = downloadJobs,
                            onRequestDownload = requestDownload,
                            onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                            onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                        )
                        is PhoneScreen.AlbumView -> TabletAlbumDetailView(
                            container = container,
                            config = config,
                            id = currentScreen.id,
                            splitPane = splitDetail,
                            onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                            onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                        )
                        is PhoneScreen.ArtistView -> TabletArtistDetailView(
                            container = container,
                            config = config,
                            id = currentScreen.id,
                            slskdEnabled = slskdEnabled,
                            downloadJobs = downloadJobs,
                            onRequestDownload = requestDownload,
                            onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                            onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                        )
                        is PhoneScreen.GenreView -> TabletGenreDetailView(
                            container = container,
                            config = config,
                            genreName = currentScreen.name,
                            onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                            onOpenGenre = { pushScreen(PhoneScreen.GenreView(it)) },
                        )
                        PhoneScreen.Stats -> StatsScreen(
                            container = container,
                            onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                            onOpenArtist = { pushScreen(PhoneScreen.ArtistView(it)) },
                            onBack = popScreen,
                        )
                        PhoneScreen.Downloads -> DownloadsScreen(
                            container = container,
                            onOpenAlbum = { pushScreen(PhoneScreen.AlbumView(it)) },
                            onBack = popScreen,
                        )
                    }
                }

                if (isDetail) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(start = 18.dp, top = 14.dp)
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface.copy(alpha = 0.92f))
                            .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                            .bounceClickable(pressedScale = 0.90f, onClick = popScreen),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = colors.ink,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                // Wide hi-fi console bottom player deck
                androidx.compose.animation.AnimatedVisibility(
                    visible = currentTrack != null,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = if (reducedMotion) fadeIn(tween(120))
                    else slideInVertically(SarauMotion.SheetEnterSpring) { it / 2 } + fadeIn(tween(180)),
                    exit = if (reducedMotion) fadeOut(tween(90))
                    else slideOutVertically(tween(160, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(120)),
                ) {
                    val track = currentTrack ?: return@AnimatedVisibility
                    val isPlaying = snapshot?.status == PlaybackStatus.PLAYING
                    val barShape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .shadow(14.dp, barShape)
                            .clip(barShape)
                            .background(colors.surface.copy(alpha = 0.98f))
                            .border(1.dp, colors.border.copy(alpha = 0.65f), barShape)
                            .clickable { showNowPlaying = true },
                    ) {
                        MiniPlayerProgressBar(container = container, durationMs = track.durationMs)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CoverThumb(container.api.coverUrl(config, track.coverArtId, 180), size = 46.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(track.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                                    Text(track.album, color = colors.inkSubtle, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { container.previousTrack() }) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.action_previous), tint = colors.ink)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = 46.dp, height = 38.dp)
                                        .clip(RoundedCornerShape(8.dp))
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
                                        label = "tabMiniPlay",
                                    ) { playing ->
                                        Icon(
                                            if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = stringResource(if (playing) R.string.action_pause else R.string.action_play),
                                            tint = colors.accentInk,
                                            modifier = Modifier.graphicsLayer {
                                                translationX = if (!playing) 1.5.dp.toPx() else 0f
                                            },
                                        )
                                    }
                                }
                                IconButton(onClick = { container.nextTrack() }) {
                                    Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.action_next), tint = colors.ink)
                                }
                            }
                            IconButton(onClick = { showDevices = true }) {
                                Icon(Icons.Default.Cast, contentDescription = stringResource(R.string.action_devices), tint = if (isPlayingElsewhere) colors.accent else colors.inkMuted)
                            }
                            IconButton(onClick = { showQueue = true }) {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = stringResource(R.string.action_queue), tint = colors.inkMuted)
                            }
                            IconButton(onClick = { showNowPlaying = true }) {
                                Icon(Icons.Default.OpenInFull, contentDescription = stringResource(R.string.action_fullscreen), tint = colors.inkMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Split-view Fullscreen Now Playing + Live Visualizer
        AnimatedVisibility(
            visible = showNowPlaying && currentTrack != null,
            enter = slideInVertically(SarauMotion.SheetEnterSpring, initialOffsetY = { it }) + fadeIn(tween(180)),
            exit = slideOutVertically(tween(240, easing = FastOutSlowInEasing), targetOffsetY = { it }) + fadeOut(tween(160)),
        ) {
            currentTrack?.let { track ->
                TabletNowPlayingFullscreen(
                    container = container,
                    config = config,
                    track = track,
                    isPlaying = snapshot?.status == PlaybackStatus.PLAYING,
                    shuffle = snapshot?.shuffle ?: false,
                    repeat = snapshot?.repeat ?: RepeatMode.OFF,
                    queue = snapshot?.queue.orEmpty(),
                    currentIndex = snapshot?.currentIndex,
                    activeDeviceName = activeDevice?.name ?: stringResource(R.string.action_devices),
                    onDismiss = { showNowPlaying = false },
                    onOpenDevices = { showDevices = true },
                    onOpenQueue = { showQueue = true },
                    onOpenArtist = {
                        showNowPlaying = false
                        pushScreen(PhoneScreen.ArtistView(it))
                    },
                    onOpenAlbum = {
                        showNowPlaying = false
                        pushScreen(PhoneScreen.AlbumView(it))
                    },
                )
            }
        }

        if (showDevices) {
            val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(onDismissRequest = { showDevices = false }, sheetState = state, containerColor = colors.surfaceElevated) {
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

        if (showQueue) {
            val queue = snapshot?.queue.orEmpty()
            val currIdx = snapshot?.currentIndex
            val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(onDismissRequest = { showQueue = false }, sheetState = state, containerColor = colors.surfaceElevated) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${stringResource(R.string.action_queue)} (${queue.size})", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = {
                            container.sendCommand(ClientCommand.ClearQueue)
                            showQueue = false
                        }) {
                            Text("Limpar", color = colors.danger)
                        }
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                        itemsIndexed(queue, key = { idx, t -> "${t.id}-$idx" }) { idx, t ->
                            val isCurr = idx == currIdx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isCurr) colors.accent.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable {
                                        container.sendCommand(ClientCommand.JumpToIndex(idx))
                                        showQueue = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(t.title, color = if (isCurr) colors.accentStrong else colors.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(t.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1)
                                }
                                if (!isCurr) {
                                    IconButton(onClick = { container.sendCommand(ClientCommand.MoveQueueItem(idx, idx - 1)) }, enabled = idx > 0, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = colors.inkMuted)
                                    }
                                    IconButton(onClick = { container.sendCommand(ClientCommand.MoveQueueItem(idx, idx + 1)) }, enabled = idx < queue.lastIndex, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = colors.inkMuted)
                                    }
                                    IconButton(onClick = { container.sendCommand(ClientCommand.RemoveFromQueue(idx)) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = null, tint = colors.inkSubtle)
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
            SettingsSheet(container = container, config = config, onDismiss = { showSettings = false })
        }
        if (showParty) {
            PartyDialog(container = container, onDismiss = { showParty = false })
        }

        RemoteVolumeHudOverlay(
            hud = remoteVolumeHud,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun TabletHomeView(
    container: SarauAppContainer,
    config: SarauConfig,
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
        label = "tabletRerollSpin",
    )
    var busyMixKey by remember { mutableStateOf<String?>(null) }
    val emptyMsg = stringResource(R.string.empty_library)
    val offlineAlbums = remember(offlineIdx) { container.offlineStore.offlineAlbums() }

    LaunchedEffect(config.hubUrl, config.authToken, reloadTick) {
        loading = true
        runCatching { container.api.getHome(config) }
            .onSuccess {
                shelf = it
                randomAlbums = it.random
            }
            .onFailure { shelf = null }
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
                container.api.getMix(config = config, kind = spec.kind, id = spec.id, genre = spec.genre, size = 40)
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

    when {
        loading -> LoadingBox()
        shelf == null -> {
            LazyColumn(
                contentPadding = PaddingValues(top = 24.dp, bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.statusBarsPadding(),
            ) {
                if (config.showMomentCard) {
                    item {
                        MomentCompactStrip(
                            clock = clock,
                            weather = weather,
                            onConfigureCity = onOpenSettings,
                            modifier = Modifier.padding(horizontal = 24.dp),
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
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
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
                } else {
                    item {
                        Text(
                            text = emptyMsg,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            }
        }
        else -> {
            val s = shelf!!
            val discoveryTitle = stringResource(R.string.mix_discovery)
            val discoverySub = stringResource(R.string.mix_discovery_sub)
            val albumMixTitle = stringResource(R.string.mix_albums)
            val albumMixSub = stringResource(R.string.mix_albums_sub)
            val genreMixSub = stringResource(R.string.mix_genre_sub)
            val artistMixSub = stringResource(R.string.mix_artist_sub)

            val mixCards = remember(s, discoveryTitle, discoverySub, albumMixTitle, albumMixSub, genreMixSub, artistMixSub) {
                buildList {
                    add(HomeMixCardSpec("random", discoveryTitle, discoverySub, 0.28f, s.random.firstOrNull()?.coverArtId, "random"))
                    add(HomeMixCardSpec("albums", albumMixTitle, albumMixSub, 0.20f, s.random.getOrNull(1)?.coverArtId ?: s.newest.firstOrNull()?.coverArtId, "albums"))
                    s.topGenres.take(2).forEachIndexed { idx, g ->
                        add(HomeMixCardSpec("genre-${g.name}", g.name, genreMixSub, if (idx == 0) 0.24f else 0.16f, kind = "genre", genre = g.name))
                    }
                    s.topArtists.take(2).forEachIndexed { idx, a ->
                        add(HomeMixCardSpec("artist-${a.id}", a.name, artistMixSub, if (idx == 0) 0.22f else 0.15f, a.coverArtId, "artist", id = a.id))
                    }
                }
            }

            val leadAlbum = resolveLeadAlbum(s, liveTrack)
            val recentShelf = s.recent.filter { it.id != leadAlbum?.id }

            LazyColumn(
                contentPadding = PaddingValues(top = 24.dp, bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
                modifier = Modifier.statusBarsPadding(),
            ) {
                if (config.showMomentCard) {
                    item {
                        MomentCompactStrip(
                            clock = clock,
                            weather = weather,
                            onConfigureCity = onOpenSettings,
                            modifier = Modifier.padding(horizontal = 24.dp),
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
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
                if (recentShelf.isNotEmpty()) {
                    item { AlbumCarousel(stringResource(R.string.section_recently_played), recentShelf, container, config, onOpenAlbum, edgeToEdge = true) }
                }
                if (s.newest.isNotEmpty()) {
                    item { AlbumCarousel(stringResource(R.string.section_recently_added), s.newest, container, config, onOpenAlbum, edgeToEdge = true) }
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
                                        .clip(CircleShape)
                                        .background(colors.surfaceElevated.copy(alpha = 0.85f))
                                        .border(1.dp, colors.border.copy(alpha = 0.45f), CircleShape)
                                        .bounceClickable(pressedScale = 0.92f, haptic = true) {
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
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = colors.accentStrong,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .graphicsLayer { rotationZ = rerollRotation },
                                    )
                                    Text(stringResource(R.string.action_reroll), color = colors.inkMuted, fontSize = 12.sp)
                                }
                            },
                        )
                    }
                }
                if (s.frequent.isNotEmpty()) {
                    item { AlbumCarousel(stringResource(R.string.section_most_played), s.frequent, container, config, onOpenAlbum, edgeToEdge = true) }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(R.string.section_mixes),
                            color = colors.ink,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(mixCards, key = { it.key }) { spec ->
                                MixHeroCard(spec = spec, container = container, config = config, busy = busyMixKey == spec.key) {
                                    playMix(spec)
                                }
                            }
                        }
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
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(s.topGenres, key = { it.name }) { g ->
                                Text(
                                    g.name,
                                    color = colors.inkMuted,
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.surfaceElevated.copy(alpha = 0.72f))
                                        .border(1.dp, colors.border.copy(alpha = 0.42f), CircleShape)
                                        .bounceClickable(pressedScale = 0.94f) { onOpenGenre(g.name) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletAlbumsView(container: SarauAppContainer, config: SarauConfig, onOpenAlbum: (String) -> Unit) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val offlineIdx by container.offlineStore.index.collectAsState()
    var sortKind by remember { mutableStateOf("by_year_desc") }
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

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 180.dp),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.nav_albums), color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                if (offlineFallback) {
                    OfflineModeBanner(
                        downloadedCount = albums.size,
                        onRetry = {
                            container.connect.start(config)
                            reloadTick += 1
                        },
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.16f))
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
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(14.dp))
                            Text(stringResource(R.string.action_mix), color = colors.accentStrong, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    items(ALBUM_SORT_OPTIONS, key = { it.first }) { (kind, label) ->
                        val selected = sortKind == kind
                        Text(
                            label,
                            color = if (selected) colors.accentInk else colors.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) colors.accent else colors.surface)
                                .bounceClickable(pressedScale = 0.94f) { sortKind = kind }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
        if (loading) {
            item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().height(260.dp)) { LoadingBox() } }
        } else {
            items(albums, key = { it.id }) { album ->
                val shape = RoundedCornerShape(14.dp)
                Column(modifier = Modifier.clip(shape).bounceClickable(pressedScale = 0.96f) { onOpenAlbum(album.id) }) {
                    AsyncImage(
                        model = rememberCoverRequest(container.api.coverUrl(config, album.coverArtId, 520)),
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(colors.surfaceElevated),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(album.name, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(album.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TabletArtistsView(container: SarauAppContainer, config: SarauConfig, onOpenArtist: (String) -> Unit) {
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

    if (loading) return LoadingBox()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.nav_artists), color = colors.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        }
        items(artists, key = { it.id }) { artist ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).bounceClickable(pressedScale = 0.95f) { onOpenArtist(artist.id) }.padding(6.dp),
            ) {
                val url = container.api.coverUrl(config, artist.coverArtId, 360)
                if (url != null) {
                    AsyncImage(
                        model = rememberCoverRequest(url),
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth(0.92f).aspectRatio(1f).clip(CircleShape).background(colors.surfaceElevated),
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxWidth(0.92f).aspectRatio(1f).clip(CircleShape).background(lerp(colors.surfaceElevated, colors.accent, 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(artist.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?", color = colors.accentStrong, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(artist.name, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TabletGenresView(container: SarauAppContainer, config: SarauConfig, onOpenGenre: (String) -> Unit) {
    Box(modifier = Modifier.statusBarsPadding()) {
        GenreTreeBrowser(
            container = container,
            config = config,
            topPadding = 20.dp,
            bottomPadding = 128.dp,
            onOpenGenre = onOpenGenre,
        )
    }
}

@Composable
private fun TabletSearchView(
    container: SarauAppContainer,
    config: SarauConfig,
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
            container.playTracks(
                listOf(
                    Track(
                        id = hit.trackId,
                        title = hit.title,
                        artist = hit.artist,
                        artistId = hit.artistId,
                        album = hit.album,
                        albumId = hit.albumId,
                        coverArtId = hit.coverArtId,
                    ),
                ),
                0,
            )
        }
    }

    val indexedCount = indexStatus?.indexedCount ?: lyricsRes?.indexedCount ?: 0L

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 24.dp, vertical = 22.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Artistas, álbuns, faixas ou trechos de letra...", color = colors.inkSubtle) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border, focusedTextColor = colors.ink, unfocusedTextColor = colors.ink),
                modifier = Modifier.weight(1f).widthIn(max = 540.dp),
            )
            Text(
                text = if (indexStatus?.running == true) "Indexando ($indexedCount)" else "Indexar letras ($indexedCount)",
                color = colors.accentStrong,
                fontSize = 12.sp,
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
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        val hits = lyricsRes?.hits.orEmpty()
        val ownedTitles = results?.albums?.map { it.name.trim().lowercase(java.util.Locale.ROOT) }?.toSet().orEmpty()
        val filteredExternal = if (slskdEnabled) {
            externalAlbums.filterNot { it.title.trim().lowercase(java.util.Locale.ROOT) in ownedTitles }
        } else {
            emptyList()
        }
        if (results != null || hits.isNotEmpty() || (slskdEnabled && (discoverLoading || filteredExternal.isNotEmpty()))) {
            val data = results
            LazyColumn(contentPadding = PaddingValues(bottom = 128.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (data != null && data.artists.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(data.artists, key = { it.id }) { a ->
                                Text(
                                    a.name,
                                    color = colors.ink,
                                    fontSize = 13.sp,
                                    modifier = Modifier.clip(CircleShape).background(colors.surfaceElevated).bounceClickable { onOpenArtist(a.id) }.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
                if (data != null && data.albums.isNotEmpty()) {
                    item { AlbumCarousel(stringResource(R.string.nav_albums), data.albums, container, config, onOpenAlbum) }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabletAlbumDetailView(
    container: SarauAppContainer,
    config: SarauConfig,
    id: String,
    splitPane: Boolean,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember(id) { mutableStateOf<AlbumDetail?>(null) }
    var linerNotes by remember(id) { mutableStateOf<AlbumLinerNotes?>(null) }
    var starred by remember(id) { mutableStateOf(false) }
    var shareOpen by remember(id) { mutableStateOf(false) }
    var editingAlbumGenres by remember(id) { mutableStateOf(false) }
    var editingTrackGenres by remember(id) { mutableStateOf<Track?>(null) }
    var genreNotice by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var targetGlow by remember(id) { mutableStateOf(colors.accent) }
    val snapshot by container.snapshot.collectAsState()
    val currentPlayingTrackId = snapshot?.let { container.currentTrack(it)?.id }

    val offlineIdx by container.offlineStore.index.collectAsState()
    val dlProgressMap by container.offlineStore.downloadingAlbums.collectAsState()
    val portableDevices by container.portableAlbumDevices.collectAsState()
    val albumDeviceBadges = portableDevices[id].orEmpty()
    val isOffline = offlineIdx.albums.containsKey(id)
    val dlProgress = dlProgressMap[id]

    LaunchedEffect(id) {
        loading = true
        linerNotes = null
        runCatching { container.api.getAlbumDetail(config, id) }.onSuccess {
            detail = it
            starred = it.album.starred
        }.onFailure {
            val offline = container.offlineStore.downloadedAlbums().firstOrNull { it.album.id == id }
            if (offline != null) {
                detail = offline
                starred = offline.album.starred
            }
        }
        loading = false
        val lang = java.util.Locale.getDefault().language.ifBlank { "pt" }
        runCatching { container.api.getAlbumNotes(config, id, lang) }
            .onSuccess { linerNotes = it }
    }
    LaunchedEffect(detail?.album?.coverArtId) {
        val coverId = detail?.album?.coverArtId ?: return@LaunchedEffect
        val url = container.api.coverUrl(config, coverId, 160) ?: return@LaunchedEffect
        DynamicTintExtractor.extractAccent(context, url)?.let { targetGlow = it }
    }
    val glow by animateColorAsState(targetGlow, tween(340), label = "tabletAlbumGlow")

    if (loading) return LoadingBox()
    val d = detail ?: return MessageBox("Álbum não encontrado.")

    val trackCount = if (d.tracks.isNotEmpty()) d.tracks.size else d.album.songCount
    val durMs = if (d.album.durationMs > 0L) d.album.durationMs else d.tracks.sumOf { it.durationMs }
    val metaLine = listOfNotNull(
        formatReleaseDate(d.album.releaseDate, d.album.year),
        when {
            trackCount == 1 -> stringResource(R.string.album_tracks_one)
            trackCount > 1 -> stringResource(R.string.album_tracks_many, trackCount)
            else -> null
        },
        formatAlbumDuration(durMs).takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    val quality = remember(d.tracks) { formatAlbumQuality(d.tracks) }
    val genres = remember(d.album.genres, d.album.genre) {
        d.album.genres.ifEmpty { listOfNotNull(d.album.genre?.takeIf { it.isNotBlank() }) }
    }

    val heroBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AsyncImage(
                model = rememberCoverRequest(container.api.coverUrl(config, d.album.coverArtId, 1000)),
                contentDescription = d.album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 320.dp)
                    .aspectRatio(1f)
                    .shadow(22.dp, RoundedCornerShape(20.dp), ambientColor = glow.copy(alpha = 0.45f), spotColor = glow.copy(alpha = 0.45f))
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceElevated),
            )
            Text(d.album.name, color = colors.ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(
                d.album.artist,
                color = colors.inkMuted,
                fontSize = 15.sp,
                modifier = Modifier.clickable(enabled = d.album.artistId != null) { d.album.artistId?.let(onOpenArtist) },
            )
            if (metaLine.isNotEmpty()) Text(metaLine, color = colors.inkSubtle, fontSize = 12.sp, textAlign = TextAlign.Center)
            if (quality.isNotEmpty()) {
                Text(
                    quality,
                    color = colors.inkMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.clip(CircleShape).background(colors.surfaceElevated.copy(alpha = 0.78f)).border(1.dp, colors.border.copy(alpha = 0.4f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
            if (albumDeviceBadges.isNotEmpty()) {
                PortableDeviceBadgesRow(
                    badges = albumDeviceBadges,
                    compact = false,
                    centered = true,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                genres.forEach { g ->
                    Text(
                        g,
                        color = colors.accentStrong,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(CircleShape).background(colors.accent.copy(alpha = 0.14f)).bounceClickable { onOpenGenre(g) }.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceElevated)
                        .bounceClickable { editingAlbumGenres = true }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(12.dp))
                    Text(
                        if (genres.isEmpty()) "Adicionar gêneros" else "Editar",
                        color = colors.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            genreNotice?.let { msg ->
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
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        if (d.tracks.isNotEmpty()) {
                            container.sendCommand(ClientCommand.SetShuffle(false))
                            container.playTracks(d.tracks, 0)
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(stringResource(R.string.action_play), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (starred) colors.accent.copy(alpha = 0.18f) else colors.surfaceElevated.copy(alpha = 0.78f))
                        .border(1.dp, if (starred) colors.accent.copy(alpha = 0.50f) else colors.border.copy(alpha = 0.45f), CircleShape)
                        .bounceClickable(pressedScale = 0.90f) {
                            val next = !starred
                            starred = next
                            scope.launch {
                                runCatching { container.api.setStarred(config, d.album.id, next) }.onFailure { starred = !next }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (starred) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = stringResource(R.string.action_favorite_album), tint = if (starred) colors.accent else colors.inkMuted)
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (isOffline) colors.ok.copy(alpha = 0.16f) else colors.surfaceElevated.copy(alpha = 0.78f))
                        .border(1.dp, if (isOffline) colors.ok.copy(alpha = 0.50f) else colors.border.copy(alpha = 0.45f), CircleShape)
                        .bounceClickable(pressedScale = 0.90f) {
                            when {
                                isOffline -> container.offlineStore.removeAlbum(d.album.id)
                                dlProgress == null -> container.offlineStore.downloadAlbum(config, d)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        dlProgress != null -> CircularProgressIndicator(progress = { dlProgress }, strokeWidth = 2.5.dp, color = colors.accentStrong, modifier = Modifier.size(22.dp))
                        isOffline -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Remover offline", tint = colors.ok, modifier = Modifier.size(20.dp))
                        else -> Icon(Icons.Rounded.Download, contentDescription = "Baixar offline", tint = colors.inkMuted, modifier = Modifier.size(20.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceElevated.copy(alpha = 0.78f))
                        .border(1.dp, colors.border.copy(alpha = 0.45f), CircleShape)
                        .bounceClickable(pressedScale = 0.90f) { shareOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Compartilhar Story", tint = colors.inkMuted, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    if (splitPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(lerp(colors.bg, glow, 0.28f), colors.bg)))
                .statusBarsPadding()
                .padding(top = 64.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            heroBlock(Modifier.width(340.dp).verticalScroll(rememberScrollState()).padding(bottom = 128.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(d.tracks, key = { idx, t -> "${t.id}-$idx" }) { idx, track ->
                    TrackRowItem(track, idx, d.tracks, container, onEditGenres = { editingTrackGenres = it })
                }
                linerNotes?.let { notes ->
                    item {
                        Box(modifier = Modifier.padding(top = 12.dp)) {
                            AlbumLinerNotesCard(notes = notes)
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(colors.bg, glow, 0.28f), colors.bg))).statusBarsPadding(),
            contentPadding = PaddingValues(top = 64.dp, start = 24.dp, end = 24.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { heroBlock(Modifier.fillMaxWidth().padding(bottom = 18.dp)) }
            itemsIndexed(d.tracks, key = { idx, t -> "${t.id}-$idx" }) { idx, track ->
                TrackRowItem(track, idx, d.tracks, container, onEditGenres = { editingTrackGenres = it })
            }
            linerNotes?.let { notes ->
                item {
                    Box(modifier = Modifier.padding(top = 12.dp)) {
                        AlbumLinerNotesCard(notes = notes)
                    }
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
                    runCatching { container.api.getAlbumDetail(config, id) }.onSuccess { detail = it }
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
                    runCatching { container.api.getAlbumDetail(config, id) }.onSuccess { detail = it }
                }
            },
        )
    }
}

@Composable
private fun TabletArtistDetailView(
    container: SarauAppContainer,
    config: SarauConfig,
    id: String,
    slskdEnabled: Boolean,
    downloadJobs: List<DownloadJob>,
    onRequestDownload: (RequestDownloadBody) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    var detail by remember(id) { mutableStateOf<ArtistDetail?>(null) }
    var discography by remember(id) { mutableStateOf<app.sarau.model.ArtistDiscographyCheck?>(null) }
    var mixing by remember(id) { mutableStateOf(false) }
    var editingGenres by remember(id) { mutableStateOf(false) }
    var genreNotice by remember(id) { mutableStateOf<String?>(null) }

    LaunchedEffect(id) {
        discography = null
        runCatching { container.api.getArtistDetail(config, id) }
            .onSuccess { detail = it }
            .onFailure {
                container.offlineStore.offlineArtistDetail(id)?.let { detail = it }
            }
        val lang = java.util.Locale.getDefault().language.ifBlank { "pt" }
        runCatching { container.api.getArtistDiscography(config, id, lang) }
            .onSuccess { discography = it }
    }
    val d = detail ?: return LoadingBox()
    val bio = d.biography?.takeIf { it.isNotBlank() } ?: discography?.biography?.takeIf { it.isNotBlank() }
    val years = d.albums.mapNotNull { it.year?.takeIf { y -> y > 0 } }
    val era = if (years.isEmpty()) null else if (years.min() == years.max()) "${years.min()}" else "${years.min()}–${years.max()}"

    LazyColumn(
        contentPadding = PaddingValues(top = 70.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier.statusBarsPadding(),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                AsyncImage(
                    model = rememberCoverRequest(container.api.coverUrl(config, d.artist.coverArtId, 480)),
                    contentDescription = d.artist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(152.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceElevated).border(1.dp, colors.ink.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.artist.name, color = colors.ink, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(
                        buildString {
                            append("${d.albums.size} álbuns")
                            era?.let { append(" · $it") }
                            discography?.takeIf { it.totalStudioAlbums > 0 }?.let {
                                append(" · ${it.ownedStudioAlbums}/${it.totalStudioAlbums} de estúdio")
                            }
                        },
                        color = colors.inkMuted,
                        fontSize = 14.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (d.topTracks.isNotEmpty()) {
                            Button(
                                onClick = { container.playTracks(d.topTracks, 0) },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Populares")
                            }
                        }
                        Button(
                            enabled = !mixing,
                            onClick = {
                                mixing = true
                                scope.launch {
                                    runCatching { container.api.getMix(config, kind = "artist", id = d.artist.id, size = 40) }
                                        .onSuccess {
                                            if (it.tracks.isNotEmpty()) {
                                                container.sendCommand(ClientCommand.SetShuffle(false))
                                                container.playTracks(it.tracks, 0)
                                            }
                                        }
                                    mixing = false
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.ink),
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_mix))
                        }
                        Button(
                            onClick = { editingGenres = true },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.ink),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Gêneros")
                        }
                    }
                    genreNotice?.let { msg ->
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
        }
        if (d.topTracks.isNotEmpty()) {
            item { ArtistTopTracksSection(d.topTracks, container, config, modifier = Modifier.padding(horizontal = 24.dp)) }
        }
        item { AlbumCarousel("Discografia", d.albums, container, config, onOpenAlbum, edgeToEdge = true) }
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
            item { ArtistSimilarRow(d.similarArtists, container, config, onOpenArtist, edgeToEdge = true) }
        }
        if (bio != null) {
            item { ArtistBioCard(biography = bio, modifier = Modifier.padding(horizontal = 24.dp)) }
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

@Composable
private fun TabletGenreDetailView(
    container: SarauAppContainer,
    config: SarauConfig,
    genreName: String,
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

    LaunchedEffect(genreName) {
        loading = true
        runCatching { container.api.getAlbums(config, kind = "by_genre", size = 180, genre = genreName) }.onSuccess { albums = it }
        runCatching { container.api.getGenreTree(config) }.onSuccess { tree = it }
        loading = false
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 180.dp),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 70.dp, bottom = 128.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(genreName, color = colors.ink, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                        Text("${albums.size} álbuns", color = colors.inkMuted, fontSize = 13.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            enabled = busyMode == null,
                            onClick = {
                                busyMode = "albums"
                                scope.launch {
                                    runCatching { container.api.getMix(config, kind = "genre", mode = "albums", genre = genreName, size = 40) }
                                        .onSuccess {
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
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.mix_by_albums))
                        }
                        Button(
                            enabled = busyMode == null,
                            onClick = {
                                busyMode = "tracks"
                                scope.launch {
                                    runCatching { container.api.getMix(config, kind = "genre", mode = "tracks", genre = genreName, size = 40) }
                                        .onSuccess { if (it.tracks.isNotEmpty()) container.playTracks(it.tracks, 0) }
                                    busyMode = null
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.ink),
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.mix_by_tracks))
                        }
                    }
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
            }
        }
        if (loading) {
            item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().height(220.dp)) { LoadingBox() } }
        } else {
            items(albums, key = { it.id }) { album ->
                val shape = RoundedCornerShape(14.dp)
                Column(modifier = Modifier.clip(shape).bounceClickable(pressedScale = 0.96f) { onOpenAlbum(album.id) }) {
                    AsyncImage(
                        model = rememberCoverRequest(container.api.coverUrl(config, album.coverArtId, 520)),
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(colors.surfaceElevated),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(album.name, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(album.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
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
                    runCatching { container.api.getAlbums(config, kind = "by_genre", size = 180, genre = genreName) }.onSuccess { albums = it }
                }
            },
        )
    }
}

@Composable
private fun TabletNowPlayingFullscreen(
    container: SarauAppContainer,
    config: SarauConfig,
    track: Track,
    isPlaying: Boolean,
    shuffle: Boolean,
    repeat: RepeatMode,
    queue: List<Track>,
    currentIndex: Int?,
    activeDeviceName: String,
    onDismiss: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
) {
    BackHandler(enabled = true, onBack = onDismiss)
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val spectrum by container.spectrum.collectAsState()
    val weather by container.weather.collectAsState()
    val clock = rememberLiveClock()
    val isLocalAudio = container.isThisDeviceActive()

    var visStyle by remember { mutableStateOf(VisualizerStyle.AURORA) }
    var showLyricsPane by remember { mutableStateOf(true) }
    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    var loadingLyrics by remember { mutableStateOf(false) }

    val dragY = remember { Animatable(0f) }
    val dismissPx = remember(density) { with(density) { 100.dp.toPx() } }
    val queuePx = remember(density) { with(density) { 72.dp.toPx() } }

    LaunchedEffect(track.id, showLyricsPane) {
        if (showLyricsPane && lyrics == null) {
            loadingLyrics = true
            runCatching { container.api.getLyrics(config, track.id, track.artist, track.title) }
                .onSuccess { lyrics = it }
                .onFailure { lyrics = Lyrics() }
            loadingLyrics = false
        }
    }

    val reducedMotion = rememberReducedMotion()
    val coverScale by animateFloatAsState(if (isPlaying) 1f else 0.94f, SarauMotion.CoverScaleSpring, label = "tabCoverScale")
    val playCorner by animateDpAsState(
        targetValue = if (isPlaying && !reducedMotion) 20.dp else 31.dp,
        animationSpec = SarauMotion.MorphCornerSpring,
        label = "tabPlayCorner",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragY.value }
            .background(colors.bg)
            .background(Brush.radialGradient(listOf(lerp(colors.bg, colors.accent, 0.34f), colors.bg)))
            .pointerInput(onDismiss, onOpenQueue) {
                var upTotal = 0f
                var lastY = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        upTotal = 0f
                        lastY = 0f
                    },
                    onVerticalDrag = { change, amount ->
                        if (dragY.value > 0f || amount > 0f && upTotal == 0f) {
                            change.consume()
                            lastY = amount
                            val next = (dragY.value + amount).coerceAtLeast(0f)
                            scope.launch { dragY.snapTo(next) }
                        } else if (dragY.value == 0f && amount < 0f || upTotal < 0f) {
                            change.consume()
                            lastY = amount
                            upTotal = (upTotal + amount).coerceAtMost(0f)
                        }
                    },
                    onDragEnd = {
                        scope.launch {
                            when {
                                dragY.value > dismissPx || lastY > 28f -> {
                                    dragY.animateTo(1800f, tween(200))
                                    onDismiss()
                                }
                                upTotal < -queuePx || lastY < -24f -> {
                                    dragY.animateTo(0f, spring(stiffness = 420f))
                                    onOpenQueue()
                                }
                                else -> dragY.animateTo(0f, spring(stiffness = 420f))
                            }
                        }
                    },
                )
            },
    ) {
        AudioVisualizerCanvas(
            bands = spectrum,
            isPlaying = isPlaying,
            isLocalAudio = isLocalAudio,
            style = visStyle,
            primaryColor = colors.accent,
            secondaryColor = colors.accentStrong,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.action_minimize), tint = colors.ink, modifier = Modifier.size(30.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceElevated.copy(alpha = 0.72f))
                            .border(1.dp, colors.border.copy(alpha = 0.42f), CircleShape)
                            .bounceClickable { visStyle = visStyle.next() }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(16.dp))
                        Text(stringResource(visStyle.labelRes), color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    MomentAmbientCorner(clock = clock, weather = weather, showPhrase = false)
                }
            }

            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                // Left pane: big artwork + metadata + transport controls
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val coverShape = if (visStyle == VisualizerStyle.VINYL) CircleShape else RoundedCornerShape(8.dp)
                    AsyncImage(
                        model = rememberCoverRequest(container.api.coverUrl(config, track.coverArtId, 1000)),
                        contentDescription = track.album,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .widthIn(max = 360.dp)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                scaleX = coverScale
                                scaleY = coverScale
                            }
                            .shadow(24.dp, coverShape, ambientColor = colors.accent.copy(alpha = 0.42f), spotColor = colors.accent.copy(alpha = 0.42f))
                            .clip(coverShape)
                            .background(colors.surfaceElevated),
                    )
                    Text(track.title, color = colors.ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${track.artist} · ${track.album}",
                        color = colors.inkMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.clickable {
                            when {
                                track.artistId != null -> onOpenArtist(track.artistId)
                                track.albumId != null -> onOpenAlbum(track.albumId)
                            }
                        },
                    )
                    val spec = formatAudioBadge(track)
                    if (spec.isNotEmpty()) {
                        Text(spec, color = colors.inkSubtle, fontSize = 11.sp)
                    }
                    NowPlayingScrubSection(container = container, track = track)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { container.toggleShuffle() }) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, tint = if (shuffle) colors.accent else colors.inkMuted)
                        }
                        IconButton(onClick = { container.previousTrack() }) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = colors.ink, modifier = Modifier.size(32.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 72.dp, height = 56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.accent)
                                .bounceClickable(0.92f, haptic = true) { container.togglePlayPause() },
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (scaleIn(initialScale = 0.9f, animationSpec = tween(110)) + fadeIn(tween(110))) togetherWith
                                        (scaleOut(targetScale = 0.9f, animationSpec = tween(90)) + fadeOut(tween(90)))
                                },
                                label = "tabFsPlay",
                            ) { playing ->
                                Icon(
                                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = colors.accentInk,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .graphicsLayer {
                                            translationX = if (!playing) 2.dp.toPx() else 0f
                                        },
                                )
                            }
                        }
                        IconButton(onClick = { container.nextTrack() }) {
                            Icon(Icons.Default.SkipNext, contentDescription = null, tint = colors.ink, modifier = Modifier.size(32.dp))
                        }
                        IconButton(onClick = { container.cycleRepeat() }) {
                            Icon(if (repeat == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, contentDescription = null, tint = if (repeat != RepeatMode.OFF) colors.accent else colors.inkMuted)
                        }
                    }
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onOpenDevices) {
                            Icon(Icons.Default.Cast, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(activeDeviceName, color = colors.inkMuted)
                        }
                        IconButton(onClick = { container.toggleRadio() }) {
                            Icon(Icons.Rounded.Radio, contentDescription = "Rádio infinita", tint = if (radioOn) colors.accentStrong else colors.inkMuted, modifier = Modifier.size(19.dp))
                        }
                        TextButton(onClick = { showSleepDialog = true }) {
                            Icon(Icons.Rounded.Bedtime, contentDescription = "Sleep Timer", tint = if (sleepTimer != null) colors.accentStrong else colors.inkMuted, modifier = Modifier.size(18.dp))
                            if (sleepBadge != null) {
                                Spacer(Modifier.width(4.dp))
                                Text(sleepBadge, color = colors.accentStrong, fontSize = 11.sp)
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
                }

                // Right pane: toggleable synced Lyrics / Queue
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface.copy(alpha = 0.56f))
                        .border(1.dp, colors.border.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                        .padding(16.dp),
                ) {
                    SlidingSegmentedPill(
                        options = listOf(stringResource(R.string.tab_lyrics), stringResource(R.string.action_queue)),
                        selectedIndex = if (showLyricsPane) 0 else 1,
                        onSelect = { idx -> showLyricsPane = idx == 0 },
                        containerColor = colors.surfaceElevated.copy(alpha = 0.8f),
                        pillColor = colors.accent,
                        activeTextColor = colors.accentInk,
                        inactiveTextColor = colors.inkMuted,
                        modifier = Modifier.width(176.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    AnimatedContent(
                        targetState = showLyricsPane,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                            } else {
                                (fadeIn(tween(180)) + scaleIn(initialScale = 0.98f, animationSpec = tween(200))) togetherWith
                                    fadeOut(tween(120))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = "tabLyricsQueue",
                    ) { lyricsTab ->
                        if (lyricsTab) {
                            NowPlayingLyricsBox(container = container, lyrics = lyrics, loadingLyrics = loadingLyrics, modifier = Modifier.fillMaxSize())
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                itemsIndexed(queue, key = { idx, t -> "${t.id}-$idx" }) { idx, t ->
                                    val isCurr = idx == currentIndex
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isCurr) colors.accent.copy(alpha = 0.16f) else Color.Transparent)
                                            .clickable { container.sendCommand(ClientCommand.JumpToIndex(idx)) }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(t.title, color = if (isCurr) colors.accentStrong else colors.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(t.artist, color = colors.inkMuted, fontSize = 12.sp, maxLines = 1)
                                        }
                                        Text(formatDuration(t.durationMs), color = colors.inkSubtle, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
