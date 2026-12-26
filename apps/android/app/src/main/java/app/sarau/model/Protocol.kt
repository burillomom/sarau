package app.sarau.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

const val PROTOCOL_VERSION = 1

@Serializable
enum class DeviceKind {
    @SerialName("desktop") DESKTOP,
    @SerialName("web") WEB,
    @SerialName("android") ANDROID,
    @SerialName("fire_tv") FIRE_TV,
    @SerialName("alexa") ALEXA,
    @SerialName("daemon") DAEMON,
}

@Serializable
data class DeviceCapabilities(
    @SerialName("can_play_audio") val canPlayAudio: Boolean = true,
    @SerialName("can_control_volume") val canControlVolume: Boolean = true,
)

@Serializable
data class DeviceInfo(
    val id: String,
    val name: String,
    val kind: DeviceKind,
    val capabilities: DeviceCapabilities = DeviceCapabilities(),
    @SerialName("connected_at_ms") val connectedAtMs: Long = 0,
    @SerialName("last_seen_ms") val lastSeenMs: Long = 0,
)

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    @SerialName("artist_id") val artistId: String? = null,
    val album: String,
    @SerialName("album_id") val albumId: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("track_number") val trackNumber: Int? = null,
    @SerialName("disc_number") val discNumber: Int? = null,
    val year: Int? = null,
    @SerialName("cover_art_id") val coverArtId: String? = null,
    @SerialName("content_type") val contentType: String? = null,
    val suffix: String? = null,
    @SerialName("bit_rate") val bitRate: Int? = null,
    @SerialName("bit_depth") val bitDepth: Int? = null,
    @SerialName("sampling_rate") val samplingRate: Int? = null,
    val genre: String? = null,
    val genres: List<String> = emptyList(),
    val starred: Boolean = false,
)

@Serializable
data class Album(
    val id: String,
    val name: String,
    val artist: String,
    @SerialName("artist_id") val artistId: String? = null,
    val year: Int? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("song_count") val songCount: Int = 0,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("cover_art_id") val coverArtId: String? = null,
    val genre: String? = null,
    val genres: List<String> = emptyList(),
    @SerialName("audio_format") val audioFormat: String? = null,
    @SerialName("musicbrainz_id") val musicbrainzId: String? = null,
    val starred: Boolean = false,
)

@Serializable
data class AlbumDetail(
    val album: Album,
    val tracks: List<Track> = emptyList(),
)

@Serializable
data class PortableAlbumBadge(
    @SerialName("profile_id") val profileId: String,
    val name: String,
    @SerialName("short_label") val shortLabel: String,
    val preset: String = "generic_dap",
    val synced: Boolean = false,
)

@Serializable
data class PortableAlbumDevicesResponse(
    val albums: Map<String, List<PortableAlbumBadge>> = emptyMap(),
)

@Serializable
data class Artist(
    val id: String,
    val name: String,
    @SerialName("album_count") val albumCount: Int = 0,
    @SerialName("cover_art_id") val coverArtId: String? = null,
    val starred: Boolean = false,
)

@Serializable
data class ArtistDetail(
    val artist: Artist,
    val albums: List<Album> = emptyList(),
    @SerialName("top_tracks") val topTracks: List<Track> = emptyList(),
    val biography: String? = null,
    @SerialName("musicbrainz_id") val musicbrainzId: String? = null,
    @SerialName("similar_artists") val similarArtists: List<Artist> = emptyList(),
)

@Serializable
data class MissingAlbum(
    val mbid: String,
    val title: String,
    val year: Int? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("cover_url") val coverUrl: String,
)

@Serializable
data class ArtistDiscographyCheck(
    @SerialName("musicbrainz_id") val musicbrainzId: String? = null,
    val biography: String? = null,
    @SerialName("total_studio_albums") val totalStudioAlbums: Int = 0,
    @SerialName("owned_studio_albums") val ownedStudioAlbums: Int = 0,
    @SerialName("missing_albums") val missingAlbums: List<MissingAlbum> = emptyList(),
)

@Serializable
data class ExternalAlbum(
    val mbid: String,
    val title: String,
    val artist: String,
    val year: Int? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("cover_url") val coverUrl: String,
    @SerialName("release_type") val releaseType: String? = null,
)

