import type { SarauConfig } from "./config";
import { getAlbums, reportPortableSyncedAlbums, resolvePortableProfile } from "./api";
import { ipodExecuteSync, portableScanAlbums } from "./tauriBridge";
import type {
  Album,
  IpodSyncReport,
  PortableProfile,
  PortableScannedAlbum,
  RockboxDevice,
} from "../types/protocol";

export function deviceMatchesPortableProfile(dev: RockboxDevice, profile: PortableProfile): boolean {
  if (dev.device_kind && dev.device_kind === profile.preset) return true;
  const hint = profile.mount_hint.trim().toUpperCase();
  if (hint && dev.label.toUpperCase().includes(hint)) return true;
  if (profile.preset === "ipod_rockbox" && dev.has_rockbox) return true;
  return false;
}

/**
 * Picks the best matching mounted volume for a profile.
 * For Echo Mini, ALWAYS prefers the EchoPod microSD (`.echo/` / larger capacity)
 * over the 7 GB internal `ECHO MINI` flash partition.
 */
export function findBestDeviceForProfile(
  devices: RockboxDevice[],
  profile: PortableProfile,
): RockboxDevice | null {
  const candidates = devices.filter((d) => deviceMatchesPortableProfile(d, profile));
  if (candidates.length === 0) return null;
  const hint = profile.mount_hint.trim().toUpperCase();
  const score = (d: RockboxDevice): number => {
    let s = 0;
    if (profile.preset === "echo_mini") {
      if (d.has_echopod) s += 1000;
      if (d.label.toUpperCase().includes("SD")) s += 200;
    } else if (profile.preset === "ipod_rockbox") {
      if (d.has_rockbox) s += 1000;
    } else {
      if (d.device_kind && d.device_kind === profile.preset) s += 500;
      if (hint && d.label.toUpperCase().includes(hint)) s += 200;
    }
    return s;
  };
  return candidates.sort((a, b) => score(b) - score(a) || b.total_bytes - a.total_bytes)[0] ?? null;
}

export interface MatchedDeviceAlbum {
  scanned: PortableScannedAlbum;
  album: Album | null;
  matchKind: "exact" | "stripped" | "artist_fuzzy" | "title_unique" | "none";
}

export interface DeviceScanResult {
  mountPath: string;
  profileId: string;
  scannedAtMs: number;
  items: MatchedDeviceAlbum[];
  matchedAlbumIds: string[];
  totalTracks: number;
  totalBytes: number;
  matchedCount: number;
  unmatchedCount: number;
}

