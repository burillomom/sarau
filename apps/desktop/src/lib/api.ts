import type {
  Album,
  AlbumDetail,
  AlbumLinerNotes,
  Artist,
  ArtistDetail,
  ArtistDiscographyCheck,
  DownloadJob,
  DownloadsState,
  ExternalAlbum,
  EditGenresRequest,
  Genre,
  GenreHierarchyResponse,
  GenreMutationResponse,
  GenreWriteResult,
  HealthResponse,
  HomeShelf,
  ImportScrobblesResponse,
  IpodResolveResponse,
  IpodSyncSelection,
  ListenBrainzStatus,
  ListeningStats,
  Lyrics,
  LyricsIndexStatus,
  LyricsSearchResponse,
  MixPlaylist,
  PartyStatus,
  Playlist,
  PlaylistDetail,
  PortableAlbumDevicesResponse,
  PortableProfile,
  PortableProfilesState,
  QrMatrix,
  RockboxScrobbleEntry,
  SearchResults,
  StarredItems,
  WeatherConfigResponse,
  WeatherCurrentResponse,
  WeatherLocation,
} from "../types/protocol";
import type { SarauConfig } from "./config";

function buildHeaders(config: SarauConfig): HeadersInit {
  const headers: Record<string, string> = {};
  if (config.authToken) {
    headers["Authorization"] = `Bearer ${config.authToken}`;
  }
  return headers;
}

async function fetchJson<T>(config: SarauConfig, path: string, init?: RequestInit): Promise<T> {
  const url = `${config.hubUrl}${path}`;
  const resp = await fetch(url, {
    ...init,
    headers: {
      ...buildHeaders(config),
      ...(init?.body ? { "Content-Type": "application/json" } : {}),
      ...(init?.headers ?? {}),
    },
  });
  if (!resp.ok) {
    let detail = `${resp.status} ${resp.statusText}`;
    try {
      const json = (await resp.json()) as { error?: string };
      if (json.error) detail = json.error;
    } catch {
      // keep status text
    }
    throw new Error(detail);
  }
  return (await resp.json()) as T;
}

export async function checkHealth(hubUrl: string): Promise<HealthResponse> {
  const clean = hubUrl.trim().replace(/\/+$/, "");
  const resp = await fetch(`${clean}/api/health`);
  if (!resp.ok) {
    throw new Error(`Hub respondeu ${resp.status}`);
  }
  return (await resp.json()) as HealthResponse;
}

export function getHome(config: SarauConfig): Promise<HomeShelf> {
  return fetchJson<HomeShelf>(config, "/api/library/home");
}

export interface MixOptions {
  kind: "random" | "albums" | "artist" | "genre" | "moment";
  mode?: "tracks" | "albums";
  id?: string;
  genre?: string;
  hour?: number;
  weekday?: number;
  condition?: string;
  tempC?: number;
  size?: number;
}

export function getMix(config: SarauConfig, opts: MixOptions): Promise<MixPlaylist> {
  const params = new URLSearchParams({ kind: opts.kind });
  if (opts.mode) params.set("mode", opts.mode);
  if (opts.size) params.set("size", String(opts.size));
  if (opts.id) params.set("id", opts.id);
  if (opts.genre) params.set("genre", opts.genre);
  if (typeof opts.hour === "number") params.set("hour", String(opts.hour));
  if (typeof opts.weekday === "number") params.set("weekday", String(opts.weekday));
  if (opts.condition) params.set("condition", opts.condition);
  if (typeof opts.tempC === "number") params.set("temp_c", String(opts.tempC));
  return fetchJson<MixPlaylist>(config, `/api/library/mix?${params.toString()}`);
}

export function searchWeatherCities(
  config: SarauConfig,
  query: string,
  lang = "en",
): Promise<WeatherLocation[]> {
  const params = new URLSearchParams({ q: query, lang });
  return fetchJson<WeatherLocation[]>(config, `/api/weather/search?${params.toString()}`);
}

export function getWeatherConfig(config: SarauConfig): Promise<WeatherConfigResponse> {
  return fetchJson<WeatherConfigResponse>(config, "/api/weather/config");
}

export function saveWeatherConfig(
  config: SarauConfig,
  location: WeatherLocation,
): Promise<WeatherConfigResponse> {
  return fetchJson<WeatherConfigResponse>(config, "/api/weather/config", {
    method: "PUT",
    body: JSON.stringify(location),
  });
}

