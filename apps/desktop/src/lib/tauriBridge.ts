import { isTauriEnvironment, type IslandPosition, type IslandVisibility } from "./config";
import type {
  ArtworkOptimizeResult,
  IpodAlbumInspection,
  IpodJunkReport,
  IpodPlannedPlaylist,
  IpodPlannedTrack,
  IpodSyncPlan,
  IpodSyncReport,
  ParsedScrobbleLog,
  PortableAlbumFile,
  PortableBulkDeleteReport,
  PortableScannedAlbum,
  RockboxDevice,
  RockboxTint,
  ThemeInstallResult,
} from "../types/protocol";

export interface IslandStatePayload {
  title: string;
  artist: string;
  album: string;
  coverUrl: string | null;
  deviceName: string;
  playing: boolean;
  hasTrack: boolean;
  positionMs: number;
  durationMs: number;
  tint: string;
  dynamicAccentHex?: string | null;
  position?: string | null;
}

export interface MediaControlEventPayload {
  action: "play" | "pause" | "toggle" | "next" | "previous" | "stop" | "seek";
  position_ms?: number;
}

interface TauriInternals {
  invoke?: <T = unknown>(cmd: string, args?: Record<string, unknown>) => Promise<T>;
  transformCallback?: (callback: (event: unknown) => void, once?: boolean) => number;
}

function getTauri(): TauriInternals | null {
  if (!isTauriEnvironment()) return null;
  return (window as unknown as { __TAURI_INTERNALS__?: TauriInternals }).__TAURI_INTERNALS__ ?? null;
}

export async function tauriInvoke<T = unknown>(
  cmd: string,
  args?: Record<string, unknown>,
): Promise<T | null> {
  const internals = getTauri();
  if (!internals?.invoke) return null;
  try {
    return await internals.invoke<T>(cmd, args);
  } catch {
    return null;
  }
}

export async function tauriListen<T>(
  eventName: string,
  handler: (payload: T) => void,
): Promise<() => void> {
  const internals = getTauri();
  if (!internals?.invoke || !internals?.transformCallback) {
    return () => undefined;
  }
  const cbId = internals.transformCallback((raw) => {
    const evt = raw as { payload?: T };
    if (evt && "payload" in evt && evt.payload !== undefined) {
      handler(evt.payload);
    }
  });
  let eventId: number | null = null;
  try {
    eventId = await internals.invoke<number>("plugin:event|listen", {
      event: eventName,
      target: { kind: "Any" },
      handler: cbId,
    });
  } catch {
    return () => undefined;
  }
  return () => {
    if (eventId !== null) {
      void tauriInvoke("plugin:event|unlisten", { event: eventName, eventId });
    }
  };
}

export function updateOsMediaMetadata(payload: {
  title: string;
  artist: string;
  album: string;
  coverUrl: string | null;
  durationMs: number;
}): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("update_os_media_metadata", {
    title: payload.title,
    artist: payload.artist,
    album: payload.album,
    coverUrl: payload.coverUrl,
    durationMs: Math.max(0, Math.round(payload.durationMs)),
  });
}

export function updateOsPlaybackState(playing: boolean, positionMs: number): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("update_os_playback_state", {
    playing,
    positionMs: Math.max(0, Math.round(positionMs)),
  });
}

export function configureIsland(position: IslandPosition, visibility: IslandVisibility): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("configure_island", { position, visibility });
}

export function broadcastIslandState(state: IslandStatePayload): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("broadcast_island_state", { state });
}

export function setIslandExpanded(expanded: boolean): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("set_island_expanded", { expanded });
}

export function sendIslandCommand(action: string, positionMs?: number): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("island_command", { action, positionMs: positionMs ?? null });
}

export function focusMainWindow(): void {
  if (!isTauriEnvironment()) return;
  void tauriInvoke("focus_main_window");
}

export async function getInitialIslandState(): Promise<IslandStatePayload | null> {
  return tauriInvoke<IslandStatePayload>("get_island_state");
}

async function tauriInvokeStrict<T>(cmd: string, args?: Record<string, unknown>): Promise<T> {
  const internals = getTauri();
  if (!internals?.invoke) {
    throw new Error("Recurso disponível apenas no aplicativo desktop Sarau.");
  }
  return internals.invoke<T>(cmd, args);
}

export async function ipodListDevices(customPath?: string | null): Promise<RockboxDevice[]> {
  if (!isTauriEnvironment()) return [];
  return (await tauriInvoke<RockboxDevice[]>("ipod_list_devices", {
    customPath: customPath ?? null,
  })) ?? [];
}

export function ipodEjectDevice(mountPath: string): Promise<void> {
  return tauriInvokeStrict<void>("ipod_eject_device", { mountPath });
}

