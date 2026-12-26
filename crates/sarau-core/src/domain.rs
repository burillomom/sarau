use serde::{Deserialize, Serialize};

pub type DeviceId = String;
pub type TrackId = String;
pub type AlbumId = String;
pub type ArtistId = String;
pub type PlaylistId = String;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum DeviceKind {
    Desktop,
    Web,
    Android,
    FireTv,
    Alexa,
    Daemon,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub struct DeviceCapabilities {
    pub can_play_audio: bool,
    pub can_control_volume: bool,
}

impl Default for DeviceCapabilities {
    fn default() -> Self {
        Self {
            can_play_audio: true,
            can_control_volume: true,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct DeviceInfo {
    pub id: DeviceId,
    pub name: String,
    pub kind: DeviceKind,
    pub capabilities: DeviceCapabilities,
    pub connected_at_ms: u64,
    pub last_seen_ms: u64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Track {
    pub id: TrackId,
    pub title: String,
    pub artist: String,
    pub artist_id: Option<ArtistId>,
    pub album: String,
    pub album_id: Option<AlbumId>,
    pub duration_ms: u64,
    pub track_number: Option<u32>,
    pub disc_number: Option<u32>,
    pub year: Option<u32>,
    pub cover_art_id: Option<String>,
    pub content_type: Option<String>,
    pub suffix: Option<String>,
    pub bit_rate: Option<u32>,
    #[serde(default)]
    pub bit_depth: Option<u32>,
    #[serde(default)]
    pub sampling_rate: Option<u32>,
    #[serde(default)]
    pub genre: Option<String>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub genres: Vec<String>,
    pub starred: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Album {
    pub id: AlbumId,
    pub name: String,
    pub artist: String,
    pub artist_id: Option<ArtistId>,
    pub year: Option<u32>,
    #[serde(default)]
    pub release_date: Option<String>,
    pub song_count: u32,
    pub duration_ms: u64,
    pub cover_art_id: Option<String>,
    pub genre: Option<String>,
    #[serde(default)]
    pub genres: Vec<String>,
    #[serde(default)]
    pub audio_format: Option<String>,
    #[serde(default)]
    pub musicbrainz_id: Option<String>,
    pub starred: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AlbumDetail {
    pub album: Album,
    pub tracks: Vec<Track>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Artist {
    pub id: ArtistId,
    pub name: String,
    pub album_count: u32,
    pub cover_art_id: Option<String>,
    pub starred: bool,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct ArtistInfo {
    #[serde(default)]
    pub biography: Option<String>,
    #[serde(default)]
    pub musicbrainz_id: Option<String>,
    #[serde(default)]
    pub similar_artists: Vec<Artist>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ArtistDetail {
    pub artist: Artist,
    pub albums: Vec<Album>,
    #[serde(default)]
    pub top_tracks: Vec<Track>,
    #[serde(default)]
    pub biography: Option<String>,
    #[serde(default)]
    pub musicbrainz_id: Option<String>,
    #[serde(default)]
    pub similar_artists: Vec<Artist>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct MissingAlbum {
    pub mbid: String,
    pub title: String,
    #[serde(default)]
    pub year: Option<u32>,
    #[serde(default)]
    pub release_date: Option<String>,
    pub cover_url: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct ArtistDiscographyCheck {
    #[serde(default)]
    pub musicbrainz_id: Option<String>,
    #[serde(default)]
    pub biography: Option<String>,
    pub total_studio_albums: usize,
    pub owned_studio_albums: usize,
    pub missing_albums: Vec<MissingAlbum>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ExternalAlbum {
    pub mbid: String,
    pub title: String,
    pub artist: String,
    #[serde(default)]
    pub year: Option<u32>,
    #[serde(default)]
    pub release_date: Option<String>,
    pub cover_url: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub release_type: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum DownloadJobStatus {
    Searching,
    Downloading,
    Processing,
    Completed,
    Failed,
    Cancelled,
}

impl DownloadJobStatus {
    pub fn is_active(self) -> bool {
        matches!(self, Self::Searching | Self::Downloading | Self::Processing)
    }

    pub fn is_finished(self) -> bool {
        matches!(self, Self::Completed | Self::Failed | Self::Cancelled)
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct DownloadJob {
    pub id: String,
    pub artist: String,
    pub album: String,
    #[serde(default)]
    pub year: Option<u32>,
    #[serde(default)]
    pub mbid: Option<String>,
    #[serde(default)]
    pub cover_url: Option<String>,
    pub status: DownloadJobStatus,
    pub status_detail: String,
    #[serde(default)]
    pub quality_label: Option<String>,
    #[serde(default)]
    pub current_peer: Option<String>,
    pub attempt: u32,
    pub total_candidates: u32,
    pub completed_tracks: u32,
    pub total_tracks: u32,
    pub percent: u8,
    #[serde(default)]
    pub navidrome_album_id: Option<String>,
    #[serde(default)]
    pub error: Option<String>,
    pub created_at_ms: u64,
    pub updated_at_ms: u64,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct DownloadsState {
    pub enabled: bool,
    pub active_count: usize,
    pub jobs: Vec<DownloadJob>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Genre {
    pub name: String,
    pub album_count: u32,
    pub song_count: u32,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct ScanStatus {
    pub scanning: bool,
    #[serde(default)]
    pub count: Option<u64>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Playlist {
    pub id: PlaylistId,
    pub name: String,
    pub song_count: u32,
    pub duration_ms: u64,
    pub cover_art_id: Option<String>,
    pub comment: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PlaylistDetail {
    pub playlist: Playlist,
    pub tracks: Vec<Track>,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct SearchResults {
    pub artists: Vec<Artist>,
    pub albums: Vec<Album>,
    pub tracks: Vec<Track>,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct StarredItems {
    pub artists: Vec<Artist>,
    pub albums: Vec<Album>,
    pub tracks: Vec<Track>,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct HomeShelf {
    pub recent: Vec<Album>,
    pub newest: Vec<Album>,
    pub frequent: Vec<Album>,
    pub random: Vec<Album>,
    #[serde(default)]
    pub top_artists: Vec<Artist>,
    #[serde(default)]
    pub top_genres: Vec<Genre>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct MixPlaylist {
    pub title: String,
    pub subtitle: Option<String>,
    pub tracks: Vec<Track>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricsLine {
    pub start_ms: Option<u64>,
    pub text: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct AlbumInfo {
    #[serde(default)]
    pub notes: Option<String>,
    #[serde(default)]
    pub musicbrainz_id: Option<String>,
    #[serde(default)]
    pub last_fm_url: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AlbumCredit {
    pub role: String,
    pub name: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct AlbumLinerNotes {
    pub album_id: AlbumId,
    #[serde(default)]
    pub notes: Option<String>,
    #[serde(default)]
    pub notes_source: Option<String>,
    #[serde(default)]
    pub label: Option<String>,
    #[serde(default)]
    pub catalog_number: Option<String>,
    #[serde(default)]
    pub country: Option<String>,
    #[serde(default)]
    pub release_date: Option<String>,
    #[serde(default)]
    pub musicbrainz_id: Option<String>,
    #[serde(default)]
    pub credits: Vec<AlbumCredit>,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct Lyrics {
    pub synced: bool,
    pub lines: Vec<LyricsLine>,
    pub source: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricsSearchHit {
    pub track_id: TrackId,
    pub title: String,
    pub artist: String,
    #[serde(default)]
    pub artist_id: Option<ArtistId>,
    pub album: String,
    #[serde(default)]
    pub album_id: Option<AlbumId>,
    #[serde(default)]
    pub cover_art_id: Option<String>,
    pub matched_line: String,
    #[serde(default)]
    pub prev_line: Option<String>,
    #[serde(default)]
    pub next_line: Option<String>,
    pub synced: bool,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricsSearchResponse {
    pub query: String,
    pub indexed_count: u64,
    pub hits: Vec<LyricsSearchHit>,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricsIndexStatus {
    pub running: bool,
    pub indexed_count: u64,
    pub checked_count: u64,
    pub total_albums: u64,
    pub processed_albums: u64,
    #[serde(default)]
    pub last_error: Option<String>,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum RepeatMode {
    #[default]
    Off,
    All,
    One,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PlaybackStatus {
    #[default]
    Stopped,
    Playing,
    Paused,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SleepTimerMode {
    AfterMs,
    EndOfAlbum,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SleepTimer {
    pub mode: SleepTimerMode,
    #[serde(default)]
    pub ends_at_ms: Option<u64>,
    #[serde(default)]
    pub target_album_id: Option<AlbumId>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PersistedSession {
    pub queue: Vec<Track>,
    pub original_queue: Vec<Track>,
    pub current_index: Option<usize>,
    pub position_ms: u64,
    pub repeat: RepeatMode,
    pub shuffle: bool,
    pub volume: u8,
    #[serde(default)]
    pub radio_enabled: bool,
}

impl Default for PersistedSession {
    fn default() -> Self {
        Self {
            queue: Vec::new(),
            original_queue: Vec::new(),
            current_index: None,
            position_ms: 0,
            repeat: RepeatMode::Off,
            shuffle: false,
            volume: 80,
            radio_enabled: false,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SessionSnapshot {
    pub revision: u64,
    pub status: PlaybackStatus,
    pub active_device_id: Option<DeviceId>,
    pub devices: Vec<DeviceInfo>,
    pub queue: Vec<Track>,
    pub current_index: Option<usize>,
    pub position_ms: u64,
    pub updated_at_ms: u64,
    pub volume: u8,
    pub shuffle: bool,
    pub repeat: RepeatMode,
    #[serde(default)]
    pub radio_enabled: bool,
    #[serde(default)]
    pub sleep_timer: Option<SleepTimer>,
}

fn default_ipod_reserve_free_mb() -> u64 {
    1024
}

fn default_ipod_artwork_max_px() -> u32 {
    300
}

fn default_true() -> bool {
    true
}

fn default_rockbox_tint() -> String {
    "brass".into()
}

fn default_top_artists_count() -> u32 {
    10
}

/// Persisted selective iPod sync preferences. Explicit album/artist/genre/playlist
/// lists stay empty by default, while `top_artists_count` defaults to 10 so the
/// user's Top 10 most-played artists are synced automatically unless adjusted.
/// No lyrics are synced to the iPod.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct IpodSyncSelection {
    #[serde(default)]
    pub album_ids: Vec<AlbumId>,
    #[serde(default)]
    pub artist_ids: Vec<ArtistId>,
    #[serde(default)]
    pub genres: Vec<String>,
    #[serde(default)]
    pub playlist_ids: Vec<String>,
    #[serde(default = "default_top_artists_count")]
    pub top_artists_count: u32,
    #[serde(default)]
    pub excluded_artist_ids: Vec<ArtistId>,
    #[serde(default)]
    pub excluded_album_ids: Vec<AlbumId>,
    #[serde(default)]
    pub auto_playlists: bool,
    #[serde(default)]
    pub smart_fill_enabled: bool,
    #[serde(default)]
    pub delete_unselected: bool,
    #[serde(default = "default_ipod_reserve_free_mb")]
    pub reserve_free_mb: u64,
    #[serde(default = "default_ipod_artwork_max_px")]
    pub artwork_max_px: u32,
    #[serde(default = "default_true")]
    pub strip_heavy_embedded_art: bool,
    #[serde(default = "default_rockbox_tint")]
    pub rockbox_tint: String,
}

impl Default for IpodSyncSelection {
    fn default() -> Self {
        Self {
            album_ids: Vec::new(),
            artist_ids: Vec::new(),
            genres: Vec::new(),
            playlist_ids: Vec::new(),
            top_artists_count: default_top_artists_count(),
            excluded_artist_ids: Vec::new(),
            excluded_album_ids: Vec::new(),
            auto_playlists: false,
            smart_fill_enabled: false,
            delete_unselected: false,
            reserve_free_mb: default_ipod_reserve_free_mb(),
            artwork_max_px: default_ipod_artwork_max_px(),
            strip_heavy_embedded_art: true,
            rockbox_tint: default_rockbox_tint(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct IpodResolvedArtist {
    pub id: ArtistId,
    pub name: String,
    pub plays: u64,
    pub album_count: usize,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct IpodPlannedTrack {
    pub track_id: TrackId,
    pub title: String,
    pub artist: String,
    pub album: String,
    #[serde(default)]
    pub album_id: Option<AlbumId>,
    #[serde(default)]
    pub year: Option<u32>,
    #[serde(default)]
    pub disc_number: Option<u32>,
    #[serde(default)]
    pub track_number: Option<u32>,
    #[serde(default)]
    pub cover_art_id: Option<String>,
    #[serde(default)]
    pub genre: Option<String>,
    pub suffix: String,
    pub duration_ms: u64,
    #[serde(default)]
    pub bit_rate: Option<u32>,
    pub estimated_bytes: u64,
    /// Relative path on the iPod filesystem, e.g. `Music/Artist/1971 - Album/01 - Track.flac`.
    pub rel_path: String,
    /// Relative album folder on the iPod filesystem, e.g. `Music/Artist/1971 - Album`.
    pub album_dir: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct IpodPlannedPlaylist {
    pub id: String,
    pub name: String,
    pub filename: String,
    pub track_rel_paths: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct IpodResolveResponse {
    pub tracks: Vec<IpodPlannedTrack>,
    pub playlists: Vec<IpodPlannedPlaylist>,
    #[serde(default)]
    pub top_artists: Vec<IpodResolvedArtist>,
    pub album_count: usize,
    pub total_estimated_bytes: u64,
    pub smart_fill_added_albums: usize,
    pub truncated_by_budget: bool,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PortableDevicePreset {
    #[default]
    IpodRockbox,
    EchoMini,
    SonyWalkman,
    GenericDap,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PortableAudioMode {
    #[default]
    Raw,
    Mp3320,
    Mp3192,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PortableArtworkMode {
    #[default]
    FolderBaseline,
    EmbedBaseline,
    None,
}

fn default_music_subdir() -> String {
    "Music".into()
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PortableProfile {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub preset: PortableDevicePreset,
    #[serde(default)]
    pub mount_hint: String,
    #[serde(default = "default_music_subdir")]
    pub music_subdir: String,
    #[serde(default)]
    pub audio_mode: PortableAudioMode,
    #[serde(default)]
    pub artwork_mode: PortableArtworkMode,
    #[serde(default)]
    pub sanitize_tags: bool,
    #[serde(default)]
    pub collapse_genres: bool,
    #[serde(default)]
    pub selection: IpodSyncSelection,
    #[serde(default)]
    pub synced_album_ids: Vec<AlbumId>,
    #[serde(default)]
    pub last_synced_ms: Option<u64>,
}

impl PortableProfile {
    pub fn short_label(&self) -> String {
        match self.preset {
            PortableDevicePreset::IpodRockbox => "iPod".into(),
            PortableDevicePreset::EchoMini => "Echo Mini".into(),
            PortableDevicePreset::SonyWalkman => "Sony".into(),
            PortableDevicePreset::GenericDap => self.name.chars().take(12).collect(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PortableAlbumBadge {
    pub profile_id: String,
    pub name: String,
    pub short_label: String,
    pub preset: PortableDevicePreset,
    pub synced: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PortableAlbumDevicesResponse {
    pub albums: std::collections::HashMap<AlbumId, Vec<PortableAlbumBadge>>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PortableProfilesState {
    pub active_profile_id: String,
    pub profiles: Vec<PortableProfile>,
}

impl PortableProfilesState {
    pub fn default_seeded(ipod_selection: IpodSyncSelection) -> Self {
        let echo_sel = IpodSyncSelection {
            top_artists_count: 5,
            reserve_free_mb: 512,
            artwork_max_px: 500,
            auto_playlists: false,
            strip_heavy_embedded_art: true,
            ..IpodSyncSelection::default()
        };
        let sony_sel = IpodSyncSelection {
            top_artists_count: 0,
            reserve_free_mb: 128,
            artwork_max_px: 200,
            auto_playlists: false,
            strip_heavy_embedded_art: true,
            ..IpodSyncSelection::default()
        };
        Self {
            active_profile_id: "ipod-rockbox".into(),
            profiles: vec![
                PortableProfile {
                    id: "ipod-rockbox".into(),
                    name: "iPod 5.5G (Rockbox)".into(),
                    preset: PortableDevicePreset::IpodRockbox,
                    mount_hint: "IPOD".into(),
                    music_subdir: "Music".into(),
                    audio_mode: PortableAudioMode::Raw,
                    artwork_mode: PortableArtworkMode::FolderBaseline,
                    sanitize_tags: false,
                    collapse_genres: false,
                    selection: ipod_selection,
                    synced_album_ids: Vec::new(),
                    last_synced_ms: None,
                },
                PortableProfile {
                    id: "echo-mini".into(),
                    name: "FiiO Echo Mini".into(),
                    preset: PortableDevicePreset::EchoMini,
                    mount_hint: "ECHO".into(),
                    music_subdir: "Music".into(),
                    audio_mode: PortableAudioMode::Raw,
                    artwork_mode: PortableArtworkMode::EmbedBaseline,
                    sanitize_tags: true,
                    collapse_genres: true,
                    selection: echo_sel,
                    synced_album_ids: Vec::new(),
                    last_synced_ms: None,
                },
                PortableProfile {
                    id: "sony-walkman".into(),
                    name: "Sony Walkman USB".into(),
                    preset: PortableDevicePreset::SonyWalkman,
                    mount_hint: "WALKMAN".into(),
                    music_subdir: "MUSIC".into(),
                    audio_mode: PortableAudioMode::Mp3320,
                    artwork_mode: PortableArtworkMode::None,
                    sanitize_tags: true,
                    collapse_genres: true,
                    selection: sony_sel,
                    synced_album_ids: Vec::new(),
                    last_synced_ms: None,
                },
            ],
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct RockboxScrobbleEntry {
    pub artist: String,
    pub album: String,
    pub title: String,
    #[serde(default)]
    pub track_number: Option<u32>,
    #[serde(default)]
    pub duration_sec: u64,
    /// Audioscrobbler rating: `"L"` (listened) or `"S"` (skipped).
    pub rating: String,
    /// Unix timestamp in seconds.
    pub played_at_sec: u64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ImportScrobblesRequest {
    pub entries: Vec<RockboxScrobbleEntry>,
    #[serde(default = "default_rockbox_device_name")]
    pub device_name: String,
    #[serde(default)]
    pub forward_to_navidrome: bool,
}

fn default_rockbox_device_name() -> String {
    "iPod 5.5G (Rockbox)".into()
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ImportScrobblesResponse {
    pub total_received: usize,
    pub imported: usize,
    pub duplicates: usize,
    pub skipped: usize,
    pub unmatched: usize,
    pub unmatched_samples: Vec<String>,
}