export async function clearWeatherConfig(config: SarauConfig): Promise<void> {
  const resp = await fetch(`${config.hubUrl}/api/weather/config`, {
    method: "DELETE",
    headers: buildHeaders(config),
  });
  if (!resp.ok) {
    throw new Error(`Falha ao limpar cidade (${resp.status})`);
  }
}

export function getCurrentWeather(config: SarauConfig): Promise<WeatherCurrentResponse> {
  return fetchJson<WeatherCurrentResponse>(config, "/api/weather/current");
}

export function getStats(
  config: SarauConfig,
  range: "7d" | "30d" | "year" | "all",
  month?: string,
): Promise<ListeningStats> {
  const tzOffsetMin = new Date().getTimezoneOffset();
  const params = new URLSearchParams({ range, tz_offset_min: String(tzOffsetMin) });
  if (month) params.set("month", month);
  return fetchJson<ListeningStats>(config, `/api/stats?${params.toString()}`);
}

export async function getStatsMonths(config: SarauConfig): Promise<string[]> {
  const tzOffsetMin = new Date().getTimezoneOffset();
  const params = new URLSearchParams({ tz_offset_min: String(tzOffsetMin) });
  const resp = await fetchJson<{ months: string[] }>(
    config,
    `/api/stats/months?${params.toString()}`,
  );
  return resp.months ?? [];
}

export function getListenBrainzConfig(config: SarauConfig): Promise<ListenBrainzStatus> {
  return fetchJson<ListenBrainzStatus>(config, "/api/listenbrainz/config");
}

export function saveListenBrainzConfig(
  config: SarauConfig,
  payload: { token?: string; api_url?: string; enabled?: boolean },
): Promise<ListenBrainzStatus> {
  return fetchJson<ListenBrainzStatus>(config, "/api/listenbrainz/config", {
    method: "PUT",
    body: JSON.stringify(payload),
  });
}

export function clearListenBrainzConfig(config: SarauConfig): Promise<ListenBrainzStatus> {
  return fetchJson<ListenBrainzStatus>(config, "/api/listenbrainz/config", {
    method: "DELETE",
  });
}

export function getPartyStatus(config: SarauConfig): Promise<PartyStatus> {
  return fetchJson<PartyStatus>(config, "/api/party/status");
}

export function startParty(config: SarauConfig): Promise<PartyStatus> {
  return fetchJson<PartyStatus>(config, "/api/party/start", { method: "POST" });
}

export function stopParty(config: SarauConfig): Promise<PartyStatus> {
  return fetchJson<PartyStatus>(config, "/api/party/stop", { method: "POST" });
}

export function getPartyQrMatrix(config: SarauConfig, url: string): Promise<QrMatrix> {
  const params = new URLSearchParams({ url });
  return fetchJson<QrMatrix>(config, `/api/party/qr?${params.toString()}`);
}

export function getAlbums(
  config: SarauConfig,
  kind: "newest" | "recent" | "frequent" | "random" | "alphabetical_name" | "alphabetical_artist",
  size = 48,
  offset = 0,
): Promise<Album[]> {
  return fetchJson<Album[]>(
    config,
    `/api/library/albums?kind=${encodeURIComponent(kind)}&size=${size}&offset=${offset}`,
  );
}

export function getAlbumDetail(config: SarauConfig, id: string): Promise<AlbumDetail> {
  return fetchJson<AlbumDetail>(config, `/api/library/albums/${encodeURIComponent(id)}`);
}

export function getAlbumNotes(
  config: SarauConfig,
  id: string,
  lang = "pt",
): Promise<AlbumLinerNotes> {
  return fetchJson<AlbumLinerNotes>(
    config,
    `/api/library/albums/${encodeURIComponent(id)}/notes?lang=${encodeURIComponent(lang)}`,
  );
}

export function getArtists(config: SarauConfig): Promise<Artist[]> {
  return fetchJson<Artist[]>(config, "/api/library/artists");
}

export function getArtistDetail(config: SarauConfig, id: string): Promise<ArtistDetail> {
  return fetchJson<ArtistDetail>(config, `/api/library/artists/${encodeURIComponent(id)}`);
}

export function getArtistDiscography(
  config: SarauConfig,
  id: string,
  lang = "pt",
): Promise<ArtistDiscographyCheck> {
  return fetchJson<ArtistDiscographyCheck>(
    config,
    `/api/library/artists/${encodeURIComponent(id)}/discography?lang=${encodeURIComponent(lang)}`,
  );
}

export function getPlaylists(config: SarauConfig): Promise<Playlist[]> {
  return fetchJson<Playlist[]>(config, "/api/library/playlists");
}

