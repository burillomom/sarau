import { create } from "zustand";
import type {
  ClientCommand,
  DownloadJob,
  IpodSyncSelection,
  PartyStatus,
  Playlist,
  RepeatMode,
  RockboxDevice,
  ServerMessage,
  SessionSnapshot,
  SleepTimer,
  Track,
  WeatherCurrentResponse,
} from "../types/protocol";
import {
  buildCoverUrl,
  checkHealth,
  getCurrentWeather,
  getDownloads,
  getIpodSelection,
  getPlaylists,
  requestAlbumDownload as apiRequestAlbumDownload,
  saveIpodSelection,
  setStarred as apiSetStarred,
  type RequestDownloadPayload,
} from "../lib/api";
import { AudioEngine } from "../lib/audioEngine";
import { applyAmbientFromCover } from "../lib/colorExtract";
import { ConnectClient, type ConnectionState } from "../lib/connect";
import {
  applyTint,
  isTauriEnvironment,
  loadConfig,
  saveConfig,
  type AccentTint,
  type SarauConfig,
} from "../lib/config";
import {
  broadcastIslandState,
  configureIsland,
  focusMainWindow,
  ipodListDevices,
  tauriListen,
  updateOsMediaMetadata,
  updateOsPlaybackState,
  type MediaControlEventPayload,
} from "../lib/tauriBridge";

const EMPTY_IPOD_SELECTION: IpodSyncSelection = {
  album_ids: [],
  artist_ids: [],
  genres: [],
  playlist_ids: [],
  top_artists_count: 10,
  excluded_artist_ids: [],
  excluded_album_ids: [],
  auto_playlists: false,
  smart_fill_enabled: false,
  delete_unselected: false,
  reserve_free_mb: 1024,
  artwork_max_px: 300,
  strip_heavy_embedded_art: true,
  rockbox_tint: "brass",
};

export type AppView =
  | { name: "home" }
  | { name: "albums" }
  | { name: "album"; id: string }
  | { name: "artists" }
  | { name: "artist"; id: string }
  | { name: "genres" }
  | { name: "genre"; genre: string }
  | { name: "playlists" }
  | { name: "playlist"; id: string }
  | { name: "favorites" }
  | { name: "stats" }
  | { name: "ipod" }
  | { name: "downloads" }
  | { name: "search"; query?: string };

interface SarauState {
  config: SarauConfig;
  connection: ConnectionState;
  snapshot: SessionSnapshot | null;
  positionMs: number;
  playlists: Playlist[];
  weather: WeatherCurrentResponse | null;
  view: AppView;
  history: AppView[];
  queueOpen: boolean;
  devicePickerOpen: boolean;
  nowPlayingOpen: boolean;
  setupOpen: boolean;
  partyOpen: boolean;
  partyStatus: PartyStatus | null;
  slskdEnabled: boolean;
  tagEditingEnabled: boolean;
  downloadJobs: DownloadJob[];
  ipodSelection: IpodSyncSelection;
  ipodDevices: RockboxDevice[];
  ipodCustomPath: string;
  errorToast: string | null;

  init: () => void;
  destroy: () => void;
  updateConfig: (next: SarauConfig) => void;
  setTint: (tint: AccentTint) => void;
  navigate: (view: AppView) => void;
  goBack: () => void;
  setQueueOpen: (open: boolean) => void;
  setDevicePickerOpen: (open: boolean) => void;
  setNowPlayingOpen: (open: boolean) => void;
  setSetupOpen: (open: boolean) => void;
  setPartyOpen: (open: boolean) => void;
  setPartyStatus: (status: PartyStatus | null) => void;
  dismissToast: () => void;
  refreshPlaylists: () => Promise<void>;
  refreshWeather: () => Promise<void>;
  refreshDownloads: () => Promise<void>;
  refreshIpodSelection: () => Promise<void>;
  refreshIpodDevices: () => Promise<void>;
  setIpodCustomPath: (path: string) => void;
  updateIpodSelection: (next: IpodSyncSelection) => Promise<void>;
  toggleIpodAlbum: (albumId: string) => Promise<void>;
  toggleIpodArtist: (artistId: string) => Promise<void>;
  toggleIpodGenre: (genre: string) => Promise<void>;
  toggleIpodPlaylist: (playlistId: string) => Promise<void>;
  toggleExcludeIpodArtist: (artistId: string) => Promise<void>;
  requestAlbumDownload: (payload: RequestDownloadPayload) => Promise<DownloadJob | null>;