export function ipodInstallTheme(
  mountPath: string,
  tint: RockboxTint,
  activateNow: boolean,
): Promise<ThemeInstallResult> {
  return tauriInvokeStrict<ThemeInstallResult>("ipod_install_theme", {
    mountPath,
    tint,
    activateNow,
  });
}

export function ipodInstallAllThemes(
  mountPath: string,
  activeTint: RockboxTint,
  activateNow: boolean,
): Promise<ThemeInstallResult> {
  return tauriInvokeStrict<ThemeInstallResult>("ipod_install_all_themes", {
    mountPath,
    activeTint,
    activateNow,
  });
}

export function portableInstallEchopodThemes(mountPath: string): Promise<ThemeInstallResult> {
  return tauriInvokeStrict<ThemeInstallResult>("portable_install_echopod_themes", {
    mountPath,
  });
}

export function ipodScanJunk(mountPath: string): Promise<IpodJunkReport> {
  return tauriInvokeStrict<IpodJunkReport>("ipod_scan_junk", { mountPath });
}

export function ipodCleanJunk(mountPath: string): Promise<IpodJunkReport> {
  return tauriInvokeStrict<IpodJunkReport>("ipod_clean_junk", { mountPath });
}

export function ipodExportThemeZip(tint: RockboxTint, destDir?: string | null): Promise<string> {
  return tauriInvokeStrict<string>("ipod_export_theme_zip", {
    tint,
    destDir: destDir ?? null,
  });
}

export function ipodConfigureRockbox(
  mountPath: string,
  enableScrobbler: boolean,
  enableTagcacheAutoupdate: boolean,
): Promise<void> {
  return tauriInvokeStrict<void>("ipod_configure_rockbox", {
    mountPath,
    enableScrobbler,
    enableTagcacheAutoupdate,
  });
}

export function ipodReadScrobbles(mountPath: string): Promise<ParsedScrobbleLog> {
  return tauriInvokeStrict<ParsedScrobbleLog>("ipod_read_scrobbles", { mountPath });
}

export function ipodArchiveScrobbles(mountPath: string): Promise<string> {
  return tauriInvokeStrict<string>("ipod_archive_scrobbles", { mountPath });
}

export function ipodInspectAlbums(
  mountPath: string,
  maxArtPx: number,
): Promise<IpodAlbumInspection[]> {
  return tauriInvokeStrict<IpodAlbumInspection[]>("ipod_inspect_albums", {
    mountPath,
    maxArtPx,
  });
}

export function ipodOptimizeArtwork(
  mountPath: string,
  maxArtPx: number,
  stripEmbedded: boolean,
): Promise<ArtworkOptimizeResult> {
  return tauriInvokeStrict<ArtworkOptimizeResult>("ipod_optimize_artwork", {
    mountPath,
    maxArtPx,
    stripEmbedded,
  });
}

export function ipodPlanSync(
  mountPath: string,
  tracks: IpodPlannedTrack[],
  playlists: IpodPlannedPlaylist[],
  deleteUnselected: boolean,
): Promise<IpodSyncPlan> {
  return tauriInvokeStrict<IpodSyncPlan>("ipod_plan_sync", {
    mountPath,
    tracks,
    playlists,
    deleteUnselected,
  });
}

export function ipodExecuteSync(params: {
  mountPath: string;
  hubUrl: string;
  token: string;
  tracks: IpodPlannedTrack[];
  playlists: IpodPlannedPlaylist[];
  deleteUnselected: boolean;
  artworkMaxPx: number;
  stripHeavyEmbeddedArt: boolean;
  audioMode?: string;
  artworkMode?: string;
  sanitizeTags?: boolean;
  collapseGenres?: boolean;
}): Promise<IpodSyncReport> {
  return tauriInvokeStrict<IpodSyncReport>("ipod_execute_sync", params);
}

export function ipodCancelSync(): void {
  void tauriInvoke("ipod_cancel_sync");
}

export function portableScanAlbums(
  mountPath: string,
  musicSubdir?: string,
): Promise<PortableScannedAlbum[]> {
  return tauriInvokeStrict<PortableScannedAlbum[]>("portable_scan_albums", {
    mountPath,
    musicSubdir: musicSubdir ?? null,
  });
}

export function portableDeleteAlbumDir(mountPath: string, relDir: string): Promise<number> {
  return tauriInvokeStrict<number>("portable_delete_album_dir", {
    mountPath,
    relDir,
  });
}

export function portableDeleteAlbumDirs(
  mountPath: string,
  relDirs: string[],
): Promise<PortableBulkDeleteReport> {
  return tauriInvokeStrict<PortableBulkDeleteReport>("portable_delete_album_dirs", {
    mountPath,
    relDirs,
  });
}

export function portableListAlbumFiles(
  mountPath: string,
  relDir: string,
): Promise<PortableAlbumFile[]> {
  return tauriInvokeStrict<PortableAlbumFile[]>("portable_list_album_files", {
    mountPath,
    relDir,
  });
}
