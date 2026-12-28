export const PROTOCOL_VERSION = 1;

export type DeviceKind =
  | "desktop"
  | "web"
  | "android"
  | "fire_tv"
  | "alexa"
  | "daemon";

export interface DeviceCapabilities {
  can_play_audio: boolean;
  can_control_volume: boolean;
}

export interface DeviceInfo {
  id: string;
  name: string;
  kind: DeviceKind;
  capabilities: DeviceCapabilities;
  connected_at_ms: number;
  last_seen_ms: number;
}

export interface Track {
  id: string;
  title: string;
  artist: string;
  artist_id: string | null;
  album: string;
  album_id: string | null;
  duration_ms: number;
  track_number: number | null;
  disc_number: number | null;
  year: number | null;
  cover_art_id: string | null;
  content_type: string | null;
  suffix: string | null;
  bit_rate: number | null;
  bit_depth?: number | null;
  sampling_rate?: number | null;
  genre?: string | null;
  genres?: string[];
  starred: boolean;
}

export interface Album {
  id: string;
  name: string;
  artist: string;
  artist_id: string | null;
  year: number | null;
  release_date?: string | null;
  song_count: number;
  duration_ms: number;
  cover_art_id: string | null;
  genre: string | null;
  genres?: string[];
  audio_format?: string | null;
  musicbrainz_id?: string | null;
  starred: boolean;
}

export interface AlbumDetail {
  album: Album;
  tracks: Track[];
}

export interface Artist {
  id: string;
  name: string;
  album_count: number;
  cover_art_id: string | null;
  starred: boolean;
}

export interface ArtistDetail {
  artist: Artist;
  albums: Album[];
  top_tracks?: Track[];
  biography?: string | null;
  musicbrainz_id?: string | null;
  similar_artists?: Artist[];
}

export interface MissingAlbum {
  mbid: string;
  title: string;
  year?: number | null;
  release_date?: string | null;
  cover_url: string;
}

export interface ArtistDiscographyCheck {
  musicbrainz_id?: string | null;
  biography?: string | null;
  total_studio_albums: number;
  owned_studio_albums: number;
  missing_albums: MissingAlbum[];
}

export interface ExternalAlbum {
  mbid: string;
  title: string;
  artist: string;
  year?: number | null;
  release_date?: string | null;
  cover_url: string;
  release_type?: "album" | "ep" | "single" | string | null;
}

export type DownloadJobStatus =
  | "searching"
  | "downloading"
  | "processing"
  | "completed"
  | "failed"
  | "cancelled";

export interface DownloadJob {
  id: string;
  artist: string;
  album: string;
  year?: number | null;
  mbid?: string | null;
  cover_url?: string | null;
  status: DownloadJobStatus;
  status_detail: string;
  quality_label?: string | null;
  current_peer?: string | null;
  attempt: number;
  total_candidates: number;
  completed_tracks: number;
  total_tracks: number;
  percent: number;
  navidrome_album_id?: string | null;
  error?: string | null;
  created_at_ms: number;
  updated_at_ms: number;
}

export interface DownloadsState {
  enabled: boolean;
  active_count: number;
  jobs: DownloadJob[];
}

export interface Playlist {
  id: string;
  name: string;
  song_count: number;
  duration_ms: number;
  cover_art_id: string | null;
  comment: string | null;
}

export interface PlaylistDetail {
  playlist: Playlist;
  tracks: Track[];
}

export interface SearchResults {
  artists: Artist[];
  albums: Album[];
  tracks: Track[];
}

export interface StarredItems {
  artists: Artist[];
  albums: Album[];
  tracks: Track[];
}

export interface Genre {
  name: string;
  album_count: number;
  song_count: number;
}

export interface GenreTreeNode {
  name: string;
  parent: string | null;
  depth: number;
  album_count: number;
  song_count: number;
  children: GenreTreeNode[];
}

export interface GenreFlatItem {
  name: string;
  parent: string | null;
  ancestors: string[];
  depth: number;
  album_count: number;
  song_count: number;
  child_count: number;
}

export interface GenreHierarchyResponse {
  tag_editing_enabled: boolean;
  roots: GenreTreeNode[];
  flat: GenreFlatItem[];
  parent_map: Record<string, string>;
}

export interface EditGenresRequest {
  genres: string[];
  expand_ancestors: boolean;
  mode?: "replace" | "add";
}

export interface GenreWriteResult {
  updated_files: number;
  updated_albums: number;
  failed_files: number;
  applied_genres: string[];
  leaf_genres: string[];
  scan_triggered: boolean;
  scan_completed: boolean;
}