export function getPlaylistDetail(config: SarauConfig, id: string): Promise<PlaylistDetail> {
  return fetchJson<PlaylistDetail>(config, `/api/library/playlists/${encodeURIComponent(id)}`);
}

export function getStarred(config: SarauConfig): Promise<StarredItems> {
  return fetchJson<StarredItems>(config, "/api/library/starred");
}

export async function setStarred(config: SarauConfig, id: string, starred: boolean): Promise<void> {
  const url = `${config.hubUrl}/api/library/star/${encodeURIComponent(id)}`;
  const resp = await fetch(url, {
    method: starred ? "POST" : "DELETE",
    headers: buildHeaders(config),
  });
  if (!resp.ok) {
    throw new Error(`Falha ao atualizar favorito (${resp.status})`);
  }
}

export function searchLibrary(config: SarauConfig, query: string): Promise<SearchResults> {
  return fetchJson<SearchResults>(config, `/api/library/search?q=${encodeURIComponent(query)}`);
}

export function discoverExternalAlbums(
  config: SarauConfig,
  query: string,
): Promise<ExternalAlbum[]> {
  return fetchJson<ExternalAlbum[]>(
    config,
    `/api/library/discover?q=${encodeURIComponent(query)}`,
  );
}

export function getDownloads(config: SarauConfig): Promise<DownloadsState> {
  return fetchJson<DownloadsState>(config, "/api/downloads");
}

export interface RequestDownloadPayload {
  artist: string;
  album: string;
  year?: number | null;
  mbid?: string | null;
  cover_url?: string | null;
}