  sendCommand: (command: ClientCommand) => void;
  playTracks: (tracks: Track[], startIndex: number) => void;
  togglePlayPause: () => void;
  nextTrack: () => void;
  previousTrack: () => void;
  seekTo: (positionMs: number) => void;
  setVolume: (volume: number) => void;
  cycleRepeat: () => void;
  toggleShuffle: () => void;
  toggleRadio: () => void;
  setSleepTimer: (timer: SleepTimer | null) => void;
  handoffTo: (deviceId: string) => void;
  toggleStar: (id: string, current: boolean) => Promise<boolean>;
}

let connectClient: ConnectClient | null = null;
let audioEngine: AudioEngine | null = null;
let clockTimer: number | null = null;
let lastCoverId: string | null = null;
let lastOsTrackId: string | null = null;
let toastTimer: number | null = null;
let unlistenMedia: (() => void) | null = null;
let unlistenIsland: (() => void) | null = null;
let lastIslandPushMs = 0;
let downloadsTimer: number | null = null;
let ipodTimer: number | null = null;
let weatherTimer: number | null = null;
let visibilityHandler: (() => void) | null = null;
let lastWeatherFetchMs = 0;
const WEATHER_REFRESH_MS = 15 * 60 * 1000;

function showToast(set: (partial: Partial<SarauState>) => void, message: string): void {
  if (toastTimer !== null) window.clearTimeout(toastTimer);
  set({ errorToast: message });
  toastTimer = window.setTimeout(() => {
    set({ errorToast: null });
    toastTimer = null;
  }, 4500);
}

function estimatePosition(snapshot: SessionSnapshot): number {
  const current =
    snapshot.current_index !== null ? snapshot.queue[snapshot.current_index] : undefined;
  const maxDur = current?.duration_ms ?? Number.MAX_SAFE_INTEGER;
  if (snapshot.status !== "playing") {
    return Math.min(snapshot.position_ms, maxDur);
  }
  const elapsed = Math.max(0, Date.now() - snapshot.updated_at_ms);
  return Math.min(snapshot.position_ms + elapsed, maxDur);
}

function syncAmbientAndMeta(config: SarauConfig, snapshot: SessionSnapshot, posMs: number): void {
  const track =
    snapshot.current_index !== null ? (snapshot.queue[snapshot.current_index] ?? null) : null;
  const playing = snapshot.status === "playing";
  audioEngine?.syncUpcoming(snapshot);
  audioEngine?.syncRemoteMetadata(track, playing);
  const coverId = track?.cover_art_id ?? null;
  const coverUrl = buildCoverUrl(config, coverId, 256);
  if (coverId !== lastCoverId) {
    lastCoverId = coverId;
    applyAmbientFromCover(buildCoverUrl(config, coverId, 160));
  }
  if (track && track.id !== lastOsTrackId) {
    lastOsTrackId = track.id;
    updateOsMediaMetadata({
      title: track.title,
      artist: track.artist,
      album: track.album,
      coverUrl,
      durationMs: track.duration_ms,
    });
  }
  updateOsPlaybackState(playing, posMs);

  const activeDevice = snapshot.devices.find((d) => d.id === snapshot.active_device_id);
  broadcastIslandState({
    title: track?.title ?? "Sarau",
    artist: track?.artist ?? "",
    album: track?.album ?? "",
    coverUrl,
    deviceName: activeDevice?.name ?? "",
    playing,
    hasTrack: Boolean(track),
    positionMs: posMs,
    durationMs: track?.duration_ms ?? 0,
    tint: config.tint,
  });
}