export interface GenreMutationResponse {
  tree: GenreHierarchyResponse;
  result: GenreWriteResult | null;
}

export interface MixPlaylist {
  title: string;
  subtitle: string | null;
  tracks: Track[];
}

export interface WeatherLocation {
  name: string;
  region?: string | null;
  country?: string | null;
  latitude: number;
  longitude: number;
}

export interface CurrentWeather {
  temperature_c: number;
  apparent_c: number;
  weather_code: number;
  condition: string;
  is_day: boolean;
  wind_kmh: number;
  updated_at_ms: number;
}

export interface WeatherCurrentResponse {
  configured: boolean;
  location: WeatherLocation | null;
  current: CurrentWeather | null;
}

export interface WeatherConfigResponse {
  location: WeatherLocation | null;
}

export interface HomeShelf {
  recent: Album[];
  newest: Album[];
  frequent: Album[];
  random: Album[];
  top_artists?: Artist[];
  top_genres?: Genre[];
}

export interface LyricsLine {
  start_ms: number | null;
  text: string;
}

export interface AlbumCredit {
  role: string;
  name: string;
}

export interface AlbumLinerNotes {
  album_id: string;
  notes?: string | null;
  notes_source?: string | null;
  label?: string | null;
  catalog_number?: string | null;
  country?: string | null;
  release_date?: string | null;
  musicbrainz_id?: string | null;
  credits: AlbumCredit[];
}

export interface Lyrics {
  synced: boolean;
  lines: LyricsLine[];
  source: string | null;
}

export interface LyricsSearchHit {
  track_id: string;
  title: string;
  artist: string;
  artist_id?: string | null;
  album: string;
  album_id?: string | null;
  cover_art_id?: string | null;
  matched_line: string;
  prev_line?: string | null;
  next_line?: string | null;
  synced: boolean;
}

export interface LyricsSearchResponse {
  query: string;
  indexed_count: number;
  hits: LyricsSearchHit[];
}

export interface LyricsIndexStatus {
  running: boolean;
  indexed_count: number;
  checked_count: number;
  total_albums: number;
  processed_albums: number;
  last_error?: string | null;
}

export type RepeatMode = "off" | "all" | "one";
export type PlaybackStatus = "stopped" | "playing" | "paused";
export type SleepTimerMode = "after_ms" | "end_of_album";

export interface SleepTimer {
  mode: SleepTimerMode;
  ends_at_ms?: number | null;
  target_album_id?: string | null;
}

export interface SessionSnapshot {
  revision: number;
  status: PlaybackStatus;
  active_device_id: string | null;
  devices: DeviceInfo[];
  queue: Track[];
  current_index: number | null;
  position_ms: number;
  updated_at_ms: number;
  volume: number;
  shuffle: boolean;
  repeat: RepeatMode;
  radio_enabled?: boolean;
  sleep_timer?: SleepTimer | null;
}

export interface StatAlbum {
  album_id: string | null;
  album: string;
  artist: string;
  artist_id: string | null;
  cover_art_id: string | null;
  plays: number;
  listened_ms: number;
}

export interface StatArtist {
  artist_id: string | null;
  artist: string;
  cover_art_id: string | null;
  plays: number;
  listened_ms: number;
}

export interface StatTrack {
  track_id: string;
  title: string;
  artist: string;
  artist_id: string | null;
  album: string;
  album_id: string | null;
  cover_art_id: string | null;
  plays: number;
  listened_ms: number;
}

export interface StatGenre {
  genre: string;
  plays: number;
  listened_ms: number;
}

export interface HourBucket {
  hour: number;
  plays: number;
}

export interface StatDevice {
  device_id: string;
  device_name: string;
  device_kind: string;
  plays: number;
  listened_ms: number;
}

export interface RecentPlay {
  track_id: string;
  title: string;
  artist: string;
  artist_id: string | null;
  album: string;
  album_id: string | null;
  cover_art_id: string | null;
  device_name: string;
  played_at_ms: number;
}

export interface ListeningStats {
  range: string;
  total_plays: number;
  total_listened_ms: number;
  unique_tracks: number;
  unique_albums: number;
  unique_artists: number;
  peak_hour: number | null;
  top_albums: StatAlbum[];
  top_artists: StatArtist[];
  top_tracks: StatTrack[];
  top_genres: StatGenre[];
  by_hour: HourBucket[];
  by_device: StatDevice[];
  recent: RecentPlay[];
}

export interface PartyAddition {
  guest_name: string;
  track_id: string;
  title: string;
  artist: string;
  cover_art_id: string | null;
  added_at_ms: number;
}