@Serializable
data class DownloadJob(
    val id: String,
    val artist: String,
    val album: String,
    val year: Int? = null,
    val mbid: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val status: String = "searching",
    @SerialName("status_detail") val statusDetail: String = "",
    @SerialName("quality_label") val qualityLabel: String? = null,
    @SerialName("current_peer") val currentPeer: String? = null,
    val attempt: Int = 0,
    @SerialName("total_candidates") val totalCandidates: Int = 0,
    @SerialName("completed_tracks") val completedTracks: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    val percent: Int = 0,
    @SerialName("navidrome_album_id") val navidromeAlbumId: String? = null,
    val error: String? = null,
    @SerialName("created_at_ms") val createdAtMs: Long = 0,
    @SerialName("updated_at_ms") val updatedAtMs: Long = 0,
) {
    val isActive: Boolean
        get() = status == "searching" || status == "downloading" || status == "processing"
}

@Serializable
data class DownloadsState(
    val enabled: Boolean = false,
    @SerialName("active_count") val activeCount: Int = 0,
    val jobs: List<DownloadJob> = emptyList(),
)

@Serializable
data class RequestDownloadBody(
    val artist: String,
    val album: String,
    val year: Int? = null,
    val mbid: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
)

@Serializable
data class Genre(
    val name: String,
    @SerialName("album_count") val albumCount: Int = 0,
    @SerialName("song_count") val songCount: Int = 0,
)

@Serializable
data class GenreTreeNode(
    val name: String,
    val parent: String? = null,
    val depth: Int = 0,
    @SerialName("album_count") val albumCount: Int = 0,
    @SerialName("song_count") val songCount: Int = 0,
    val children: List<GenreTreeNode> = emptyList(),
)

@Serializable
data class GenreFlatItem(
    val name: String,
    val parent: String? = null,
    val ancestors: List<String> = emptyList(),
    val depth: Int = 0,
    @SerialName("album_count") val albumCount: Int = 0,
    @SerialName("song_count") val songCount: Int = 0,
    @SerialName("child_count") val childCount: Int = 0,
)

@Serializable
data class GenreHierarchyResponse(
    @SerialName("tag_editing_enabled") val tagEditingEnabled: Boolean = false,
    val roots: List<GenreTreeNode> = emptyList(),
    val flat: List<GenreFlatItem> = emptyList(),
    @SerialName("parent_map") val parentMap: Map<String, String> = emptyMap(),
)

@Serializable
data class EditGenresRequest(
    val genres: List<String>,
    @SerialName("expand_ancestors") val expandAncestors: Boolean = true,
    val mode: String? = null,
)

@Serializable
data class SetGenreParentRequest(
    val genre: String,
    val parent: String? = null,
    @SerialName("propagate_to_files") val propagateToFiles: Boolean = false,
)

@Serializable
data class RenameGenreRequest(
    val from: String,
    val to: String,
    @SerialName("expand_ancestors") val expandAncestors: Boolean = true,
)

@Serializable
data class RemoveGenreRequest(
    val genre: String,
    @SerialName("remove_from_files") val removeFromFiles: Boolean = false,
)

@Serializable
data class GenreWriteResult(
    @SerialName("updated_files") val updatedFiles: Int = 0,
    @SerialName("updated_albums") val updatedAlbums: Int = 0,
    @SerialName("failed_files") val failedFiles: Int = 0,
    @SerialName("applied_genres") val appliedGenres: List<String> = emptyList(),
    @SerialName("leaf_genres") val leafGenres: List<String> = emptyList(),
    @SerialName("scan_triggered") val scanTriggered: Boolean = false,
    @SerialName("scan_completed") val scanCompleted: Boolean = false,
)

@Serializable
data class GenreMutationResponse(
    val tree: GenreHierarchyResponse,
    val result: GenreWriteResult? = null,
)

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    @SerialName("song_count") val songCount: Int = 0,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("cover_art_id") val coverArtId: String? = null,
    val comment: String? = null,
)

@Serializable
data class PlaylistDetail(
    val playlist: Playlist,
    val tracks: List<Track> = emptyList(),
)

@Serializable
data class HomeShelf(
    val recent: List<Album> = emptyList(),
    val newest: List<Album> = emptyList(),
    val frequent: List<Album> = emptyList(),
    val random: List<Album> = emptyList(),
    @SerialName("top_artists") val topArtists: List<Artist> = emptyList(),
    @SerialName("top_genres") val topGenres: List<Genre> = emptyList(),
)

@Serializable
data class MixPlaylist(
    val title: String,
    val subtitle: String? = null,
    val tracks: List<Track> = emptyList(),
)

