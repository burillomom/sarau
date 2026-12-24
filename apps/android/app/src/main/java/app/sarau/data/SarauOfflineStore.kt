package app.sarau.data

import android.content.Context
import app.sarau.model.Album
import app.sarau.model.AlbumDetail
import app.sarau.model.Artist
import app.sarau.model.ArtistDetail
import app.sarau.model.SearchResults
import app.sarau.model.SessionSnapshot
import app.sarau.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class OfflineTrackEntry(
    val track: Track,
    val fileName: String,
    val sizeBytes: Long,
    val pinned: Boolean,
    val lastAccessMs: Long,
)

@Serializable
data class OfflineAlbumEntry(
    val album: Album,
    val trackIds: List<String>,
    val downloadedAtMs: Long,
)

@Serializable
data class OfflineIndex(
    val tracks: Map<String, OfflineTrackEntry> = emptyMap(),
    val albums: Map<String, OfflineAlbumEntry> = emptyMap(),
)

/**
 * Lossless offline download & queue auto-cache manager.
 * Zero transcoding: stores exact original audio bytes served by the Hub.
 */
class SarauOfflineStore(
    context: Context,
    private val api: SarauApi,
) {
    private val appContext = context.applicationContext
    private val rootDir = File(appContext.filesDir, "offline_media").apply { mkdirs() }
    private val coversDir = File(rootDir, "covers").apply { mkdirs() }
    private val indexFile = File(rootDir, "offline_index.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val lock = Any()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val _index = MutableStateFlow(loadIndex())
    val index: StateFlow<OfflineIndex> = _index

    private val _downloadingAlbums = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadingAlbums: StateFlow<Map<String, Float>> = _downloadingAlbums

    fun localFileFor(trackId: String): File? {
        val entry = _index.value.tracks[trackId] ?: return null
        val file = File(rootDir, entry.fileName)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun localCoverFile(coverId: String?): File? {
        val clean = coverId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val file = File(coversDir, "${sha256Short(clean)}.img")
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun isAlbumDownloaded(albumId: String): Boolean =
        _index.value.albums.containsKey(albumId)

    fun downloadedAlbums(): List<AlbumDetail> {
        val snap = _index.value
        return snap.albums.values
            .sortedByDescending { it.downloadedAtMs }
            .map { albEntry ->
                val tracks = albEntry.trackIds.mapNotNull { id -> snap.tracks[id]?.track }
                AlbumDetail(album = albEntry.album, tracks = tracks)
            }
            .filter { it.tracks.isNotEmpty() }
    }

    fun offlineAlbums(): List<Album> = downloadedAlbums().map { it.album }

    fun offlineArtists(): List<Artist> {
        return downloadedAlbums()
            .groupBy { it.album.artistId?.takeIf { id -> id.isNotBlank() } ?: it.album.artist }
            .map { (key, group) ->
                val first = group.first().album
                Artist(
                    id = key,
                    name = first.artist,
                    albumCount = group.size,
                    coverArtId = first.coverArtId,
                    starred = false,
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun offlineArtistDetail(artistIdOrName: String): ArtistDetail? {
        val matches = downloadedAlbums().filter {
            it.album.artistId == artistIdOrName || it.album.artist.equals(artistIdOrName, ignoreCase = true)
        }
        if (matches.isEmpty()) return null
        val first = matches.first().album
        val artist = Artist(
            id = first.artistId?.takeIf { it.isNotBlank() } ?: first.artist,
            name = first.artist,
            albumCount = matches.size,
            coverArtId = first.coverArtId,
            starred = false,
        )
        return ArtistDetail(
            artist = artist,
            albums = matches.map { it.album },
            topTracks = matches.flatMap { it.tracks }.take(10),
        )
    }

    fun searchOffline(query: String): SearchResults {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return SearchResults()
        val albums = offlineAlbums().filter {
            it.name.lowercase().contains(q) || it.artist.lowercase().contains(q)
        }
        val artists = offlineArtists().filter {
            it.name.lowercase().contains(q)
        }
        val tracks = _index.value.tracks.values
            .map { it.track }
            .filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
            .sortedBy { it.title.lowercase() }
        return SearchResults(artists = artists, albums = albums, tracks = tracks)
    }

    fun totalPinnedBytes(): Long =
        _index.value.tracks.values.filter { it.pinned }.sumOf { it.sizeBytes }

    fun totalAutoCacheBytes(): Long =
        _index.value.tracks.values.filter { !it.pinned }.sumOf { it.sizeBytes }

    fun totalBytes(): Long =
        _index.value.tracks.values.sumOf { it.sizeBytes }

    fun downloadAlbum(config: SarauConfig, detail: AlbumDetail) {
        val albumId = detail.album.id
        if (_downloadingAlbums.value.containsKey(albumId) || detail.tracks.isEmpty()) return

        ioScope.launch {
            _downloadingAlbums.value = _downloadingAlbums.value + (albumId to 0f)
            downloadCover(config, detail.album.coverArtId)
            var done = 0
            val total = detail.tracks.size.coerceAtLeast(1)
            val savedIds = mutableListOf<String>()

            for (track in detail.tracks) {
                val ok = downloadTrack(config, track, pinned = true)
                if (ok) savedIds.add(track.id)
                done += 1
                _downloadingAlbums.value = _downloadingAlbums.value + (albumId to (done.toFloat() / total))
            }

            if (savedIds.isNotEmpty()) {
                synchronized(lock) {
                    val curr = _index.value
                    val updatedAlbums = curr.albums + (
                        albumId to OfflineAlbumEntry(
                            album = detail.album,
                            trackIds = savedIds,
                            downloadedAtMs = System.currentTimeMillis(),
                        )
                    )
                    val next = curr.copy(albums = updatedAlbums)
                    saveIndexLocked(next)
                }
            }
            _downloadingAlbums.value = _downloadingAlbums.value - albumId
        }
    }

    fun removeAlbum(albumId: String) {
        ioScope.launch {
            synchronized(lock) {
                val curr = _index.value
                val alb = curr.albums[albumId] ?: return@launch
                val remainingAlbums = curr.albums - albumId
                val stillReferenced = remainingAlbums.values.flatMap { it.trackIds }.toSet()
                val mutableTracks = curr.tracks.toMutableMap()
                for (tid in alb.trackIds) {
                    if (tid !in stillReferenced) {
                        mutableTracks.remove(tid)?.let { File(rootDir, it.fileName).delete() }
                    }
                }
                saveIndexLocked(OfflineIndex(tracks = mutableTracks, albums = remainingAlbums))
            }
        }
    }

    fun clearAutoCache() {
        ioScope.launch {
            synchronized(lock) {
                val curr = _index.value
                val kept = mutableMapOf<String, OfflineTrackEntry>()
                for ((id, entry) in curr.tracks) {
                    if (entry.pinned) {
                        kept[id] = entry
                    } else {
                        File(rootDir, entry.fileName).delete()
                    }
                }
                saveIndexLocked(curr.copy(tracks = kept))
            }
        }
    }

    fun prefetchQueueAhead(config: SarauConfig, snapshot: SessionSnapshot) {
        if (!config.autoCacheEnabled) return
        val idx = snapshot.currentIndex ?: return
        val upcoming = snapshot.queue.drop(idx + 1).take(3)
        if (upcoming.isEmpty()) return

        ioScope.launch {
            for (track in upcoming) {
                if (localFileFor(track.id) != null) continue
                downloadTrack(config, track, pinned = false)
            }
            enforceCacheLimit(config.maxCacheGb)
        }
    }

    private suspend fun downloadTrack(config: SarauConfig, track: Track, pinned: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existing = _index.value.tracks[track.id]
                if (existing != null && File(rootDir, existing.fileName).exists()) {
                    if (pinned && !existing.pinned) {
                        val updated = _index.value.tracks + (
                            track.id to existing.copy(pinned = true, lastAccessMs = System.currentTimeMillis())
                        )
                        saveIndexLocked(_index.value.copy(tracks = updated))
                    }
                    return@withContext true
                }
            }

            if (!inFlight.add(track.id)) return@withContext false
            try {
                val ext = track.suffix?.takeIf { it.isNotBlank() && it.length <= 6 } ?: "audio"
                val fileName = "${sha256Short(track.id)}.$ext"
                val dest = File(rootDir, fileName)
                val tmp = File(rootDir, "$fileName.part")

                val reqBuilder = Request.Builder()
                    .url(api.streamUrl(config, track.id))
                    .get()
                if (config.authToken.isNotEmpty()) {
                    reqBuilder.header("Authorization", "Bearer ${config.authToken}")
                }

                downloadHttp.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext false
                    val body = resp.body ?: return@withContext false
                    tmp.outputStream().use { out ->
                        body.byteStream().copyTo(out)
                    }
                }

                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                downloadCover(config, track.coverArtId)

                synchronized(lock) {
                    val curr = _index.value
                    val entry = OfflineTrackEntry(
                        track = track,
                        fileName = fileName,
                        sizeBytes = dest.length(),
                        pinned = pinned || (curr.tracks[track.id]?.pinned == true),
                        lastAccessMs = System.currentTimeMillis(),
                    )
                    saveIndexLocked(curr.copy(tracks = curr.tracks + (track.id to entry)))
                }
                true
            } catch (_: Throwable) {
                false
            } finally {
                inFlight.remove(track.id)
            }
        }

    private suspend fun downloadCover(config: SarauConfig, coverId: String?) =
        withContext(Dispatchers.IO) {
            val clean = coverId?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext
            if (localCoverFile(clean) != null) return@withContext
            val bytes = api.fetchCoverBytes(config, clean, 800)?.takeIf { it.isNotEmpty() }
                ?: return@withContext
            val dest = File(coversDir, "${sha256Short(clean)}.img")
            val tmp = File(coversDir, "${sha256Short(clean)}.tmp")
            runCatching {
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
            }.onFailure {
                if (tmp.exists()) tmp.delete()
            }
        }

    private fun enforceCacheLimit(maxCacheGb: Int) {
        val maxBytes = maxCacheGb.toLong() * 1024L * 1024L * 1024L
        synchronized(lock) {
            val curr = _index.value
            val unpinned = curr.tracks.values.filter { !it.pinned }.sortedBy { it.lastAccessMs }
            var total = curr.tracks.values.sumOf { it.sizeBytes }
            if (total <= maxBytes) return

            val mutable = curr.tracks.toMutableMap()
            for (entry in unpinned) {
                if (total <= maxBytes) break
                File(rootDir, entry.fileName).delete()
                mutable.remove(entry.track.id)
                total -= entry.sizeBytes
            }
            saveIndexLocked(curr.copy(tracks = mutable))
        }
    }

    private fun loadIndex(): OfflineIndex {
        if (!indexFile.exists()) return OfflineIndex()
        return runCatching {
            json.decodeFromString<OfflineIndex>(indexFile.readText())
        }.getOrDefault(OfflineIndex())
    }

    private fun saveIndexLocked(next: OfflineIndex) {
        _index.value = next
        runCatching {
            val tmp = File(rootDir, "offline_index.json.tmp")
            tmp.writeText(json.encodeToString(next))
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
