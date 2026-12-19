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

export interface Lyrics {
  synced: boolean;
  lines: LyricsLine[];
  source: string | null;
}

export type RepeatMode = "off" | "all" | "one";
export type PlaybackStatus = "stopped" | "playing" | "paused";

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
  | { action: "clear_queue" };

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
}