@Serializable
data class WeatherLocation(
    val name: String,
    val region: String? = null,
    val country: String? = null,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class CurrentWeather(
    @SerialName("temperature_c") val temperatureC: Double,
    @SerialName("apparent_c") val apparentC: Double = 0.0,
    @SerialName("weather_code") val weatherCode: Int = 0,
    val condition: String = "cloudy",
    @SerialName("is_day") val isDay: Boolean = true,
    @SerialName("wind_kmh") val windKmh: Double = 0.0,
    @SerialName("updated_at_ms") val updatedAtMs: Long = 0,
)

@Serializable
data class WeatherCurrentResponse(
    val configured: Boolean = false,
    val location: WeatherLocation? = null,
    val current: CurrentWeather? = null,
)

@Serializable
data class WeatherConfigResponse(
    val location: WeatherLocation? = null,
)

@Serializable
data class SearchResults(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val tracks: List<Track> = emptyList(),
)

@Serializable
data class StarredItems(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val tracks: List<Track> = emptyList(),
)

@Serializable
data class LyricsLine(
    @SerialName("start_ms") val startMs: Long? = null,
    val text: String,
)

@Serializable
data class AlbumCredit(
    val role: String = "",
    val name: String = "",
)

@Serializable
data class AlbumLinerNotes(
    @SerialName("album_id") val albumId: String = "",
    val notes: String? = null,
    @SerialName("notes_source") val notesSource: String? = null,
    val label: String? = null,
    @SerialName("catalog_number") val catalogNumber: String? = null,
    val country: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("musicbrainz_id") val musicbrainzId: String? = null,
    val credits: List<AlbumCredit> = emptyList(),
)

@Serializable
data class Lyrics(
    val synced: Boolean = false,
    val lines: List<LyricsLine> = emptyList(),
    val source: String? = null,
)

@Serializable
data class LyricsSearchHit(
    @SerialName("track_id") val trackId: String,
    val title: String,
    val artist: String,
    @SerialName("artist_id") val artistId: String? = null,
    val album: String,
    @SerialName("album_id") val albumId: String? = null,
    @SerialName("cover_art_id") val coverArtId: String? = null,
    @SerialName("matched_line") val matchedLine: String,
    @SerialName("prev_line") val prevLine: String? = null,
    @SerialName("next_line") val nextLine: String? = null,
    val synced: Boolean = false,
)

@Serializable
data class LyricsSearchResponse(
    val query: String = "",
    @SerialName("indexed_count") val indexedCount: Long = 0,
    val hits: List<LyricsSearchHit> = emptyList(),
)

@Serializable
data class LyricsIndexStatus(
    val running: Boolean = false,
    @SerialName("indexed_count") val indexedCount: Long = 0,
    @SerialName("checked_count") val checkedCount: Long = 0,
    @SerialName("total_albums") val totalAlbums: Long = 0,
    @SerialName("processed_albums") val processedAlbums: Long = 0,
    @SerialName("last_error") val lastError: String? = null,
)

@Serializable
data class StatMonthsResponse(
    val months: List<String> = emptyList(),
)

@Serializable
enum class RepeatMode {
    @SerialName("off") OFF,
    @SerialName("all") ALL,
    @SerialName("one") ONE,
}

@Serializable
enum class PlaybackStatus {
    @SerialName("stopped") STOPPED,
    @SerialName("playing") PLAYING,
    @SerialName("paused") PAUSED,
}

@Serializable
enum class SleepTimerMode {
    @SerialName("after_ms") AFTER_MS,
    @SerialName("end_of_album") END_OF_ALBUM,
}

@Serializable
data class SleepTimer(
    val mode: SleepTimerMode,
    @SerialName("ends_at_ms") val endsAtMs: Long? = null,
    @SerialName("target_album_id") val targetAlbumId: String? = null,
)

@Serializable
data class SessionSnapshot(
    val revision: Long = 0,
    val status: PlaybackStatus = PlaybackStatus.STOPPED,
    @SerialName("active_device_id") val activeDeviceId: String? = null,
    val devices: List<DeviceInfo> = emptyList(),
    val queue: List<Track> = emptyList(),
    @SerialName("current_index") val currentIndex: Int? = null,
    @SerialName("position_ms") val positionMs: Long = 0,
    @SerialName("updated_at_ms") val updatedAtMs: Long = 0,
    val volume: Int = 80,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    @SerialName("radio_enabled") val radioEnabled: Boolean = false,
    @SerialName("sleep_timer") val sleepTimer: SleepTimer? = null,
)

@Serializable
data class StatAlbum(
    @SerialName("album_id") val albumId: String? = null,
    val album: String = "",
    val artist: String = "",
    @SerialName("artist_id") val artistId: String? = null,
    @SerialName("cover_art_id") val coverArtId: String? = null,
    val plays: Long = 0,
    @SerialName("listened_ms") val listenedMs: Long = 0,
)

@Serializable
data class StatArtist(
    @SerialName("artist_id") val artistId: String? = null,
    val artist: String = "",
    @SerialName("cover_art_id") val coverArtId: String? = null,
    val plays: Long = 0,
    @SerialName("listened_ms") val listenedMs: Long = 0,
)

@Serializable
data class StatGenre(
    val genre: String = "",
    val plays: Long = 0,
    @SerialName("listened_ms") val listenedMs: Long = 0,
)

@Serializable
data class HourBucket(
    val hour: Int = 0,
    val plays: Long = 0,
)

@Serializable
data class StatDevice(
    @SerialName("device_id") val deviceId: String = "",
    @SerialName("device_name") val deviceName: String = "",
    @SerialName("device_kind") val deviceKind: String = "",
    val plays: Long = 0,
    @SerialName("listened_ms") val listenedMs: Long = 0,
)

@Serializable
data class ListeningStats(
    val range: String = "30d",
    @SerialName("total_plays") val totalPlays: Long = 0,
    @SerialName("total_listened_ms") val totalListenedMs: Long = 0,
    @SerialName("unique_tracks") val uniqueTracks: Long = 0,
    @SerialName("unique_albums") val uniqueAlbums: Long = 0,
    @SerialName("unique_artists") val uniqueArtists: Long = 0,
    @SerialName("peak_hour") val peakHour: Int? = null,
    @SerialName("top_albums") val topAlbums: List<StatAlbum> = emptyList(),
    @SerialName("top_artists") val topArtists: List<StatArtist> = emptyList(),
    @SerialName("top_genres") val topGenres: List<StatGenre> = emptyList(),
    @SerialName("by_hour") val byHour: List<HourBucket> = emptyList(),
    @SerialName("by_device") val byDevice: List<StatDevice> = emptyList(),
)

@Serializable
data class PartyAddition(
    @SerialName("guest_name") val guestName: String = "",
    @SerialName("track_id") val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    @SerialName("cover_art_id") val coverArtId: String? = null,
    @SerialName("added_at_ms") val addedAtMs: Long = 0,
)

@Serializable
data class PartyStatus(
    val active: Boolean = false,
    val code: String? = null,
    @SerialName("guest_path") val guestPath: String? = null,
    @SerialName("started_at_ms") val startedAtMs: Long? = null,
    @SerialName("added_count") val addedCount: Long = 0,
    @SerialName("recent_additions") val recentAdditions: List<PartyAddition> = emptyList(),
)

@Serializable
data class QrMatrix(
    val size: Int = 0,
    val rows: List<String> = emptyList(),
)

@Serializable
data class ListenBrainzStatus(
    val configured: Boolean = false,
    val enabled: Boolean = false,
    @SerialName("api_url") val apiUrl: String = "https://api.listenbrainz.org",
    val username: String? = null,
)

@Serializable
data class AlexaAuthStartResponse(
    @SerialName("session_id") val sessionId: String,
    @SerialName("login_path") val loginPath: String,
)

@Serializable
data class AlexaEchoInfo(
    val serial: String,
    val name: String,
)

@Serializable
data class AlexaRemoteStatusResponse(
    @SerialName("alexa_enabled") val alexaEnabled: Boolean = false,
    @SerialName("remote_connected") val remoteConnected: Boolean = false,
    val domain: String? = null,
    val echoes: List<AlexaEchoInfo> = emptyList(),
)

@Serializable
data class HealthResponse(
    val status: String,
    val version: String,
    @SerialName("protocol_version") val protocolVersion: Int = PROTOCOL_VERSION,
    @SerialName("navidrome_connected") val navidromeConnected: Boolean = false,
    @SerialName("online_devices") val onlineDevices: Int = 0,
    @SerialName("auth_required") val authRequired: Boolean = false,
    @SerialName("alexa_enabled") val alexaEnabled: Boolean = false,
    @SerialName("slskd_enabled") val slskdEnabled: Boolean = false,
    @SerialName("tag_editing_enabled") val tagEditingEnabled: Boolean = false,
)

@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("action")
@Serializable
sealed class ClientCommand {
    @Serializable @SerialName("play") data object Play : ClientCommand()
    @Serializable @SerialName("pause") data object Pause : ClientCommand()
    @Serializable @SerialName("toggle_play_pause") data object TogglePlayPause : ClientCommand()
    @Serializable @SerialName("seek") data class Seek(@SerialName("position_ms") val positionMs: Long) : ClientCommand()
    @Serializable @SerialName("next") data class Next(@SerialName("auto_advance") val autoAdvance: Boolean = false) : ClientCommand()
    @Serializable @SerialName("previous") data object Previous : ClientCommand()
    @Serializable @SerialName("set_volume") data class SetVolume(val volume: Int) : ClientCommand()
    @Serializable @SerialName("set_repeat") data class SetRepeat(val repeat: RepeatMode) : ClientCommand()
    @Serializable @SerialName("set_shuffle") data class SetShuffle(val enabled: Boolean) : ClientCommand()
    @Serializable @SerialName("handoff") data class Handoff(
        @SerialName("target_device_id") val targetDeviceId: String,
        @SerialName("start_playing") val startPlaying: Boolean? = null,
    ) : ClientCommand()
    @Serializable @SerialName("set_queue_and_play") data class SetQueueAndPlay(
        val tracks: List<Track>,
        @SerialName("start_index") val startIndex: Int,
        @SerialName("target_device_id") val targetDeviceId: String? = null,
    ) : ClientCommand()
    @Serializable @SerialName("add_to_queue") data class AddToQueue(val tracks: List<Track>) : ClientCommand()
    @Serializable @SerialName("play_next") data class PlayNext(val tracks: List<Track>) : ClientCommand()
    @Serializable @SerialName("remove_from_queue") data class RemoveFromQueue(val index: Int) : ClientCommand()
    @Serializable @SerialName("move_queue_item") data class MoveQueueItem(val from: Int, val to: Int) : ClientCommand()
    @Serializable @SerialName("jump_to_index") data class JumpToIndex(val index: Int) : ClientCommand()
    @Serializable @SerialName("clear_queue") data object ClearQueue : ClientCommand()
    @Serializable @SerialName("set_radio") data class SetRadio(val enabled: Boolean) : ClientCommand()
    @Serializable @SerialName("set_sleep_timer") data class SetSleepTimer(val timer: SleepTimer?) : ClientCommand()
}

@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("type")
@Serializable
sealed class ClientMessage {
    @Serializable @SerialName("hello")
    data class Hello(
        @SerialName("protocol_version") val protocolVersion: Int = PROTOCOL_VERSION,
        @SerialName("device_id") val deviceId: String,
        val name: String,
        val kind: DeviceKind,
        val capabilities: DeviceCapabilities = DeviceCapabilities(),
    ) : ClientMessage()

    @Serializable @SerialName("command")
    data class Command(val command: ClientCommand) : ClientMessage()

    @Serializable @SerialName("progress")
    data class Progress(
        @SerialName("track_id") val trackId: String,
        @SerialName("position_ms") val positionMs: Long,
    ) : ClientMessage()

    @Serializable @SerialName("ping")
    data class Ping(@SerialName("ts_ms") val tsMs: Long) : ClientMessage()
}

@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("action")
@Serializable
sealed class DeviceDirective {
    @Serializable @SerialName("activate")
    data class Activate(
        val track: Track,
        @SerialName("position_ms") val positionMs: Long,
        val playing: Boolean,
        val volume: Int,
    ) : DeviceDirective()

    @Serializable @SerialName("deactivate")
    data object Deactivate : DeviceDirective()

    @Serializable @SerialName("play")
    data class Play(@SerialName("position_ms") val positionMs: Long) : DeviceDirective()

    @Serializable @SerialName("pause")
    data class Pause(@SerialName("position_ms") val positionMs: Long) : DeviceDirective()

    @Serializable @SerialName("seek")
    data class Seek(@SerialName("position_ms") val positionMs: Long) : DeviceDirective()

    @Serializable @SerialName("set_volume")
    data class SetVolume(val volume: Int) : DeviceDirective()
}

@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("type")
@Serializable
sealed class ServerMessage {
    @Serializable @SerialName("welcome")
    data class Welcome(
        @SerialName("protocol_version") val protocolVersion: Int,
        @SerialName("device_id") val deviceId: String,
        val snapshot: SessionSnapshot,
    ) : ServerMessage()

    @Serializable @SerialName("state")
    data class State(val snapshot: SessionSnapshot) : ServerMessage()

    @Serializable @SerialName("directive")
    data class Directive(val directive: DeviceDirective) : ServerMessage()

    @Serializable @SerialName("error")
    data class Error(val code: String, val message: String) : ServerMessage()

    @Serializable @SerialName("pong")
    data class Pong(
        @SerialName("ts_ms") val tsMs: Long,
        @SerialName("server_ts_ms") val serverTsMs: Long,
    ) : ServerMessage()
}