export const useSarauStore = create<SarauState>((set, get) => ({
  config: loadConfig(),
  connection: "connecting",
  snapshot: null,
  positionMs: 0,
  playlists: [],
  weather: null,
  view: { name: "home" },
  history: [],
  queueOpen: false,
  devicePickerOpen: false,
  nowPlayingOpen: false,
  setupOpen: false,
  partyOpen: false,
  partyStatus: null,
  slskdEnabled: false,
  tagEditingEnabled: false,
  downloadJobs: [],
  ipodSelection: EMPTY_IPOD_SELECTION,
  ipodDevices: [],
  ipodCustomPath: "",
  errorToast: null,

  init: () => {
    if (connectClient) return;
    const config = loadConfig();
    applyTint(config.tint);
    configureIsland(config.islandPosition, config.islandVisibility);
    set({ config });

    void tauriListen<MediaControlEventPayload>("sarau://media-control", (evt) => {
      switch (evt.action) {
        case "play":
          get().sendCommand({ action: "play" });
          break;
        case "pause":
        case "stop":
          get().sendCommand({ action: "pause" });
          break;
        case "toggle":
          get().togglePlayPause();
          break;
        case "next":
          get().nextTrack();
          break;
        case "previous":
          get().previousTrack();
          break;
        case "seek":
          if (typeof evt.position_ms === "number") get().seekTo(evt.position_ms);
          break;
      }
    }).then((fn) => {
      unlistenMedia = fn;
    });

    void tauriListen<{ action: string; position_ms?: number }>("sarau://island-command", (evt) => {
      switch (evt.action) {
        case "toggle_play_pause":
          get().togglePlayPause();
          break;
        case "next":
          get().nextTrack();
          break;
        case "previous":
          get().previousTrack();
          break;
        case "seek":
          if (typeof evt.position_ms === "number") get().seekTo(evt.position_ms);
          break;
        case "focus_main":
          focusMainWindow();
          break;
      }
    }).then((fn) => {
      unlistenIsland = fn;
    });

    audioEngine = new AudioEngine(config, {
      onProgress: (trackId, positionMs) => {
        connectClient?.send({ type: "progress", track_id: trackId, position_ms: positionMs });
      },
      onTrackEnded: () => {
        get().sendCommand({ action: "next", auto_advance: true });
      },
      onMediaPlay: () => get().sendCommand({ action: "play" }),
      onMediaPause: () => get().sendCommand({ action: "pause" }),
      onMediaNext: () => get().sendCommand({ action: "next", auto_advance: false }),
      onMediaPrevious: () => get().sendCommand({ action: "previous" }),
      onMediaSeek: (pos) => get().seekTo(pos),
      onPlaybackError: (msg) => showToast(set, msg),
    });

    const handleMessage = (msg: ServerMessage) => {
      switch (msg.type) {
        case "welcome":
        case "state": {
          const prev = get().snapshot;
          if (msg.type === "state" && prev && msg.snapshot.revision < prev.revision) {
            return;
          }
          const nextPos = estimatePosition(msg.snapshot);
          set({
            snapshot: msg.snapshot,
            positionMs: nextPos,
          });
          syncAmbientAndMeta(get().config, msg.snapshot, nextPos);
          break;
        }
        case "directive": {
          audioEngine?.applyDirective(msg.directive);
          break;
        }
        case "error": {
          showToast(set, msg.message);
          break;
        }
        case "pong":
          break;
      }
    };

    connectClient = new ConnectClient(config, {
      onStateChange: (state) => {
        set({ connection: state });
        if (state === "connected") {
          void get().refreshPlaylists();
          void get().refreshWeather();
          void get().refreshDownloads();
          void get().refreshIpodSelection();
          void get().refreshIpodDevices();
          void checkHealth(get().config.hubUrl)
            .then((h) => set({ tagEditingEnabled: Boolean(h.tag_editing_enabled) }))
            .catch(() => {});
        }
      },
      onMessage: handleMessage,
    });
    connectClient.start();

    clockTimer = window.setInterval(() => {
      const snap = get().snapshot;
      if (!snap || snap.status !== "playing") return;
      const isMe = snap.active_device_id === get().config.deviceId;
      let nextPos = estimatePosition(snap);
      if (isMe && audioEngine) {
        const localPos = audioEngine.currentPositionMs();
        if (localPos > 0) {
          nextPos = localPos;
        }
      }
      set({ positionMs: nextPos });

      // Update floating island progress bar smoothly (~1 Hz).
      const now = Date.now();
      if (now - lastIslandPushMs >= 1000) {
        lastIslandPushMs = now;
        const cfg = get().config;
        const track =
          snap.current_index !== null ? (snap.queue[snap.current_index] ?? null) : null;
        const activeDevice = snap.devices.find((d) => d.id === snap.active_device_id);
        broadcastIslandState({
          title: track?.title ?? "Sarau",
          artist: track?.artist ?? "",
          album: track?.album ?? "",
          coverUrl: buildCoverUrl(cfg, track?.cover_art_id ?? null, 256),
          deviceName: activeDevice?.name ?? "",
          playing: true,
          hasTrack: Boolean(track),
          positionMs: nextPos,
          durationMs: track?.duration_ms ?? 0,
          tint: cfg.tint,
        });
      }
    }, 250);

    weatherTimer = window.setInterval(() => {
      void get().refreshWeather();
    }, WEATHER_REFRESH_MS);
    if (isTauriEnvironment()) {
      void get().refreshIpodDevices();
      ipodTimer = window.setInterval(() => {
        void get().refreshIpodDevices();
      }, 8000);
    }
    visibilityHandler = () => {
      if (
        document.visibilityState === "visible" &&
        Date.now() - lastWeatherFetchMs >= WEATHER_REFRESH_MS
      ) {
        void get().refreshWeather();
      }
    };
    document.addEventListener("visibilitychange", visibilityHandler);
  },

  destroy: () => {
    if (clockTimer !== null) {
      window.clearInterval(clockTimer);
      clockTimer = null;
    }
    if (weatherTimer !== null) {
      window.clearInterval(weatherTimer);
      weatherTimer = null;
    }
    if (visibilityHandler) {
      document.removeEventListener("visibilitychange", visibilityHandler);
      visibilityHandler = null;
    }
    if (toastTimer !== null) {
      window.clearTimeout(toastTimer);
      toastTimer = null;
    }
    if (downloadsTimer !== null) {
      window.clearTimeout(downloadsTimer);
      downloadsTimer = null;
    }
    if (ipodTimer !== null) {
      window.clearInterval(ipodTimer);
      ipodTimer = null;
    }
    unlistenMedia?.();
    unlistenMedia = null;
    unlistenIsland?.();
    unlistenIsland = null;
    connectClient?.stop();
    connectClient = null;
    audioEngine?.destroy();
    audioEngine = null;
  },

  updateConfig: (next) => {
    const saved = saveConfig(next);
    applyTint(saved.tint);
    configureIsland(saved.islandPosition, saved.islandVisibility);
    set({ config: saved, setupOpen: false, snapshot: null, positionMs: 0 });
    lastCoverId = null;
    lastOsTrackId = null;
    audioEngine?.updateConfig(saved);
    connectClient?.stop();

    const handleMessage = (msg: ServerMessage) => {
      if (msg.type === "welcome" || msg.type === "state") {
        const prev = get().snapshot;
        if (msg.type === "state" && prev && msg.snapshot.revision < prev.revision) return;
        const nextPos = estimatePosition(msg.snapshot);
        set({ snapshot: msg.snapshot, positionMs: nextPos });
        syncAmbientAndMeta(get().config, msg.snapshot, nextPos);
      } else if (msg.type === "directive") {
        audioEngine?.applyDirective(msg.directive);
      } else if (msg.type === "error") {
        showToast(set, msg.message);
      }
    };

    connectClient = new ConnectClient(saved, {
      onStateChange: (state) => {
        set({ connection: state });
        if (state === "connected") {
          void get().refreshPlaylists();
          void get().refreshWeather();
          void get().refreshDownloads();
          void get().refreshIpodSelection();
          void get().refreshIpodDevices();
          void checkHealth(get().config.hubUrl)
            .then((h) => set({ tagEditingEnabled: Boolean(h.tag_editing_enabled) }))
            .catch(() => {});
        }
      },
      onMessage: handleMessage,
    });
    connectClient.start();
  },

  setTint: (tint) => {
    applyTint(tint);
    const saved = saveConfig({ ...get().config, tint });
    set({ config: saved });
  },

  navigate: (view) => {
    const current = get().view;
    set((state) => ({
      view,
      history: [...state.history.slice(-19), current],
      nowPlayingOpen: false,
    }));
  },

  goBack: () => {
    const history = get().history;
    if (history.length === 0) {
      set({ view: { name: "home" } });
      return;
    }
    const prev = history[history.length - 1];
    set({ view: prev, history: history.slice(0, -1) });
  },

  setQueueOpen: (open) => set({ queueOpen: open, devicePickerOpen: false }),
  setDevicePickerOpen: (open) => set({ devicePickerOpen: open, queueOpen: false }),
  setNowPlayingOpen: (open) => set({ nowPlayingOpen: open, devicePickerOpen: false }),
  setSetupOpen: (open) => set({ setupOpen: open }),
  setPartyOpen: (open) => set({ partyOpen: open }),
  setPartyStatus: (partyStatus) => set({ partyStatus }),
  dismissToast: () => set({ errorToast: null }),

  refreshPlaylists: async () => {
    try {
      const list = await getPlaylists(get().config);
      set({ playlists: list });
    } catch {
      // ignore until connected / configured
    }
  },

  refreshWeather: async () => {
    try {
      const data = await getCurrentWeather(get().config);
      lastWeatherFetchMs = Date.now();
      set({ weather: data });
    } catch {
      // weather is optional
    }
  },

  refreshDownloads: async () => {
    try {
      const data = await getDownloads(get().config);
      set({ slskdEnabled: data.enabled, downloadJobs: data.jobs });
      if (downloadsTimer !== null) {
        window.clearTimeout(downloadsTimer);
        downloadsTimer = null;
      }
      if (data.active_count > 0) {
        downloadsTimer = window.setTimeout(() => {
          void get().refreshDownloads();
        }, 3000);
      }
    } catch {
      // slskd is optional
    }
  },

  requestAlbumDownload: async (payload) => {
    try {
      const job = await apiRequestAlbumDownload(get().config, payload);
      set((s) => ({
        downloadJobs: [job, ...s.downloadJobs.filter((j) => j.id !== job.id)],
      }));
      void get().refreshDownloads();
      return job;
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao iniciar download.");
      return null;
    }
  },

  refreshIpodSelection: async () => {
    try {
      const sel = await getIpodSelection(get().config);
      set({ ipodSelection: sel });
    } catch {
      // non-fatal when offline or connecting to older Hub
    }
  },

  refreshIpodDevices: async () => {
    if (!isTauriEnvironment()) return;
    try {
      const cp = get().ipodCustomPath.trim() || null;
      const list = await ipodListDevices(cp);
      set({ ipodDevices: list });
    } catch {
      // non-fatal
    }
  },

  setIpodCustomPath: (path) => {
    set({ ipodCustomPath: path });
    void get().refreshIpodDevices();
  },

  updateIpodSelection: async (next) => {
    set({ ipodSelection: next });
    try {
      const saved = await saveIpodSelection(get().config, next);
      set({ ipodSelection: saved });
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao salvar seleção do iPod.");
    }
  },

  toggleIpodAlbum: async (albumId) => {
    const cur = get().ipodSelection;
    const exists = cur.album_ids.includes(albumId);
    const next: IpodSyncSelection = {
      ...cur,
      album_ids: exists
        ? cur.album_ids.filter((id) => id !== albumId)
        : [...cur.album_ids, albumId],
    };
    await get().updateIpodSelection(next);
  },

  toggleIpodArtist: async (artistId) => {
    const cur = get().ipodSelection;
    const exists = cur.artist_ids.includes(artistId);
    const next: IpodSyncSelection = {
      ...cur,
      artist_ids: exists
        ? cur.artist_ids.filter((id) => id !== artistId)
        : [...cur.artist_ids, artistId],
    };
    await get().updateIpodSelection(next);
  },

  toggleIpodGenre: async (genre) => {
    const cur = get().ipodSelection;
    const key = genre.trim().toLowerCase();
    const exists = cur.genres.some((g) => g.trim().toLowerCase() === key);
    const next: IpodSyncSelection = {
      ...cur,
      genres: exists
        ? cur.genres.filter((g) => g.trim().toLowerCase() !== key)
        : [...cur.genres, genre.trim()],
    };
    await get().updateIpodSelection(next);
  },

  toggleIpodPlaylist: async (playlistId) => {
    const cur = get().ipodSelection;
    const exists = cur.playlist_ids.includes(playlistId);
    const next: IpodSyncSelection = {
      ...cur,
      playlist_ids: exists
        ? cur.playlist_ids.filter((id) => id !== playlistId)
        : [...cur.playlist_ids, playlistId],
    };
    await get().updateIpodSelection(next);
  },

  toggleExcludeIpodArtist: async (artistId) => {
    const cur = get().ipodSelection;
    const exists = cur.excluded_artist_ids.includes(artistId);
    const next: IpodSyncSelection = {
      ...cur,
      excluded_artist_ids: exists
        ? cur.excluded_artist_ids.filter((id) => id !== artistId)
        : [...cur.excluded_artist_ids, artistId],
    };
    await get().updateIpodSelection(next);
  },

  sendCommand: (command) => {
    const sent = connectClient?.send({ type: "command", command });
    if (!sent) {
      showToast(set, "Sem conexão com o Hub. Verifique as configurações de servidor.");
    }
  },

  playTracks: (tracks, startIndex) => {
    if (tracks.length === 0) return;
    const snap = get().snapshot;
    const target = snap?.active_device_id ?? get().config.deviceId;
    get().sendCommand({
      action: "set_queue_and_play",
      tracks,
      start_index: startIndex,
      target_device_id: target,
    });
  },

  togglePlayPause: () => get().sendCommand({ action: "toggle_play_pause" }),
  nextTrack: () => get().sendCommand({ action: "next", auto_advance: false }),
  previousTrack: () => get().sendCommand({ action: "previous" }),

  seekTo: (positionMs) => {
    set({ positionMs });
    get().sendCommand({ action: "seek", position_ms: Math.max(0, Math.floor(positionMs)) });
  },

  setVolume: (volume) => {
    get().sendCommand({ action: "set_volume", volume: Math.max(0, Math.min(100, Math.round(volume))) });
  },

  cycleRepeat: () => {
    const curr: RepeatMode = get().snapshot?.repeat ?? "off";
    const next: RepeatMode = curr === "off" ? "all" : curr === "all" ? "one" : "off";
    get().sendCommand({ action: "set_repeat", repeat: next });
  },

  toggleShuffle: () => {
    const curr = get().snapshot?.shuffle ?? false;
    get().sendCommand({ action: "set_shuffle", enabled: !curr });
  },

  toggleRadio: () => {
    const curr = get().snapshot?.radio_enabled ?? false;
    get().sendCommand({ action: "set_radio", enabled: !curr });
  },

  setSleepTimer: (timer) => {
    get().sendCommand({ action: "set_sleep_timer", timer });
  },

  handoffTo: (deviceId) => {
    get().sendCommand({ action: "handoff", target_device_id: deviceId });
    set({ devicePickerOpen: false });
  },

  toggleStar: async (id, current) => {
    const next = !current;
    try {
      await apiSetStarred(get().config, id, next);
      return next;
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao atualizar favorito.");
      return current;
    }
  },
}));

export function getAudioFrequencyBands(count = 32): Float32Array | null {
  return audioEngine?.getFrequencyBands(count) ?? null;
}
