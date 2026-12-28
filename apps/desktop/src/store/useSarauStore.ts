import { create } from "zustand";
import type {
  ClientCommand,
  DownloadJob,
  IpodSyncSelection,
  PartyStatus,
  Playlist,
  PortableAlbumBadge,
  PortableDevicePreset,
  PortableProfile,
  PortableProfilesState,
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
  getPortableAlbumDevices,
  getPortableProfiles,
  requestAlbumDownload as apiRequestAlbumDownload,
  saveIpodSelection,
  savePortableProfiles,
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
import {
  deviceMatchesPortableProfile,
  scanAndReconcilePortableDevice,
  type DeviceScanResult,
} from "../lib/portableScan";

const autoScannedKeys = new Set<string>();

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

function defaultPortableProfiles(): PortableProfilesState {
  return {
    active_profile_id: "ipod-rockbox",
    profiles: [
      {
        id: "ipod-rockbox",
        name: "iPod 5.5G (Rockbox)",
        preset: "ipod_rockbox",
        mount_hint: "IPOD",
        music_subdir: "Music",
        audio_mode: "raw",
        artwork_mode: "folder_baseline",
        sanitize_tags: false,
        collapse_genres: false,
        selection: { ...EMPTY_IPOD_SELECTION },
      },
      {
        id: "echo-mini",
        name: "FiiO Echo Mini",
        preset: "echo_mini",
        mount_hint: "ECHO",
        music_subdir: "Music",
        audio_mode: "raw",
        artwork_mode: "embed_baseline",
        sanitize_tags: true,
        collapse_genres: true,
        selection: {
          ...EMPTY_IPOD_SELECTION,
          top_artists_count: 5,
          reserve_free_mb: 512,
          artwork_max_px: 500,
        },
      },
      {
        id: "sony-walkman",
        name: "Sony Walkman USB",
        preset: "sony_walkman",
        mount_hint: "WALKMAN",
        music_subdir: "MUSIC",
        audio_mode: "mp3320",
        artwork_mode: "none",
        sanitize_tags: true,
        collapse_genres: true,
        selection: {
          ...EMPTY_IPOD_SELECTION,
          top_artists_count: 0,
          reserve_free_mb: 128,
          artwork_max_px: 200,
        },
      },
    ],
  };
}

function getActiveProfileFromState(state: PortableProfilesState): PortableProfile {
  return (
    state.profiles.find((p) => p.id === state.active_profile_id) ??
    state.profiles[0] ??
    defaultPortableProfiles().profiles[0]
  );
}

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
  portableProfiles: PortableProfilesState;
  portableAlbumDevices: Record<string, PortableAlbumBadge[]>;
  portableDeviceScans: Record<string, DeviceScanResult>;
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
  refreshPortableProfiles: () => Promise<void>;
  refreshPortableAlbumDevices: () => Promise<void>;
  setPortableDeviceScan: (profileId: string, scan: DeviceScanResult | null) => void;
  refreshIpodSelection: () => Promise<void>;
  refreshIpodDevices: () => Promise<void>;
  setIpodCustomPath: (path: string) => void;
  setActivePortableProfile: (profileId: string) => Promise<void>;
  updateActivePortableProfile: (patch: Partial<Omit<PortableProfile, "id">>) => Promise<void>;
  createPortableProfile: (name: string, preset?: PortableDevicePreset) => Promise<void>;
  deletePortableProfile: (profileId: string) => Promise<void>;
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
  setVolume: (volume: number, opts?: { localOnly?: boolean }) => void;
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
  portableProfiles: defaultPortableProfiles(),
  portableAlbumDevices: {},
  portableDeviceScans: {},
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

  refreshPortableAlbumDevices: async () => {
    try {
      const resp = await getPortableAlbumDevices(get().config);
      set({ portableAlbumDevices: resp.albums ?? {} });
    } catch {
      // non-fatal when offline or connecting to older Hub
    }
  },

  refreshPortableProfiles: async () => {
    try {
      const state = await getPortableProfiles(get().config);
      const active = getActiveProfileFromState(state);
      set({ portableProfiles: state, ipodSelection: active.selection });
      void get().refreshPortableAlbumDevices();
    } catch {
      try {
        const sel = await getIpodSelection(get().config);
        set((s) => {
          const profiles = s.portableProfiles.profiles.map((p) =>
            p.id === "ipod-rockbox" ? { ...p, selection: sel } : p,
          );
          const nextState = { ...s.portableProfiles, profiles };
          const active = getActiveProfileFromState(nextState);
          return { portableProfiles: nextState, ipodSelection: active.selection };
        });
      } catch {
        // non-fatal when offline or connecting to older Hub
      }
    }
  },

  refreshIpodSelection: async () => {
    await get().refreshPortableProfiles();
  },

  setPortableDeviceScan: (profileId, scan) => {
    set((s) => {
      const next = { ...s.portableDeviceScans };
      if (scan) next[profileId] = scan;
      else delete next[profileId];
      return { portableDeviceScans: next };
    });
  },

  refreshIpodDevices: async () => {
    if (!isTauriEnvironment()) return;
    try {
      const cp = get().ipodCustomPath.trim() || null;
      const list = await ipodListDevices(cp);
      set({ ipodDevices: list });

      // Automatically reconcile newly plugged-in portable devices so badges light up everywhere.
      const { portableProfiles, config } = get();
      for (const dev of list) {
        const matchedProfile = portableProfiles.profiles.find((p) =>
          deviceMatchesPortableProfile(dev, p),
        );
        if (!matchedProfile) continue;
        const key = `${matchedProfile.id}::${dev.mount_path}`;
        if (autoScannedKeys.has(key)) continue;
        autoScannedKeys.add(key);
        void scanAndReconcilePortableDevice(config, matchedProfile, dev.mount_path)
          .then((result) => {
            get().setPortableDeviceScan(matchedProfile.id, result);
            void get().refreshPortableProfiles();
            void get().refreshPortableAlbumDevices();
          })
          .catch(() => {
            autoScannedKeys.delete(key);
          });
      }
    } catch {
      // non-fatal
    }
  },

  setIpodCustomPath: (path) => {
    set({ ipodCustomPath: path });
    void get().refreshIpodDevices();
  },

  setActivePortableProfile: async (profileId) => {
    const cur = get().portableProfiles;
    const target = cur.profiles.find((p) => p.id === profileId);
    if (!target || cur.active_profile_id === profileId) return;
    const nextState: PortableProfilesState = { ...cur, active_profile_id: profileId };
    set({ portableProfiles: nextState, ipodSelection: target.selection });
    try {
      const saved = await savePortableProfiles(get().config, nextState);
      const active = getActiveProfileFromState(saved);
      set({ portableProfiles: saved, ipodSelection: active.selection });
      void get().refreshPortableAlbumDevices();
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao trocar perfil portátil.");
    }
  },

  updateActivePortableProfile: async (patch) => {
    const cur = get().portableProfiles;
    const activeId = cur.active_profile_id;
    const profiles = cur.profiles.map((p) => (p.id === activeId ? { ...p, ...patch } : p));
    const nextState: PortableProfilesState = { ...cur, profiles };
    const active = getActiveProfileFromState(nextState);
    set({ portableProfiles: nextState, ipodSelection: active.selection });
    try {
      const saved = await savePortableProfiles(get().config, nextState);
      const savedActive = getActiveProfileFromState(saved);
      set({ portableProfiles: saved, ipodSelection: savedActive.selection });
      void get().refreshPortableAlbumDevices();
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao salvar perfil portátil.");
    }
  },

  createPortableProfile: async (name, preset = "generic_dap") => {
    const trimmed = name.trim();
    if (!trimmed) return;
    const slug =
      trimmed
        .toLowerCase()
        .replace(/[^a-z0-9]+/g, "-")
        .replace(/^-+|-+$/g, "")
        .slice(0, 28) || "dap";
    const id = `${slug}-${Date.now().toString(36).slice(-4)}`;
    const isEcho = preset === "echo_mini";
    const isSony = preset === "sony_walkman";
    const newProfile: PortableProfile = {
      id,
      name: trimmed,
      preset,
      mount_hint: "",
      music_subdir: isSony ? "MUSIC" : "Music",
      audio_mode: isSony ? "mp3320" : "raw",
      artwork_mode: isSony ? "none" : isEcho ? "embed_baseline" : "folder_baseline",
      sanitize_tags: isEcho || isSony,
      collapse_genres: isEcho || isSony,
      selection: {
        ...EMPTY_IPOD_SELECTION,
        top_artists_count: isSony ? 0 : 5,
        reserve_free_mb: isSony ? 128 : 512,
        artwork_max_px: isEcho ? 500 : isSony ? 200 : 300,
      },
    };
    const cur = get().portableProfiles;
    const nextState: PortableProfilesState = {
      active_profile_id: id,
      profiles: [...cur.profiles, newProfile],
    };
    set({ portableProfiles: nextState, ipodSelection: newProfile.selection });
    try {
      const saved = await savePortableProfiles(get().config, nextState);
      const savedActive = getActiveProfileFromState(saved);
      set({ portableProfiles: saved, ipodSelection: savedActive.selection });
      void get().refreshPortableAlbumDevices();
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao criar perfil portátil.");
    }
  },

  deletePortableProfile: async (profileId) => {
    const builtIn = new Set(["ipod-rockbox", "echo-mini", "sony-walkman"]);
    if (builtIn.has(profileId)) return;
    const cur = get().portableProfiles;
    const remaining = cur.profiles.filter((p) => p.id !== profileId);
    if (remaining.length === 0) return;
    const nextActiveId =
      cur.active_profile_id === profileId ? remaining[0].id : cur.active_profile_id;
    const nextState: PortableProfilesState = {
      active_profile_id: nextActiveId,
      profiles: remaining,
    };
    const nextActive = getActiveProfileFromState(nextState);
    set({ portableProfiles: nextState, ipodSelection: nextActive.selection });
    try {
      const saved = await savePortableProfiles(get().config, nextState);
      const savedActive = getActiveProfileFromState(saved);
      set({ portableProfiles: saved, ipodSelection: savedActive.selection });
      void get().refreshPortableAlbumDevices();
    } catch (err) {
      showToast(set, err instanceof Error ? err.message : "Erro ao remover perfil portátil.");
    }
  },

  updateIpodSelection: async (next) => {
    const cur = get().portableProfiles;
    const profiles = cur.profiles.map((p) =>
      p.id === cur.active_profile_id ? { ...p, selection: next } : p,
    );
    const nextState: PortableProfilesState = { ...cur, profiles };
    set({ portableProfiles: nextState, ipodSelection: next });
    try {
      const saved = await savePortableProfiles(get().config, nextState);
      const savedActive = getActiveProfileFromState(saved);
      set({ portableProfiles: saved, ipodSelection: savedActive.selection });
      void get().refreshPortableAlbumDevices();
    } catch {
      try {
        const savedSel = await saveIpodSelection(get().config, next);
        set({ ipodSelection: savedSel });
      } catch (err) {
        showToast(set, err instanceof Error ? err.message : "Erro ao salvar seleção do portátil.");
      }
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

  setVolume: (volume, opts) => {
    const v = Math.max(0, Math.min(100, Math.round(volume)));
    audioEngine?.setVolume(v);
    const snap = get().snapshot;
    if (snap && snap.volume !== v) {
      set({ snapshot: { ...snap, volume: v } });
    }
    if (!opts?.localOnly) {
      get().sendCommand({ action: "set_volume", volume: v });
    }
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
