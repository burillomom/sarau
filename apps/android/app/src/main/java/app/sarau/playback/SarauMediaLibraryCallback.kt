package app.sarau.playback

import android.content.Context
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import app.sarau.R
import app.sarau.model.Album
import app.sarau.model.AlbumDetail
import app.sarau.model.Artist
import app.sarau.model.Genre
import app.sarau.model.RepeatMode
import app.sarau.model.SearchResults
import app.sarau.model.Track
import app.sarau.playback.SarauAutoIds.AutoNode
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

@OptIn(UnstableApi::class)
class SarauMediaLibraryCallback(
    private val context: Context,
    private val container: SarauAppContainer,
) : MediaLibraryService.MediaLibrarySession.Callback {
    companion object {
        val CMD_FAVORITE = SessionCommand("app.sarau.auto.FAVORITE", Bundle.EMPTY)
        val CMD_SHUFFLE = SessionCommand("app.sarau.auto.SHUFFLE", Bundle.EMPTY)
        val CMD_REPEAT = SessionCommand("app.sarau.auto.REPEAT", Bundle.EMPTY)

        private const val KEY_CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val KEY_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        private const val CACHE_TTL_MS = 60_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var albumsCache: Pair<Long, List<Album>>? = null

    @Volatile
    private var artistsCache: Pair<Long, List<Artist>>? = null

    @Volatile
    private var genresCache: Pair<Long, List<Genre>>? = null

    private val albumDetailCache = ConcurrentHashMap<String, Pair<Long, AlbumDetail>>()
    private val searchCache = ConcurrentHashMap<String, SearchResults>()
    private val searchTrackCache = ConcurrentHashMap<String, Track>()

    fun release() {
        scope.cancel()
    }

    fun buildCustomLayout(
        starred: Boolean,
        shuffle: Boolean,
        repeat: RepeatMode,
    ): List<CommandButton> {
        val favButton = CommandButton.Builder(
            if (starred) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        )
            .setSessionCommand(CMD_FAVORITE)
            .setDisplayName(
                context.getString(if (starred) R.string.auto_unfavorite else R.string.auto_favorite),
            )
            .build()

        val shuffleButton = CommandButton.Builder(
            if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        )
            .setSessionCommand(CMD_SHUFFLE)
            .setDisplayName(context.getString(R.string.action_shuffle))
            .build()

        val repeatIcon = when (repeat) {
            RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE
            RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL
            RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF
        }
        val repeatButton = CommandButton.Builder(repeatIcon)
            .setSessionCommand(CMD_REPEAT)
            .setDisplayName(context.getString(R.string.action_repeat))
            .build()

        return listOf(favButton, shuffleButton, repeatButton)
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(CMD_FAVORITE)
            .add(CMD_SHUFFLE)
            .add(CMD_REPEAT)
            .build()

        val extras = Bundle().apply {
            putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
            putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
            putBoolean(KEY_CONTENT_STYLE_SUPPORTED, true)
            putBoolean(KEY_SEARCH_SUPPORTED, true)
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }

        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(sessionCommands)
            .setSessionExtras(extras)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            CMD_FAVORITE.customAction -> container.toggleFavoriteCurrentTrack()
            CMD_SHUFFLE.customAction -> container.toggleShuffle()
            CMD_REPEAT.customAction -> container.cycleRepeat()
            else -> return Futures.immediateFuture(
                SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED),
            )
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val rootNode = if (params?.isRecent == true) AutoNode.Recent else AutoNode.Root
        val extras = Bundle().apply {
            putBoolean(KEY_CONTENT_STYLE_SUPPORTED, true)
            putBoolean(KEY_SEARCH_SUPPORTED, true)
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }
        val libraryParams = MediaLibraryService.LibraryParams.Builder()
            .setExtras(extras)
            .build()
        val item = MediaItem.Builder()
            .setMediaId(SarauAutoIds.encode(rootNode))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(context.getString(R.string.app_name))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .build(),
            )
            .build()
        return Futures.immediateFuture(LibraryResult.ofItem(item, libraryParams))
    }

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        val node = SarauAutoIds.parse(parentId) ?: return Futures.immediateFuture(
            LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
        )

        scope.launch {
            runCatching {
                val cfg = container.config.value
                val allItems: List<MediaItem> = when (node) {
                    AutoNode.Root -> listOf(
                        browsableTab(
                            node = AutoNode.TabHome,
                            title = context.getString(R.string.nav_home),
                            iconRes = R.drawable.ic_auto_home,
                            childStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                        ),
                        browsableTab(
                            node = AutoNode.TabAlbums,
                            title = context.getString(R.string.nav_albums),
                            iconRes = R.drawable.ic_auto_albums,
                            childStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                        ),
                        browsableTab(
                            node = AutoNode.TabArtists,
                            title = context.getString(R.string.nav_artists),
                            iconRes = R.drawable.ic_auto_artists,
                            childStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
                        ),
                        browsableTab(
                            node = AutoNode.TabGenres,
                            title = context.getString(R.string.nav_genres),
                            iconRes = R.drawable.ic_auto_genres,
                            childStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
                        ),
                    )

                    AutoNode.Recent -> {
                        val curr = container.currentTrack()
                        if (curr != null) {
                            listOf(container.buildTrackMediaItem(curr, cfg))
                        } else {
                            val home = container.api.getHome(cfg)
                            home.recent.take(4).map { albumItem(it) }
                        }
                    }

                    AutoNode.TabHome -> {
                        val home = runCatching { container.api.getHome(cfg) }.getOrNull()
                        if (home != null) {
                            buildList {
                                val recentGroup = context.getString(R.string.section_recently_played)
                                home.recent.take(8).forEach { add(albumItem(it, groupTitle = recentGroup)) }

                                val mixGroup = context.getString(R.string.auto_quick_mixes)
                                add(
                                    playableMixItem(
                                        node = AutoNode.PlayMix(kind = "random"),
                                        title = context.getString(R.string.mix_discovery),
                                        subtitle = context.getString(R.string.mix_discovery_sub),
                                        groupTitle = mixGroup,
                                    ),
                                )
                                add(
                                    playableMixItem(
                                        node = AutoNode.PlayMix(kind = "albums"),
                                        title = context.getString(R.string.mix_albums),
                                        subtitle = context.getString(R.string.mix_albums_sub),
                                        groupTitle = mixGroup,
                                    ),
                                )

                                val newestGroup = context.getString(R.string.section_recently_added)
                                home.newest.take(8).forEach { add(albumItem(it, groupTitle = newestGroup)) }

                                val randomGroup = context.getString(R.string.section_random_albums)
                                home.random.take(8).forEach { add(albumItem(it, groupTitle = randomGroup)) }

                                val frequentGroup = context.getString(R.string.section_most_played)
                                home.frequent.take(8).forEach { add(albumItem(it, groupTitle = frequentGroup)) }
                            }
                        } else {
                            // Offline fallback for Android Auto when Hub is unreachable.
                            container.offlineStore.downloadedAlbums().map { albumItem(it.album, groupTitle = "Offline") }
                        }
                    }

                    AutoNode.TabAlbums -> {
                        val online = runCatching { getAlbumsCached() }.getOrNull()
                        if (online != null) {
                            online.map { albumItem(it) }
                        } else {
                            container.offlineStore.downloadedAlbums().map { albumItem(it.album) }
                        }
                    }

                    AutoNode.TabArtists -> getArtistsCached().map { artistItem(it) }

                    AutoNode.TabGenres -> getGenresCached().map { genreItem(it) }

                    is AutoNode.Album -> {
                        val detail = runCatching { getAlbumDetailCached(node.id) }.getOrNull()
                            ?: container.offlineStore.downloadedAlbums().firstOrNull { it.album.id == node.id }
                            ?: throw IllegalStateException("Album unavailable offline")
                        detail.tracks.mapIndexed { idx, track ->
                            playableAlbumTrackItem(node.id, idx, track)
                        }
                    }

                    is AutoNode.Artist -> {
                        val detail = container.api.getArtistDetail(cfg, node.id)
                        buildList {
                            add(
                                playableMixItem(
                                    node = AutoNode.PlayMix(kind = "artist", arg = node.id),
                                    title = "${detail.artist.name} · ${context.getString(R.string.mix_by_albums)}",
                                    subtitle = context.getString(R.string.mix_artist_sub),
                                ),
                            )
                            detail.albums.forEach { add(albumItem(it)) }
                        }
                    }

                    is AutoNode.Genre -> {
                        val albums = container.api.getAlbums(
                            config = cfg,
                            kind = "by_genre",
                            size = 120,
                            genre = node.name,
                        )
                        buildList {
                            add(
                                playableMixItem(
                                    node = AutoNode.PlayMix(kind = "genre", arg = node.name, mode = "albums"),
                                    title = context.getString(R.string.mix_by_albums),
                                    subtitle = node.name,
                                ),
                            )
                            add(
                                playableMixItem(
                                    node = AutoNode.PlayMix(kind = "genre", arg = node.name, mode = "tracks"),
                                    title = context.getString(R.string.mix_by_tracks),
                                    subtitle = node.name,
                                ),
                            )
                            albums.forEach { add(albumItem(it)) }
                        }
                    }

                    is AutoNode.PlayAlbumTrack,
                    is AutoNode.PlayMix,
                    is AutoNode.PlaySearchTrack,
                    -> emptyList()
                }
                SarauAutoIds.paginate(allItems, page, pageSize)
            }.onSuccess { slice ->
                future.set(LibraryResult.ofItemList(ImmutableList.copyOf(slice), params))
            }.onFailure {
                future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_IO))
            }
        }
        return future
    }

    override fun onSearch(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        val future = SettableFuture.create<LibraryResult<Void>>()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            session.notifySearchResultChanged(browser, query, 0, params)
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }
        scope.launch {
            runCatching {
                val results = container.api.search(container.config.value, trimmed)
                searchCache[trimmed.lowercase()] = results
                results.tracks.forEach { searchTrackCache[it.id] = it }
                results.tracks.size + results.albums.size + results.artists.size
            }.onSuccess { total ->
                session.notifySearchResultChanged(browser, query, total, params)
                future.set(LibraryResult.ofVoid(params))
            }.onFailure {
                future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_IO))
            }
        }
        return future
    }

    override fun onGetSearchResult(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
        }
        scope.launch {
            runCatching {
                val cached = searchCache[trimmed.lowercase()]
                    ?: container.api.search(container.config.value, trimmed).also { res ->
                        searchCache[trimmed.lowercase()] = res
                        res.tracks.forEach { searchTrackCache[it.id] = it }
                    }
                val combined = buildList {
                    cached.tracks.forEach { track ->
                        add(
                            MediaItem.Builder()
                                .setMediaId(SarauAutoIds.encode(AutoNode.PlaySearchTrack(track.id)))
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(track.title)
                                        .setArtist(track.artist)
                                        .setAlbumTitle(track.album)
                                        .setArtworkUri(SarauArtworkProvider.uriFor(track.coverArtId, 400))
                                        .setIsBrowsable(false)
                                        .setIsPlayable(true)
                                        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                                        .build(),
                                )
                                .build(),
                        )
                    }
                    cached.albums.forEach { add(albumItem(it)) }
                    cached.artists.forEach { add(artistItem(it)) }
                }
                SarauAutoIds.paginate(combined, page, pageSize)
            }.onSuccess { slice ->
                future.set(LibraryResult.ofItemList(ImmutableList.copyOf(slice), params))
            }.onFailure {
                future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_IO))
            }
        }
        return future
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        val target = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
        if (target == null) {
            future.setException(IllegalArgumentException("No media item supplied"))
            return future
        }

        scope.launch {
            runCatching {
                resolveAndStart(target)
            }.onSuccess { resolved ->
                future.set(resolved)
            }.onFailure { err ->
                future.setException(err)
            }
        }
        return future
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        val future = SettableFuture.create<MutableList<MediaItem>>()
        val target = mediaItems.firstOrNull()
        if (target == null) {
            return Futures.immediateFuture(mutableListOf())
        }
        scope.launch {
            runCatching {
                resolveAndStart(target).mediaItems.toMutableList()
            }.onSuccess { resolved ->
                future.set(resolved)
            }.onFailure { err ->
                future.setException(err)
            }
        }
        return future
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch {
            runCatching {
                val cfg = container.config.value
                val snap = container.snapshot.value
                val curr = container.currentTrack(snap)
                if (snap != null && curr != null) {
                    val idx = (snap.currentIndex ?: 0).coerceIn(0, snap.queue.lastIndex)
                    val pos = snap.positionMs.coerceAtLeast(0L)
                    container.playTracksOnThisDevice(
                        tracks = snap.queue,
                        startIndex = idx,
                        preloadedInPlayer = true,
                    )
                    MediaSession.MediaItemsWithStartPosition(
                        listOf(container.buildTrackMediaItem(curr, cfg)),
                        0,
                        pos,
                    )
                } else {
                    val home = container.api.getHome(cfg)
                    val recentAlbum = home.recent.firstOrNull() ?: home.newest.firstOrNull()
                        ?: throw IllegalStateException("Empty library")
                    val detail = getAlbumDetailCached(recentAlbum.id)
                    val first = detail.tracks.firstOrNull()
                        ?: throw IllegalStateException("Album has no tracks")
                    container.playTracksOnThisDevice(
                        tracks = detail.tracks,
                        startIndex = 0,
                        disableShuffle = true,
                        preloadedInPlayer = true,
                    )
                    MediaSession.MediaItemsWithStartPosition(
                        listOf(container.buildTrackMediaItem(first, cfg)),
                        0,
                        0L,
                    )
                }
            }.onSuccess { resolved ->
                future.set(resolved)
            }.onFailure { err ->
                future.setException(err)
            }
        }
        return future
    }

    private suspend fun resolveAndStart(item: MediaItem): MediaSession.MediaItemsWithStartPosition {
        val cfg = container.config.value
        val voiceQuery = item.requestMetadata.searchQuery?.trim()?.takeIf { it.isNotEmpty() }
        if (voiceQuery != null) {
            val res = container.api.search(cfg, voiceQuery)
            val (tracks, disableShuffle) = when {
                res.tracks.isNotEmpty() -> res.tracks to false
                res.albums.isNotEmpty() -> getAlbumDetailCached(res.albums.first().id).tracks to true
                res.artists.isNotEmpty() ->
                    container.api.getMix(cfg, kind = "artist", id = res.artists.first().id, size = 40).tracks to true
                else ->
                    container.api.getMix(cfg, kind = "random", size = 40).tracks to false
            }
            if (tracks.isEmpty()) throw IllegalStateException("No tracks found for query")
            container.playTracksOnThisDevice(
                tracks = tracks,
                startIndex = 0,
                disableShuffle = disableShuffle,
                preloadedInPlayer = true,
            )
            return MediaSession.MediaItemsWithStartPosition(
                listOf(container.buildTrackMediaItem(tracks.first(), cfg)),
                0,
                0L,
            )
        }

        val node = SarauAutoIds.parse(item.mediaId)
        val (tracks, startIdx, disableShuffle) = when (node) {
            is AutoNode.PlayAlbumTrack -> {
                val detail = getAlbumDetailCached(node.albumId)
                Triple(detail.tracks, node.trackIndex.coerceIn(0, detail.tracks.lastIndex.coerceAtLeast(0)), true)
            }
            is AutoNode.PlayMix -> {
                val mix = container.api.getMix(
                    config = cfg,
                    kind = node.kind,
                    mode = node.mode,
                    id = if (node.kind == "artist") node.arg else null,
                    genre = if (node.kind == "genre") node.arg else null,
                    size = 40,
                )
                val ordered = node.kind == "albums" ||
                    node.kind == "artist" ||
                    (node.kind == "genre" && node.mode == "albums")
                Triple(mix.tracks, 0, ordered)
            }
            is AutoNode.PlaySearchTrack -> {
                val found = searchTrackCache[node.trackId]
                    ?: container.snapshot.value?.queue?.firstOrNull { it.id == node.trackId }
                    ?: throw IllegalStateException("Track not found in cache")
                val detail = found.albumId?.let { runCatching { getAlbumDetailCached(it) }.getOrNull() }
                if (detail != null && detail.tracks.isNotEmpty()) {
                    val idx = detail.tracks.indexOfFirst { it.id == found.id }.coerceAtLeast(0)
                    Triple(detail.tracks, idx, true)
                } else {
                    Triple(listOf(found), 0, false)
                }
            }
            is AutoNode.Album -> {
                val detail = getAlbumDetailCached(node.id)
                Triple(detail.tracks, 0, true)
            }
            else -> {
                val snap = container.snapshot.value
                val qTrack = snap?.queue?.firstOrNull { it.id == item.mediaId }
                if (snap != null && qTrack != null) {
                    val idx = snap.queue.indexOfFirst { it.id == item.mediaId }.coerceAtLeast(0)
                    Triple(snap.queue, idx, false)
                } else {
                    val mix = container.api.getMix(cfg, kind = "random", size = 40)
                    Triple(mix.tracks, 0, false)
                }
            }
        }

        if (tracks.isEmpty()) throw IllegalStateException("Empty track list")
        val target = tracks[startIdx]
        container.playTracksOnThisDevice(
            tracks = tracks,
            startIndex = startIdx,
            disableShuffle = disableShuffle,
            preloadedInPlayer = true,
        )
        return MediaSession.MediaItemsWithStartPosition(
            listOf(container.buildTrackMediaItem(target, cfg)),
            0,
            0L,
        )
    }

    private suspend fun getAlbumsCached(): List<Album> {
        val now = System.currentTimeMillis()
        albumsCache?.let { (ts, list) ->
            if (now - ts < CACHE_TTL_MS && list.isNotEmpty()) return list
        }
        return container.api.getAlbums(container.config.value, kind = "by_year_desc", size = 200)
            .also { albumsCache = now to it }
    }

    private suspend fun getArtistsCached(): List<Artist> {
        val now = System.currentTimeMillis()
        artistsCache?.let { (ts, list) ->
            if (now - ts < CACHE_TTL_MS && list.isNotEmpty()) return list
        }
        return container.api.getArtists(container.config.value)
            .also { artistsCache = now to it }
    }

    private suspend fun getGenresCached(): List<Genre> {
        val now = System.currentTimeMillis()
        genresCache?.let { (ts, list) ->
            if (now - ts < CACHE_TTL_MS && list.isNotEmpty()) return list
        }
        return container.api.getGenres(container.config.value)
            .also { genresCache = now to it }
    }

    private suspend fun getAlbumDetailCached(albumId: String): AlbumDetail {
        val now = System.currentTimeMillis()
        albumDetailCache[albumId]?.let { (ts, detail) ->
            if (now - ts < CACHE_TTL_MS) return detail
        }
        return container.api.getAlbumDetail(container.config.value, albumId)
            .also { albumDetailCache[albumId] = now to it }
    }

    private fun browsableTab(
        node: AutoNode,
        title: String,
        @DrawableRes iconRes: Int,
        childStyle: Int,
    ): MediaItem {
        val extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, childStyle)
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
        }
        return MediaItem.Builder()
            .setMediaId(SarauAutoIds.encode(node))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtworkUri(SarauArtworkProvider.drawableUri(context.packageName, iconRes))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    private fun albumItem(album: Album, groupTitle: String? = null): MediaItem {
        val extras = Bundle().apply {
            if (!groupTitle.isNullOrBlank()) {
                putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
            }
        }
        val subtitle = if (album.year != null && album.year > 0) {
            "${album.artist} · ${album.year}"
        } else {
            album.artist
        }
        return MediaItem.Builder()
            .setMediaId(SarauAutoIds.encode(AutoNode.Album(album.id)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(album.name)
                    .setSubtitle(subtitle)
                    .setArtist(album.artist)
                    .setArtworkUri(SarauArtworkProvider.uriFor(album.coverArtId, 400))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    private fun artistItem(artist: Artist): MediaItem {
        val subtitle = if (artist.albumCount > 0) "${artist.albumCount} álbuns" else null
        return MediaItem.Builder()
            .setMediaId(SarauAutoIds.encode(AutoNode.Artist(artist.id)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(artist.name)
                    .setSubtitle(subtitle)
                    .setArtworkUri(
                        SarauArtworkProvider.uriFor(artist.coverArtId, 400)
                            ?: SarauArtworkProvider.drawableUri(context.packageName, R.drawable.ic_auto_artists),
                    )
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_ARTIST)
                    .build(),
            )
            .build()
    }

    private fun genreItem(genre: Genre): MediaItem {
        val subtitle = if (genre.albumCount > 0) "${genre.albumCount} álbuns" else "${genre.songCount} faixas"
        return MediaItem.Builder()
            .setMediaId(SarauAutoIds.encode(AutoNode.Genre(genre.name)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(genre.name)
                    .setSubtitle(subtitle)
                    .setArtworkUri(SarauArtworkProvider.drawableUri(context.packageName, R.drawable.ic_auto_genres))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_GENRE)
                    .build(),
            )
            .build()
    }

    private fun playableAlbumTrackItem(
        albumId: String,
        trackIndex: Int,
        track: Track,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(SarauAutoIds.encode(AutoNode.PlayAlbumTrack(albumId, trackIndex)))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setTrackNumber(track.trackNumber)
                .setArtworkUri(SarauArtworkProvider.uriFor(track.coverArtId, 400))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()

    private fun playableMixItem(
        node: AutoNode.PlayMix,
        title: String,
        subtitle: String,
        groupTitle: String? = null,
    ): MediaItem {
        val extras = Bundle().apply {
            if (!groupTitle.isNullOrBlank()) {
                putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
            }
        }
        return MediaItem.Builder()
            .setMediaId(SarauAutoIds.encode(node))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(SarauArtworkProvider.drawableUri(context.packageName, R.drawable.ic_auto_mix))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }
}