export interface PartyStatus {
  active: boolean;
  code: string | null;
  guest_path: string | null;
  started_at_ms: number | null;
  added_count: number;
  recent_additions: PartyAddition[];
}

export interface QrMatrix {
  size: number;
  rows: string[];
}

export interface ListenBrainzStatus {
  configured: boolean;
  enabled: boolean;
  api_url: string;
  username: string | null;
}

export type ClientCommand =
  | { action: "play" }
  | { action: "pause" }
  | { action: "toggle_play_pause" }
  | { action: "seek"; position_ms: number }
  | { action: "next"; auto_advance?: boolean }
  | { action: "previous" }
  | { action: "set_volume"; volume: number }
  | { action: "set_repeat"; repeat: RepeatMode }
  | { action: "set_shuffle"; enabled: boolean }
  | { action: "handoff"; target_device_id: string; start_playing?: boolean | null }
  | {
      action: "set_queue_and_play";
      tracks: Track[];
      start_index: number;
      target_device_id?: string | null;
    }
  | { action: "add_to_queue"; tracks: Track[] }
  | { action: "play_next"; tracks: Track[] }
  | { action: "remove_from_queue"; index: number }
  | { action: "move_queue_item"; from: number; to: number }
  | { action: "jump_to_index"; index: number }
  | { action: "clear_queue" }
  | { action: "set_radio"; enabled: boolean }
  | { action: "set_sleep_timer"; timer: SleepTimer | null };

export type ClientMessage =
  | {
      type: "hello";
      protocol_version: number;
      device_id: string;
      name: string;
      kind: DeviceKind;
      capabilities: DeviceCapabilities;
    }
  | { type: "command"; command: ClientCommand }
  | { type: "progress"; track_id: string; position_ms: number }
  | { type: "ping"; ts_ms: number };

export type DeviceDirective =
  | {
      action: "activate";
      track: Track;
      position_ms: number;
      playing: boolean;
      volume: number;
    }
  | { action: "deactivate" }
  | { action: "play"; position_ms: number }
  | { action: "pause"; position_ms: number }
  | { action: "seek"; position_ms: number }
  | { action: "set_volume"; volume: number };

export type ServerMessage =
  | {
      type: "welcome";
      protocol_version: number;
      device_id: string;
      snapshot: SessionSnapshot;
    }
  | { type: "state"; snapshot: SessionSnapshot }
  | { type: "directive"; directive: DeviceDirective }
  | { type: "error"; code: string; message: string }
  | { type: "pong"; ts_ms: number; server_ts_ms: number };

export interface HealthResponse {
  status: string;
  version: string;
  protocol_version: number;
  navidrome_connected: boolean;
  online_devices: number;
  auth_required: boolean;
  alexa_enabled?: boolean;
  slskd_enabled?: boolean;
  tag_editing_enabled?: boolean;
}

export type RockboxBaseTint = "brass" | "emerald" | "terracotta" | "indigo" | "berry";
export type RockboxStyle = "gabinete" | "vfd";
export type RockboxTint = RockboxBaseTint | `vfd-${RockboxBaseTint}`;

export interface IpodSyncSelection {
  album_ids: string[];
  artist_ids: string[];
  genres: string[];
  playlist_ids: string[];
  top_artists_count: number;
  excluded_artist_ids: string[];
  excluded_album_ids: string[];
  auto_playlists: boolean;
  smart_fill_enabled: boolean;
  delete_unselected: boolean;
  reserve_free_mb: number;
  artwork_max_px: number;
  strip_heavy_embedded_art: boolean;
  rockbox_tint: RockboxTint;
}

export interface IpodResolvedArtist {
  id: string;
  name: string;
  plays: number;
  album_count: number;
}

export interface IpodPlannedTrack {
  track_id: string;
  title: string;
  artist: string;
  album: string;
  album_id?: string | null;
  year?: number | null;
  disc_number?: number | null;
  track_number?: number | null;
  cover_art_id?: string | null;
  genre?: string | null;
  suffix: string;
  duration_ms: number;
  bit_rate?: number | null;
  estimated_bytes: number;
  rel_path: string;
  album_dir: string;
}

export interface IpodPlannedPlaylist {
  id: string;
  name: string;
  filename: string;
  track_rel_paths: string[];
}

export interface IpodResolveResponse {
  tracks: IpodPlannedTrack[];
  playlists: IpodPlannedPlaylist[];
  top_artists?: IpodResolvedArtist[];
  album_count: number;
  total_estimated_bytes: number;
  smart_fill_added_albums: number;
  truncated_by_budget: boolean;
}

