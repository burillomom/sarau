import { isTauriEnvironment, type IslandPosition, type IslandVisibility } from "./config";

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