export function normKey(raw: string | null | undefined): string {
  if (!raw) return "";
  return raw
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/…/g, "...")
    .replace(/[’‘`]/g, "'")
    .replace(/[^a-z0-9]+/g, " ")
    .trim();
}

export function stripYearPrefix(raw: string): string {
  return raw.replace(/^\s*\d{4}\s*[-–—._]\s*/, "").trim();
}

export function stripParens(raw: string): string {
  return raw.replace(/\s*[([].*?[)\]]\s*/g, " ").trim();
}

function uniqueStrings(values: Array<string | null | undefined>): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const v of values) {
    const trimmed = v?.trim();
    if (!trimmed) continue;
    const key = normKey(trimmed);
    if (!key || seen.has(key)) continue;
    seen.add(key);
    out.push(trimmed);
  }
  return out;
}

export async function fetchAllLibraryAlbums(config: SarauConfig): Promise<Album[]> {
  const albums: Album[] = [];
  const pageSize = 500;
  const maxAlbums = 10_000;
  for (let offset = 0; offset < maxAlbums; offset += pageSize) {
    const batch = await getAlbums(config, "alphabetical_name", pageSize, offset);
    if (!batch || batch.length === 0) break;
    albums.push(...batch);
    if (batch.length < pageSize) break;
  }
  return albums;
}

export function matchScannedAlbumsToCatalog(
  scanned: PortableScannedAlbum[],
  catalog: Album[],
): MatchedDeviceAlbum[] {
  const byExact = new Map<string, Album>();
  const byStripped = new Map<string, Album>();
  const byAlbumTitle = new Map<string, Album[]>();
  const indexedCatalog: Array<{
    album: Album;
    artistKey: string;
    albumKey: string;
    strippedAlbumKey: string;
  }> = [];

  for (const album of catalog) {
    const artistKey = normKey(album.artist);
    const albumKey = normKey(album.name);
    const strippedAlbumKey = normKey(stripParens(album.name));
    indexedCatalog.push({ album, artistKey, albumKey, strippedAlbumKey });

    if (artistKey && albumKey) {
      const k = `${artistKey}::${albumKey}`;
      if (!byExact.has(k)) byExact.set(k, album);
    }
    if (artistKey && strippedAlbumKey) {
      const ks = `${artistKey}::${strippedAlbumKey}`;
      if (!byStripped.has(ks)) byStripped.set(ks, album);
    }
    if (albumKey) {
      const list = byAlbumTitle.get(albumKey);
      if (list) list.push(album);
      else byAlbumTitle.set(albumKey, [album]);
    }
    if (strippedAlbumKey && strippedAlbumKey !== albumKey) {
      const list = byAlbumTitle.get(strippedAlbumKey);
      if (list) list.push(album);
      else byAlbumTitle.set(strippedAlbumKey, [album]);
    }
  }

  return scanned.map((item) => {
    const artistCandidates = uniqueStrings([
      item.tag_album_artist,
      item.tag_artist,
      item.folder_artist,
    ]).map(normKey);

    const albumCandidates = uniqueStrings([
      item.tag_album,
      stripYearPrefix(item.folder_album),
      item.folder_album,
    ]);
    const albumKeys = uniqueStrings(albumCandidates).map(normKey);
    const strippedAlbumKeys = uniqueStrings(albumCandidates.map(stripParens)).map(normKey);

    // 1. Exact normalized (artist, album)
    for (const ak of artistCandidates) {
      for (const bk of albumKeys) {
        const hit = byExact.get(`${ak}::${bk}`);
        if (hit) {
          return { scanned: item, album: hit, matchKind: "exact" as const };
        }
      }
    }

    // 2. Stripped-parentheses (artist, stripParens(album))
    for (const ak of artistCandidates) {
      for (const bks of strippedAlbumKeys) {
        const hit = byStripped.get(`${ak}::${bks}`);
        if (hit) {
          return { scanned: item, album: hit, matchKind: "stripped" as const };
        }
      }
    }

    // 3. Artist substring match + album match (e.g. "Paul McCartney" <-> "Paul McCartney & Wings")
    for (const ak of artistCandidates) {
      if (ak.length < 3) continue;
      for (const entry of indexedCatalog) {
        if (!entry.artistKey) continue;
        const artistMatch = entry.artistKey.includes(ak) || ak.includes(entry.artistKey);
        if (!artistMatch) continue;
        if (
          albumKeys.includes(entry.albumKey) ||
          strippedAlbumKeys.includes(entry.strippedAlbumKey)
        ) {
          return { scanned: item, album: entry.album, matchKind: "artist_fuzzy" as const };
        }
      }
    }

    // 4. Unique normalized album title match (len >= 4 and exactly 1 catalog album shares title)
    for (const bk of [...albumKeys, ...strippedAlbumKeys]) {
      if (bk.length < 4) continue;
      const hits = byAlbumTitle.get(bk);
      if (hits && hits.length === 1) {
        return { scanned: item, album: hits[0], matchKind: "title_unique" as const };
      }
    }

    return { scanned: item, album: null, matchKind: "none" as const };
  });
}

export async function scanAndReconcilePortableDevice(
  config: SarauConfig,
  profile: PortableProfile,
  mountPath: string,
): Promise<DeviceScanResult> {
  const [scanned, catalog] = await Promise.all([
    portableScanAlbums(mountPath, profile.music_subdir),
    fetchAllLibraryAlbums(config),
  ]);

  const items = matchScannedAlbumsToCatalog(scanned, catalog);
  const matchedSet = new Set<string>();
  let totalTracks = 0;
  let totalBytes = 0;
  let matchedCount = 0;
  let unmatchedCount = 0;

  for (const entry of items) {
    totalTracks += entry.scanned.track_count;
    totalBytes += entry.scanned.total_size_bytes;
    if (entry.album) {
      matchedCount += 1;
      matchedSet.add(entry.album.id);
    } else {
      unmatchedCount += 1;
    }
  }

  const matchedAlbumIds = Array.from(matchedSet).sort();

  // Persist complete device presence list on the Hub for PC + Android badges.
  try {
    await reportPortableSyncedAlbums(config, profile.id, matchedAlbumIds);
  } catch {
    // Non-fatal: UI still shows the live USB scan results.
  }

  return {
    mountPath,
    profileId: profile.id,
    scannedAtMs: Date.now(),
    items,
    matchedAlbumIds,
    totalTracks,
    totalBytes,
    matchedCount,
    unmatchedCount,
  };
}

export async function syncSelectedAlbumsToPortableDevice(
  config: SarauConfig,
  profile: PortableProfile,
  mountPath: string,
  albumIds: string[],
): Promise<{ report: IpodSyncReport; scan: DeviceScanResult }> {
  const uniqueIds = Array.from(new Set(albumIds.map((id) => id.trim()).filter(Boolean)));
  if (uniqueIds.length === 0) {
    throw new Error("Selecione pelo menos um álbum.");
  }
  const batchProfile: PortableProfile = {
    ...profile,
    selection: {
      ...profile.selection,
      album_ids: uniqueIds,
      artist_ids: [],
      genres: [],
      playlist_ids: [],
      top_artists_count: 0,
      auto_playlists: false,
      smart_fill_enabled: false,
      delete_unselected: false,
    },
  };
  const resolved = await resolvePortableProfile(config, { profile: batchProfile });
  const report = await ipodExecuteSync({
    mountPath,
    hubUrl: config.hubUrl,
    token: config.authToken,
    tracks: resolved.tracks,
    playlists: [],
    deleteUnselected: false,
    artworkMaxPx: profile.selection.artwork_max_px,
    stripHeavyEmbeddedArt: profile.selection.strip_heavy_embedded_art,
    audioMode: profile.audio_mode,
    artworkMode: profile.artwork_mode,
    sanitizeTags: profile.sanitize_tags,
    collapseGenres: profile.collapse_genres,
  });
  const scan = await scanAndReconcilePortableDevice(config, profile, mountPath);
  return { report, scan };
}

export function syncSingleAlbumToPortableDevice(
  config: SarauConfig,
  profile: PortableProfile,
  mountPath: string,
  albumId: string,
): Promise<{ report: IpodSyncReport; scan: DeviceScanResult }> {
  return syncSelectedAlbumsToPortableDevice(config, profile, mountPath, [albumId]);
}

export async function fetchOfflineSyncedAlbums(
  config: SarauConfig,
  profile: PortableProfile,
): Promise<Album[]> {
  const ids = new Set(profile.synced_album_ids ?? []);
  if (ids.size === 0) return [];
  const catalog = await fetchAllLibraryAlbums(config);
  return catalog
    .filter((a) => ids.has(a.id))
    .sort((a, b) => a.artist.localeCompare(b.artist) || a.name.localeCompare(b.name));
}