export type PortableDevicePreset =
  | "ipod_rockbox"
  | "echo_mini"
  | "sony_walkman"
  | "generic_dap";

export type PortableAudioMode = "raw" | "mp3320" | "mp3192";

export type PortableArtworkMode = "folder_baseline" | "embed_baseline" | "none";

export interface PortableProfile {
  id: string;
  name: string;
  preset: PortableDevicePreset;
  mount_hint: string;
  music_subdir: string;
  audio_mode: PortableAudioMode;
  artwork_mode: PortableArtworkMode;
  sanitize_tags: boolean;
  collapse_genres: boolean;
  selection: IpodSyncSelection;
  synced_album_ids?: string[];
  last_synced_ms?: number | null;
}

export interface PortableAlbumBadge {
  profile_id: string;
  name: string;
  short_label: string;
  preset: PortableDevicePreset;
  synced: boolean;
}

export interface PortableAlbumDevicesResponse {
  albums: Record<string, PortableAlbumBadge[]>;
}

export interface PortableScannedAlbum {
  rel_dir: string;
  folder_artist: string;
  folder_album: string;
  tag_album_artist?: string | null;
  tag_artist?: string | null;
  tag_album?: string | null;
  year?: number | null;
  track_count: number;
  total_size_bytes: number;
  audio_format: string;
}

export interface PortableBulkDeleteReport {
  deleted_count: number;
  freed_bytes: number;
  errors: string[];
}

export interface PortableAlbumFile {
  name: string;
  rel_path: string;
  size_bytes: number;
  kind: "audio" | "cover" | "other";
  extension: string;
}

export interface PortableProfilesState {
  active_profile_id: string;
  profiles: PortableProfile[];
}

export interface RockboxDevice {
  mount_path: string;
  label: string;
  device_kind?: string;
  has_rockbox?: boolean;
  has_echopod?: boolean;
  target?: string | null;
  version?: string | null;
  memory_mb?: number | null;
  total_bytes: number;
  used_bytes: number;
  free_bytes: number;
  pending_scrobbles: number;
  active_wps?: string | null;
  installed_sarau_tint?: string | null;
  audioscrobbler_enabled: boolean;
  tagcache_autoupdate: boolean;
  is_custom_path: boolean;
}

export interface ThemeInstallResult {
  tint: string;
  files_written: number;
  activated: boolean;
  config_backup?: string | null;
}

export interface RockboxScrobbleEntry {
  artist: string;
  album: string;
  title: string;
  track_number?: number | null;
  duration_sec: number;
  rating: string;
  played_at_sec: number;
}

export interface ParsedScrobbleLog {
  exists: boolean;
  tz_mode: string;
  listened_count: number;
  skipped_count: number;
  entries: RockboxScrobbleEntry[];
}

export interface ImportScrobblesResponse {
  total_received: number;
  imported: number;
  duplicates: number;
  skipped: number;
  unmatched: number;
  unmatched_samples: string[];
}

export interface IpodAlbumInspection {
  rel_dir: string;
  artist: string;
  album: string;
  track_count: number;
  total_size_bytes: number;
  cover_file?: string | null;
  cover_width: number;
  cover_height: number;
  cover_size_bytes: number;
  embedded_max_bytes: number;
  status: "ok" | "missing" | "corrupted" | "progressive" | "oversized" | "heavy_embedded" | string;
  needs_action: boolean;
}

export interface ArtworkOptimizeResult {
  inspected_albums: number;
  covers_optimized: number;
  embedded_stripped_files: number;
  bytes_saved_est: number;
  errors: number;
}

export interface IpodSyncPlan {
  to_copy_count: number;
  up_to_date_count: number;
  to_delete_count: number;
  playlists_count: number;
  transfer_bytes: number;
  reclaim_bytes: number;
  device_free_bytes: number;
  remaining_bytes: number;
  fits: boolean;
  delete_paths: string[];
  present_album_ids?: string[];
}

export interface IpodSyncProgress {
  phase: string;
  done: number;
  total: number;
  current_item: string;
  bytes_done: number;
  bytes_total: number;
}

export interface IpodJunkReport {
  fsck_count: number;
  fsck_bytes: number;
  trash_bytes: number;
  stray_lrc_count: number;
  temp_files_count: number;
  temp_files_bytes: number;
  total_bytes: number;
}

export interface IpodSyncReport {
  copied_tracks: number;
  skipped_tracks: number;
  deleted_tracks: number;
  covers_written: number;
  embedded_stripped_files: number;
  playlists_written: number;
  bytes_transferred: number;
  cancelled: boolean;
  errors: string[];
  synced_album_ids?: string[];
}