export function requestAlbumDownload(
  config: SarauConfig,
  payload: RequestDownloadPayload,
): Promise<DownloadJob> {
  return fetchJson<DownloadJob>(config, "/api/downloads", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function nextDownloadSource(config: SarauConfig, id: string): Promise<DownloadJob> {
  return fetchJson<DownloadJob>(
    config,
    `/api/downloads/${encodeURIComponent(id)}/next-source`,
    { method: "POST" },
  );
}

export function cancelDownload(config: SarauConfig, id: string): Promise<DownloadJob> {
  return fetchJson<DownloadJob>(
    config,
    `/api/downloads/${encodeURIComponent(id)}/cancel`,
    { method: "POST" },
  );
}

export function retryDownload(config: SarauConfig, id: string): Promise<DownloadJob> {
  return fetchJson<DownloadJob>(
    config,
    `/api/downloads/${encodeURIComponent(id)}/retry`,
    { method: "POST" },
  );
}

export function clearFinishedDownloads(config: SarauConfig): Promise<{ removed: number }> {
  return fetchJson<{ removed: number }>(config, "/api/downloads/finished", {
    method: "DELETE",
  });
}

export function searchLyrics(
  config: SarauConfig,
  query: string,
  limit = 15,
): Promise<LyricsSearchResponse> {
  const params = new URLSearchParams({ q: query, limit: String(limit) });
  return fetchJson<LyricsSearchResponse>(config, `/api/library/lyrics/search?${params.toString()}`);
}

export function startLyricsIndex(config: SarauConfig): Promise<LyricsIndexStatus> {
  return fetchJson<LyricsIndexStatus>(config, "/api/library/lyrics/index", { method: "POST" });
}

export function getLyricsIndexStatus(config: SarauConfig): Promise<LyricsIndexStatus> {
  return fetchJson<LyricsIndexStatus>(config, "/api/library/lyrics/index/status");
}

export function getLyrics(
  config: SarauConfig,
  trackId: string,
  artist?: string,
  title?: string,
): Promise<Lyrics> {
  const params = new URLSearchParams();
  if (artist) params.set("artist", artist);
  if (title) params.set("title", title);
  const qs = params.toString();
  return fetchJson<Lyrics>(
    config,
    `/api/library/lyrics/${encodeURIComponent(trackId)}${qs ? `?${qs}` : ""}`,
  );
}

export async function scrobbleTrack(
  config: SarauConfig,
  trackId: string,
  submission: boolean,
): Promise<void> {
  try {
    await fetch(`${config.hubUrl}/api/library/scrobble/${encodeURIComponent(trackId)}`, {
      method: "POST",
      headers: {
        ...buildHeaders(config),
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ submission }),
    });
  } catch {
    // non-fatal
  }
}

export interface AlexaEchoDevice {
  serial: string;
  device_type: string;
  customer_id: string;
  name: string;
  family: string;
  online: boolean;
}

export interface AlexaRemoteStatus {
  alexa_enabled: boolean;
  remote_connected: boolean;
  has_refresh_token?: boolean;
  domain: string | null;
  locale: string | null;
  invocation: string;
  echoes: AlexaEchoDevice[];
}

export interface AlexaAuthStartResponse {
  session_id: string;
  login_path: string;
}

export interface AlexaAuthStatusResponse {
  status: "pending" | "completing" | "completed" | "failed" | "expired";
  domain?: string | null;
  echoes?: AlexaEchoDevice[];
  error?: string | null;
}

export function getAlexaRemoteStatus(config: SarauConfig): Promise<AlexaRemoteStatus> {
  return fetchJson<AlexaRemoteStatus>(config, "/api/alexa/remote/status");
}

export function startAlexaAuth(
  config: SarauConfig,
  payload: { domain: string; locale: string; invocation: string },
): Promise<AlexaAuthStartResponse> {
  return fetchJson<AlexaAuthStartResponse>(config, "/api/alexa/auth/start", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function getAlexaAuthStatus(
  config: SarauConfig,
  sessionId: string,
): Promise<AlexaAuthStatusResponse> {
  return fetchJson<AlexaAuthStatusResponse>(
    config,
    `/api/alexa/auth/status/${encodeURIComponent(sessionId)}`,
  );
}

export async function openExternalUrl(url: string): Promise<void> {
  const tauriInvoke = (
    window as unknown as {
      __TAURI_INTERNALS__?: {
        invoke?: (cmd: string, args?: Record<string, unknown>) => Promise<unknown>;
      };
    }
  ).__TAURI_INTERNALS__?.invoke;
  if (typeof tauriInvoke === "function") {
    await tauriInvoke("open_external_url", { url });
    return;
  }
  window.open(url, "_blank", "noopener,noreferrer");
}

export function connectAlexaRemote(
  config: SarauConfig,
  payload: { domain: string; locale: string; invocation: string; cookie: string },
): Promise<{ connected: boolean; echoes: AlexaEchoDevice[] }> {
  return fetchJson<{ connected: boolean; echoes: AlexaEchoDevice[] }>(
    config,
    "/api/alexa/remote/connect",
    {
      method: "POST",
      body: JSON.stringify(payload),
    },
  );
}

export function syncAlexaRemote(config: SarauConfig): Promise<{ echoes: AlexaEchoDevice[] }> {
  return fetchJson<{ echoes: AlexaEchoDevice[] }>(config, "/api/alexa/remote/sync", {
    method: "POST",
  });
}

export async function disconnectAlexaRemote(config: SarauConfig): Promise<void> {
  const resp = await fetch(`${config.hubUrl}/api/alexa/remote/connect`, {
    method: "DELETE",
    headers: buildHeaders(config),
  });
  if (!resp.ok) {
    throw new Error(`Falha ao desconectar Alexa (${resp.status})`);
  }
}

export function getGenres(config: SarauConfig): Promise<Genre[]> {
  return fetchJson<Genre[]>(config, "/api/library/genres");
}

export function getGenreTree(config: SarauConfig): Promise<GenreHierarchyResponse> {
  return fetchJson<GenreHierarchyResponse>(config, "/api/library/genres/tree");
}

export function getAlbumsByGenre(
  config: SarauConfig,
  genre: string,
  size = 180,
  includeSubgenres = true,
): Promise<Album[]> {
  const params = new URLSearchParams({
    kind: "by_genre",
    genre,
    size: String(size),
    include_subgenres: includeSubgenres ? "true" : "false",
  });
  return fetchJson<Album[]>(config, `/api/library/albums?${params.toString()}`);
}

export function updateAlbumGenres(
  config: SarauConfig,
  albumId: string,
  body: EditGenresRequest,
): Promise<GenreWriteResult> {
  return fetchJson<GenreWriteResult>(config, `/api/library/albums/${encodeURIComponent(albumId)}/genres`, {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export function updateTrackGenres(
  config: SarauConfig,
  trackId: string,
  body: EditGenresRequest,
): Promise<GenreWriteResult> {
  return fetchJson<GenreWriteResult>(config, `/api/library/tracks/${encodeURIComponent(trackId)}/genres`, {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export function updateArtistGenres(
  config: SarauConfig,
  artistId: string,
  body: EditGenresRequest,
): Promise<GenreWriteResult> {
  return fetchJson<GenreWriteResult>(config, `/api/library/artists/${encodeURIComponent(artistId)}/genres`, {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export function setGenreParent(
  config: SarauConfig,
  body: { genre: string; parent: string | null; propagate_to_files?: boolean },
): Promise<GenreMutationResponse> {
  return fetchJson<GenreMutationResponse>(config, "/api/library/genres/hierarchy", {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export function renameGenre(
  config: SarauConfig,
  body: { from: string; to: string; expand_ancestors?: boolean },
): Promise<GenreMutationResponse> {
  return fetchJson<GenreMutationResponse>(config, "/api/library/genres/rename", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export function removeGenre(
  config: SarauConfig,
  body: { genre: string; remove_from_files?: boolean },
): Promise<GenreMutationResponse> {
  return fetchJson<GenreMutationResponse>(config, "/api/library/genres/remove", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export function syncGenreHierarchy(config: SarauConfig): Promise<GenreMutationResponse> {
  return fetchJson<GenreMutationResponse>(config, "/api/library/genres/sync", {
    method: "POST",
  });
}

export function buildCoverUrl(config: SarauConfig, coverId: string | null, size = 400): string | null {
  if (!coverId) return null;
  const params = new URLSearchParams({ size: String(size) });
  if (config.authToken) params.set("token", config.authToken);
  return `${config.hubUrl}/api/media/cover/${encodeURIComponent(coverId)}?${params.toString()}`;
}

export function buildStreamUrl(config: SarauConfig, trackId: string): string {
  const params = new URLSearchParams();
  if (config.authToken) params.set("token", config.authToken);
  const qs = params.toString();
  return `${config.hubUrl}/api/media/stream/${encodeURIComponent(trackId)}${qs ? `?${qs}` : ""}`;
}

export function buildWsUrl(config: SarauConfig): string {
  const base = config.hubUrl.replace(/^http:\/\//i, "ws://").replace(/^https:\/\//i, "wss://");
  const params = new URLSearchParams();
  if (config.authToken) params.set("token", config.authToken);
  const qs = params.toString();
  return `${base}/api/ws${qs ? `?${qs}` : ""}`;
}

export function getIpodSelection(config: SarauConfig): Promise<IpodSyncSelection> {
  return fetchJson<IpodSyncSelection>(config, "/api/ipod/selection");
}

export function saveIpodSelection(
  config: SarauConfig,
  selection: IpodSyncSelection,
): Promise<IpodSyncSelection> {
  return fetchJson<IpodSyncSelection>(config, "/api/ipod/selection", {
    method: "PUT",
    body: JSON.stringify(selection),
  });
}

export function resolveIpodSelection(
  config: SarauConfig,
  payload: { selection?: IpodSyncSelection; budget_bytes?: number },
): Promise<IpodResolveResponse> {
  return fetchJson<IpodResolveResponse>(config, "/api/ipod/resolve", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function getPortableProfiles(config: SarauConfig): Promise<PortableProfilesState> {
  return fetchJson<PortableProfilesState>(config, "/api/portable/profiles");
}

export function savePortableProfiles(
  config: SarauConfig,
  state: PortableProfilesState,
): Promise<PortableProfilesState> {
  return fetchJson<PortableProfilesState>(config, "/api/portable/profiles", {
    method: "PUT",
    body: JSON.stringify(state),
  });
}

export function resolvePortableProfile(
  config: SarauConfig,
  payload: { profile_id?: string; profile?: PortableProfile; budget_bytes?: number },
): Promise<IpodResolveResponse> {
  return fetchJson<IpodResolveResponse>(config, "/api/portable/resolve", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function getPortableAlbumDevices(
  config: SarauConfig,
): Promise<PortableAlbumDevicesResponse> {
  return fetchJson<PortableAlbumDevicesResponse>(config, "/api/portable/album-devices");
}

export function reportPortableSyncedAlbums(
  config: SarauConfig,
  profileId: string,
  albumIds: string[],
): Promise<PortableProfilesState> {
  return fetchJson<PortableProfilesState>(
    config,
    `/api/portable/profiles/${encodeURIComponent(profileId)}/synced`,
    {
      method: "PUT",
      body: JSON.stringify({ album_ids: albumIds }),
    },
  );
}

export function importRockboxScrobbles(
  config: SarauConfig,
  payload: {
    entries: RockboxScrobbleEntry[];
    device_name?: string;
    forward_to_navidrome?: boolean;
  },
): Promise<ImportScrobblesResponse> {
  return fetchJson<ImportScrobblesResponse>(config, "/api/stats/import-scrobbles", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}
