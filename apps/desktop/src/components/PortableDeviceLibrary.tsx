import { useEffect, useMemo, useState } from "react";
import {
  Check,
  ChevronDown,
  ChevronRight,
  Disc3,
  FileAudio,
  FileImage,
  FileText,
  FolderOpen,
  LayoutGrid,
  List,
  Loader2,
  Mic2,
  RefreshCw,
  Search,
  Trash2,
  Users,
  WifiOff,
  X,
} from "lucide-react";
import { buildCoverUrl } from "../lib/api";
import {
  fetchOfflineSyncedAlbums,
  type DeviceScanResult,
  type MatchedDeviceAlbum,
} from "../lib/portableScan";
import {
  portableDeleteAlbumDir,
  portableDeleteAlbumDirs,
  portableListAlbumFiles,
} from "../lib/tauriBridge";
import { useSarauStore } from "../store/useSarauStore";
import type {
  Album,
  PortableAlbumFile,
  PortableProfile,
  RockboxDevice,
} from "../types/protocol";

type SortMode = "artist" | "album" | "size_desc" | "size_asc" | "year_desc" | "format";
type FilterMode = "all" | "matched" | "queued" | "device_only" | "unmatched";
type ViewMode = "list" | "grid" | "artist";

interface PortableDeviceLibraryProps {
  profile: PortableProfile;
  device: RockboxDevice | null;
  scan: DeviceScanResult | null;
  scanning: boolean;
  isTauri: boolean;
  onRescan: (mountPathOverride?: string) => Promise<void>;
  onNotice: (notice: { kind: "ok" | "err"; text: string }) => void;
}

function fmtBytes(bytes: number): string {
  const abs = Math.abs(bytes);
  const sign = bytes < 0 ? "-" : "";
  if (abs >= 1024 ** 3) return `${sign}${(abs / 1024 ** 3).toFixed(2)} GB`;
  if (abs >= 1024 ** 2) return `${sign}${(abs / 1024 ** 2).toFixed(1)} MB`;
  if (abs >= 1024) return `${sign}${(abs / 1024).toFixed(0)} KB`;
  return `${sign}${abs} B`;
}

function entryTitle(entry: MatchedDeviceAlbum): string {
  return entry.album?.name ?? entry.scanned.tag_album ?? entry.scanned.folder_album;
}

function entryArtist(entry: MatchedDeviceAlbum): string {
  return (
    (entry.album?.artist ??
      entry.scanned.tag_album_artist ??
      entry.scanned.tag_artist ??
      entry.scanned.folder_artist) ||
    "Desconhecido"
  );
}

function entryYear(entry: MatchedDeviceAlbum): number | null {
  return entry.album?.year ?? entry.scanned.year ?? null;
}

export function PortableDeviceLibrary({
  profile,
  device,
  scan,
  scanning,
  isTauri,
  onRescan,
  onNotice,
}: PortableDeviceLibraryProps) {
  const config = useSarauStore((s) => s.config);
  const navigate = useSarauStore((s) => s.navigate);
  const ipodSelection = useSarauStore((s) => s.ipodSelection);
  const toggleIpodAlbum = useSarauStore((s) => s.toggleIpodAlbum);
  const updateIpodSelection = useSarauStore((s) => s.updateIpodSelection);
  const refreshIpodDevices = useSarauStore((s) => s.refreshIpodDevices);

  const isOnline = Boolean(device && isTauri);

  const [query, setQuery] = useState("");
  const [sortMode, setSortMode] = useState<SortMode>("artist");
  const [filterMode, setFilterMode] = useState<FilterMode>("all");
  const [formatFilter, setFormatFilter] = useState<string>("all");
  const [viewMode, setViewMode] = useState<ViewMode>("list");

  // Selection & delete state (online only)
  const [selectedDirs, setSelectedDirs] = useState<Set<string>>(() => new Set());
  const [confirmSingleDir, setConfirmSingleDir] = useState<string | null>(null);
  const [deletingDir, setDeletingDir] = useState<string | null>(null);
  const [confirmBulkDelete, setConfirmBulkDelete] = useState(false);
  const [bulkDeleting, setBulkDeleting] = useState(false);
  const [confirmArtistKey, setConfirmArtistKey] = useState<string | null>(null);
  const [expandedArtists, setExpandedArtists] = useState<Set<string>>(() => new Set());

  // File inspector state (lazy-loaded per album)
  const [expandedFilesDir, setExpandedFilesDir] = useState<string | null>(null);
  const [albumFilesCache, setAlbumFilesCache] = useState<Record<string, PortableAlbumFile[]>>({});
  const [loadingFilesDir, setLoadingFilesDir] = useState<string | null>(null);

  // Offline snapshot state
  const [offlineAlbums, setOfflineAlbums] = useState<Album[]>([]);
  const [loadingOffline, setLoadingOffline] = useState(false);

  // Clear ephemeral UI state on profile or mount switch
  useEffect(() => {
    setSelectedDirs(new Set());
    setConfirmSingleDir(null);
    setConfirmBulkDelete(false);
    setConfirmArtistKey(null);
    setExpandedFilesDir(null);
    setAlbumFilesCache({});
    setFormatFilter("all");
  }, [profile.id, device?.mount_path]);

  // Load last-known synced snapshot when device is unplugged
  useEffect(() => {
    if (isOnline) {
      setOfflineAlbums([]);
      return;
    }
    const ids = profile.synced_album_ids ?? [];
    if (ids.length === 0) {
      setOfflineAlbums([]);
      return;
    }
    let cancelled = false;
    setLoadingOffline(true);
    fetchOfflineSyncedAlbums(config, profile)
      .then((list) => {
        if (!cancelled) setOfflineAlbums(list);
      })
      .catch(() => {
        if (!cancelled) setOfflineAlbums([]);
      })
      .finally(() => {
        if (!cancelled) setLoadingOffline(false);
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isOnline, profile.id, profile.synced_album_ids?.length, config.hubUrl]);

  const queuedSet = useMemo(() => new Set(ipodSelection.album_ids), [ipodSelection.album_ids]);

  // Format counts & artist count summary
  const summary = useMemo(() => {
    if (!scan) {
      return {
        albumCount: 0,
        artistCount: 0,
        trackCount: 0,
        musicBytes: 0,
        formats: [] as Array<{ format: string; count: number }>,
      };
    }
    const artists = new Set<string>();
    const fmtMap = new Map<string, number>();
    for (const e of scan.items) {
      artists.add(entryArtist(e).toLowerCase());
      const f = e.scanned.audio_format || "AUDIO";
      fmtMap.set(f, (fmtMap.get(f) ?? 0) + 1);
    }
    const formats = Array.from(fmtMap.entries())
      .map(([format, count]) => ({ format, count }))
      .sort((a, b) => b.count - a.count);
    return {
      albumCount: scan.items.length,
      artistCount: artists.size,
      trackCount: scan.totalTracks,
      musicBytes: scan.totalBytes,
      formats,
    };
  }, [scan]);

  // Filtered + sorted online items
  const filteredItems = useMemo(() => {
    if (!scan) return [];
    const q = query.trim().toLowerCase();
    const list = scan.items.filter((entry) => {
      const inQueue = entry.album ? queuedSet.has(entry.album.id) : false;
      if (filterMode === "matched" && !entry.album) return false;
      if (filterMode === "queued" && !inQueue) return false;
      if (filterMode === "device_only" && inQueue) return false;
      if (filterMode === "unmatched" && entry.album) return false;
      if (formatFilter !== "all" && entry.scanned.audio_format !== formatFilter) return false;
      if (!q) return true;
      const t = entryTitle(entry).toLowerCase();
      const a = entryArtist(entry).toLowerCase();
      const y = String(entryYear(entry) ?? "");
      const rel = entry.scanned.rel_dir.toLowerCase();
      return t.includes(q) || a.includes(q) || y.includes(q) || rel.includes(q);
    });

    list.sort((x, y) => {
      switch (sortMode) {
        case "album":
          return entryTitle(x).localeCompare(entryTitle(y));
        case "size_desc":
          return y.scanned.total_size_bytes - x.scanned.total_size_bytes;
        case "size_asc":
          return x.scanned.total_size_bytes - y.scanned.total_size_bytes;
        case "year_desc":
          return (entryYear(y) ?? 0) - (entryYear(x) ?? 0) || entryTitle(x).localeCompare(entryTitle(y));
        case "format":
          return (
            x.scanned.audio_format.localeCompare(y.scanned.audio_format) ||
            entryArtist(x).localeCompare(entryArtist(y))
          );
        default:
          return (
            entryArtist(x).localeCompare(entryArtist(y)) ||
            (entryYear(x) ?? 0) - (entryYear(y) ?? 0) ||
            entryTitle(x).localeCompare(entryTitle(y))
          );
      }
    });
    return list;
  }, [scan, query, filterMode, formatFilter, sortMode, queuedSet]);

  // Grouped by artist for "Por Artista" view
  const artistGroups = useMemo(() => {
    const map = new Map<
      string,
      { key: string; name: string; items: MatchedDeviceAlbum[]; totalBytes: number; totalTracks: number }
    >();
    for (const entry of filteredItems) {
      const name = entryArtist(entry);
      const key = name.toLowerCase();
      let group = map.get(key);
      if (!group) {
        group = { key, name, items: [], totalBytes: 0, totalTracks: 0 };
        map.set(key, group);
      }
      group.items.push(entry);
      group.totalBytes += entry.scanned.total_size_bytes;
      group.totalTracks += entry.scanned.track_count;
    }
    const groups = Array.from(map.values());
    if (sortMode === "size_desc") {
      groups.sort((a, b) => b.totalBytes - a.totalBytes);
    } else if (sortMode === "size_asc") {
      groups.sort((a, b) => a.totalBytes - b.totalBytes);
    } else {
      groups.sort((a, b) => a.name.localeCompare(b.name));
    }
    return groups;
  }, [filteredItems, sortMode]);

  // Offline filtered list
  const filteredOfflineAlbums = useMemo(() => {
    const q = query.trim().toLowerCase();
    const list = offlineAlbums.filter((a) => {
      if (!q) return true;
      return (
        a.name.toLowerCase().includes(q) ||
        a.artist.toLowerCase().includes(q) ||
        String(a.year ?? "").includes(q)
      );
    });
    if (sortMode === "album") {
      list.sort((a, b) => a.name.localeCompare(b.name));
    } else if (sortMode === "year_desc") {
      list.sort((a, b) => (b.year ?? 0) - (a.year ?? 0));
    } else {
      list.sort((a, b) => a.artist.localeCompare(b.artist) || (a.year ?? 0) - (b.year ?? 0));
    }
    return list;
  }, [offlineAlbums, query, sortMode]);

  const selectedBytes = useMemo(() => {
    if (!scan || selectedDirs.size === 0) return 0;
    let sum = 0;
    for (const e of scan.items) {
      if (selectedDirs.has(e.scanned.rel_dir)) sum += e.scanned.total_size_bytes;
    }
    return sum;
  }, [scan, selectedDirs]);

  const toggleSelectDir = (relDir: string) => {
    setConfirmBulkDelete(false);
    setSelectedDirs((prev) => {
      const next = new Set(prev);
      if (next.has(relDir)) next.delete(relDir);
      else next.add(relDir);
      return next;
    });
  };

  const selectDirs = (dirs: string[]) => {
    setConfirmBulkDelete(false);
    setSelectedDirs(new Set(dirs));
  };

  const handleToggleFiles = async (relDir: string) => {
    if (!device) return;
    if (expandedFilesDir === relDir) {
      setExpandedFilesDir(null);
      return;
    }
    setExpandedFilesDir(relDir);
    if (albumFilesCache[relDir]) return;
    setLoadingFilesDir(relDir);
    try {
      const files = await portableListAlbumFiles(device.mount_path, relDir);
      setAlbumFilesCache((prev) => ({ ...prev, [relDir]: files }));
    } catch (err) {
      onNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao listar faixas no dispositivo.",
      });
    } finally {
      setLoadingFilesDir(null);
    }
  };

  const handleDeleteSingle = async (relDir: string, displayName: string) => {
    if (!device) return;
    setDeletingDir(relDir);
    try {
      const freed = await portableDeleteAlbumDir(device.mount_path, relDir);
      setConfirmSingleDir(null);
      setSelectedDirs((prev) => {
        const next = new Set(prev);
        next.delete(relDir);
        return next;
      });
      onNotice({
        kind: "ok",
        text: `"${displayName}" removido de ${device.label} (${fmtBytes(freed)} liberados). Servidor intacto.`,
      });
      await refreshIpodDevices();
      await onRescan(device.mount_path);
    } catch (err) {
      onNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao remover álbum.",
      });
    } finally {
      setDeletingDir(null);
    }
  };

  const handleBulkDelete = async (relDirs: string[], label?: string) => {
    if (!device || relDirs.length === 0) return;
    setBulkDeleting(true);
    try {
      const rep = await portableDeleteAlbumDirs(device.mount_path, relDirs);
      setConfirmBulkDelete(false);
      setConfirmArtistKey(null);
      setSelectedDirs((prev) => {
        const next = new Set(prev);
        for (const d of relDirs) next.delete(d);
        return next;
      });
      const target = label ? ` (${label})` : "";
      onNotice({
        kind: rep.errors.length > 0 && rep.deleted_count === 0 ? "err" : "ok",
        text: `${rep.deleted_count} álbum(ns) removido(s)${target} · ${fmtBytes(rep.freed_bytes)} liberados${rep.errors.length > 0 ? ` (${rep.errors.length} falha(s))` : ""}. Servidor intacto.`,
      });
      await refreshIpodDevices();
      await onRescan(device.mount_path);
    } catch (err) {
      onNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Falha na remoção em lote.",
      });
    } finally {
      setBulkDeleting(false);
    }
  };

  const handlePinSelectedToQueue = async () => {
    if (!scan) return;
    const toAdd: string[] = [];
    for (const e of scan.items) {
      if (selectedDirs.has(e.scanned.rel_dir) && e.album && !queuedSet.has(e.album.id)) {
        toAdd.push(e.album.id);
      }
    }
    if (toAdd.length === 0) {
      onNotice({ kind: "ok", text: "Os álbuns selecionados já estão na fila ou fora do catálogo." });
      return;
    }
    await updateIpodSelection({
      ...ipodSelection,
      album_ids: [...ipodSelection.album_ids, ...toAdd],
    });
    onNotice({
      kind: "ok",
      text: `${toAdd.length} álbum(ns) fixado(s) na fila de ${profile.name}.`,
    });
  };

  const toggleExpandArtist = (key: string) => {
    setExpandedArtists((prev) => {
      const next = new Set(prev);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  };

  // Segmented storage math
  const totalBytes = device?.total_bytes ?? 0;
  const freeBytes = device?.free_bytes ?? 0;
  const musicBytes = Math.min(summary.musicBytes, Math.max(0, totalBytes - freeBytes));
  const otherBytes = Math.max(0, totalBytes - freeBytes - musicBytes);
  const musicPct = totalBytes > 0 ? (musicBytes / totalBytes) * 100 : 0;
  const otherPct = totalBytes > 0 ? (otherBytes / totalBytes) * 100 : 0;

  return (
    <div className="flex flex-col gap-4">
      {/* Offline Banner */}
      {!isOnline && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-border bg-surface px-4 py-3 text-xs">
          <div className="flex items-center gap-2.5 text-ink-muted">
            <WifiOff className="h-4 w-4 shrink-0 text-accent" />
            <span>
              <strong className="text-ink">Modo offline · último snapshot sincronizado</strong>{" "}
              para {profile.name}. Conecte o cabo USB para gerenciar, inspecionar faixas ou remover álbuns do aparelho.
            </span>
          </div>
          {profile.last_synced_ms && (
            <span className="text-[11px] text-ink-subtle tabular-nums">
              Atualizado em {new Date(profile.last_synced_ms).toLocaleDateString("pt-BR")}
            </span>
          )}
        </div>
      )}

      {/* Segmented Storage & Format Summary Bar (online) */}
      {isOnline && device && (
        <section className="rounded-[10px] border border-border-subtle bg-surface p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-col gap-1">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-sm font-semibold text-ink">
                  Biblioteca em {device.label}
                </h2>
                {scan && (
                  <>
                    <span className="inline-flex items-center rounded-[4px] bg-ok-soft px-2 py-0.5 text-[10px] font-semibold text-ok tabular-nums">
                      {scan.matchedCount} no Sarau
                    </span>
                    {scan.unmatchedCount > 0 && (
                      <span className="inline-flex items-center rounded-[4px] border border-border px-2 py-0.5 text-[10px] font-medium text-ink-muted tabular-nums">
                        {scan.unmatchedCount} fora do catálogo
                      </span>
                    )}
                  </>
                )}
              </div>
              <p className="text-xs text-ink-muted tabular-nums">
                {scanning && !scan
                  ? "Escaneando pastas de música no USB..."
                  : scan
                    ? `${summary.albumCount} álbuns · ${summary.artistCount} artistas · ${summary.trackCount} faixas · ${fmtBytes(summary.musicBytes)} em músicas`
                    : "Pronto para escanear o dispositivo."}
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {summary.formats.map((f) => (
                <button
                  key={f.format}
                  type="button"
                  onClick={() =>
                    setFormatFilter((cur) => (cur === f.format ? "all" : f.format))
                  }
                  className={`btn-press rounded-[4px] border px-2 py-1 text-[10px] font-semibold tabular-nums ${
                    formatFilter === f.format
                      ? "border-accent-border bg-accent-soft text-accent-strong"
                      : "border-border-subtle bg-bg text-ink-muted hover:text-ink"
                  }`}
                >
                  {f.format}: {f.count}
                </button>
              ))}
              <button
                type="button"
                disabled={scanning}
                onClick={() => void onRescan(device.mount_path)}
                className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-bg px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover disabled:opacity-50"
              >
                {scanning ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
                ) : (
                  <RefreshCw className="h-3.5 w-3.5 text-accent" />
                )}
                <span>Reescanear</span>
              </button>
            </div>
          </div>

          {totalBytes > 0 && (
            <div className="mt-3 flex flex-col gap-1.5">
              <div className="flex h-2 w-full overflow-hidden rounded-[3px] bg-surface-elevated">
                <div
                  className="h-full bg-accent transition-all duration-300"
                  style={{ width: `${musicPct}%` }}
                  title={`Músicas: ${fmtBytes(musicBytes)}`}
                />
                <div
                  className="h-full bg-ink-subtle/45 transition-all duration-300"
                  style={{ width: `${otherPct}%` }}
                  title={`Sistema / Outros: ${fmtBytes(otherBytes)}`}
                />
              </div>
              <div className="flex flex-wrap items-center gap-4 text-[11px] text-ink-muted tabular-nums">
                <span className="inline-flex items-center gap-1.5">
                  <span className="h-2 w-2 rounded-[2px] bg-accent" />
                  Músicas: <strong className="text-ink">{fmtBytes(musicBytes)}</strong>
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <span className="h-2 w-2 rounded-[2px] bg-ink-subtle/45" />
                  Sistema / Outros: <strong className="text-ink">{fmtBytes(otherBytes)}</strong>
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <span className="h-2 w-2 rounded-[2px] bg-surface-elevated border border-border" />
                  Livre: <strong className="text-ok">{fmtBytes(freeBytes)}</strong>
                </span>
              </div>
            </div>
          )}
        </section>
      )}

      {/* Toolbar: Search, Sort, Filters, View Switcher */}
      <div className="flex flex-col gap-2.5 rounded-[10px] border border-border-subtle bg-surface p-3">
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative min-w-[210px] flex-1">
            <Search className="pointer-events-none absolute top-1/2 left-2.5 h-3.5 w-3.5 -translate-y-1/2 text-ink-subtle" />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={
                isOnline && device
                  ? `Filtrar por álbum, artista, ano ou pasta em ${device.label}...`
                  : `Filtrar álbuns sincronizados em ${profile.name}...`
              }
              className="w-full rounded-[6px] border border-border bg-bg py-1.5 pr-3 pl-8 text-xs text-ink placeholder:text-ink-subtle"
            />
          </div>

          <select
            value={sortMode}
            onChange={(e) => setSortMode(e.target.value as SortMode)}
            aria-label="Ordenar biblioteca do dispositivo"
            className="rounded-[6px] border border-border bg-bg px-2.5 py-1.5 text-xs text-ink"
          >
            <option value="artist">Artista (A-Z)</option>
            <option value="album">Álbum (A-Z)</option>
            {isOnline && <option value="size_desc">Maior tamanho</option>}
            {isOnline && <option value="size_asc">Menor tamanho</option>}
            <option value="year_desc">Ano (mais novos)</option>
            {isOnline && <option value="format">Formato</option>}
          </select>

          {isOnline && (
            <div className="inline-flex rounded-[6px] border border-border bg-bg p-0.5">
              {(
                [
                  { id: "list", label: "Lista", icon: List },
                  { id: "grid", label: "Grade", icon: LayoutGrid },
                  { id: "artist", label: "Por Artista", icon: Users },
                ] as const
              ).map(({ id, label, icon: Icon }) => (
                <button
                  key={id}
                  type="button"
                  onClick={() => setViewMode(id)}
                  title={label}
                  className={`btn-press inline-flex items-center gap-1 rounded-[4px] px-2 py-1 text-[11px] font-medium ${
                    viewMode === id
                      ? "bg-surface-active text-ink font-semibold"
                      : "text-ink-muted hover:text-ink"
                  }`}
                >
                  <Icon className="h-3.5 w-3.5" />
                  <span className="hidden sm:inline">{label}</span>
                </button>
              ))}
            </div>
          )}
        </div>

        {isOnline && scan && scan.items.length > 0 && (
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1">
              {(
                [
                  ["all", "Todos"],
                  ["matched", "No Sarau"],
                  ["queued", "Na fila"],
                  ["device_only", "Só no aparelho"],
                  ["unmatched", "Fora do catálogo"],
                ] as const
              ).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => setFilterMode(mode)}
                  className={`btn-press rounded-[4px] border px-2 py-0.5 text-[11px] font-medium ${
                    filterMode === mode
                      ? "border-accent-border bg-accent-soft text-accent-strong"
                      : "border-border-subtle bg-bg text-ink-muted hover:text-ink"
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>

            <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
              {(() => {
                const allSelected =
                  scan.items.length > 0 &&
                  scan.items.every((e) => selectedDirs.has(e.scanned.rel_dir));
                return (
                  <button
                    type="button"
                    onClick={() =>
                      selectDirs(
                        allSelected ? [] : scan.items.map((e) => e.scanned.rel_dir),
                      )
                    }
                    className={`btn-press inline-flex items-center gap-1.5 rounded-[5px] border px-2.5 py-1 font-medium ${
                      allSelected
                        ? "border-accent-border bg-accent-soft text-accent-strong"
                        : "border-border bg-bg text-ink hover:bg-surface-hover"
                    }`}
                  >
                    <input
                      type="checkbox"
                      checked={allSelected}
                      readOnly
                      tabIndex={-1}
                      aria-hidden="true"
                      className="pointer-events-none h-3 w-3 accent-[var(--color-accent)]"
                    />
                    <span>
                      {allSelected ? "Desmarcar tudo" : `Selecionar tudo (${scan.items.length})`}
                    </span>
                  </button>
                );
              })()}
              {filteredItems.length < scan.items.length && (
                <button
                  type="button"
                  onClick={() => selectDirs(filteredItems.map((e) => e.scanned.rel_dir))}
                  className="btn-press rounded-[5px] border border-border-subtle bg-bg px-2.5 py-1 font-medium text-ink-muted hover:text-ink"
                >
                  Selecionar filtrados ({filteredItems.length})
                </button>
              )}
              <button
                type="button"
                onClick={() =>
                  selectDirs(
                    scan.items
                      .filter((e) => !e.album || !queuedSet.has(e.album.id))
                      .map((e) => e.scanned.rel_dir),
                  )
                }
                className="btn-press rounded-[5px] border border-border-subtle bg-bg px-2.5 py-1 font-medium text-ink-muted hover:text-ink"
              >
                Só fora da fila
              </button>
              {selectedDirs.size > 0 && selectedDirs.size < scan.items.length && (
                <button
                  type="button"
                  onClick={() => selectDirs([])}
                  className="btn-press px-1.5 py-1 font-medium text-accent-strong hover:underline"
                >
                  Limpar
                </button>
              )}
            </div>
          </div>
        )}
      </div>

      {/* Sticky Bulk Action Bar */}
      {isOnline && selectedDirs.size > 0 && (
        <div className="sticky top-2 z-20 flex flex-wrap items-center justify-between gap-3 rounded-[8px] border border-accent-border bg-surface-elevated px-4 py-2.5 shadow-lg">
          <div className="text-xs font-medium text-ink tabular-nums">
            <strong className="text-accent-strong">{selectedDirs.size}</strong> selecionado(s) ·
            libera <strong className="text-ink">{fmtBytes(selectedBytes)}</strong>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => void handlePinSelectedToQueue()}
              className="btn-press inline-flex items-center gap-1.5 rounded-[5px] border border-border bg-surface px-2.5 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover"
            >
              <Check className="h-3.5 w-3.5 text-accent" />
              <span>Fixar na fila</span>
            </button>
            {confirmBulkDelete ? (
              <div className="inline-flex items-center gap-1.5">
                <button
                  type="button"
                  disabled={bulkDeleting}
                  onClick={() => void handleBulkDelete(Array.from(selectedDirs))}
                  className="btn-press inline-flex items-center gap-1.5 rounded-[5px] bg-danger px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-50"
                >
                  {bulkDeleting && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  <span>Confirmar exclusão?</span>
                </button>
                <button
                  type="button"
                  onClick={() => setConfirmBulkDelete(false)}
                  className="btn-press rounded-[5px] border border-border bg-surface px-2.5 py-1.5 text-xs text-ink-muted hover:text-ink"
                >
                  Cancelar
                </button>
              </div>
            ) : (
              <button
                type="button"
                onClick={() => setConfirmBulkDelete(true)}
                className="btn-press inline-flex items-center gap-1.5 rounded-[5px] border border-danger/45 bg-danger-soft px-3 py-1.5 text-xs font-semibold text-danger hover:bg-danger hover:text-white"
              >
                <Trash2 className="h-3.5 w-3.5" />
                <span>Remover {selectedDirs.size} do aparelho</span>
              </button>
            )}
            <button
              type="button"
              onClick={() => {
                setSelectedDirs(new Set());
                setConfirmBulkDelete(false);
              }}
              aria-label="Limpar seleção"
              className="btn-press p-1 text-ink-subtle hover:text-ink"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>
      )}

      {/* ONLINE BODY */}
      {isOnline ? (
        scanning && !scan ? (
          <div className="flex items-center justify-center gap-2 rounded-[10px] border border-border-subtle bg-surface py-12 text-xs text-ink-muted">
            <Loader2 className="h-4 w-4 animate-spin text-accent" />
            <span>Escaneando álbuns no dispositivo...</span>
          </div>
        ) : !scan || scan.items.length === 0 ? (
          <div className="rounded-[10px] border border-border-subtle bg-surface px-6 py-10 text-center text-xs text-ink-subtle">
            Nenhum álbum encontrado na pasta de músicas deste dispositivo.
          </div>
        ) : filteredItems.length === 0 ? (
          <div className="rounded-[10px] border border-border-subtle bg-surface px-6 py-10 text-center text-xs text-ink-subtle">
            Nenhum álbum corresponde aos filtros atuais.
          </div>
        ) : viewMode === "list" ? (
          <div className="flex flex-col gap-1.5">
            {filteredItems.map((entry) => {
              const { scanned, album } = entry;
              const title = entryTitle(entry);
              const artist = entryArtist(entry);
              const year = entryYear(entry);
              const checked = selectedDirs.has(scanned.rel_dir);
              const inQueue = album ? queuedSet.has(album.id) : false;
              const isConfirming = confirmSingleDir === scanned.rel_dir;
              const isDeleting = deletingDir === scanned.rel_dir;
              const filesOpen = expandedFilesDir === scanned.rel_dir;
              const files = albumFilesCache[scanned.rel_dir];

              return (
                <div
                  key={scanned.rel_dir}
                  className={`flex flex-col rounded-[8px] border bg-surface transition-colors ${
                    checked ? "border-accent-border bg-accent-soft/20" : "border-border-subtle hover:border-border"
                  }`}
                >
                  <div className="flex items-center justify-between gap-3 px-3 py-2">
                    <div className="flex min-w-0 items-center gap-3">
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={() => toggleSelectDir(scanned.rel_dir)}
                        aria-label={`Selecionar ${title}`}
                        className="h-3.5 w-3.5 shrink-0 accent-[var(--color-accent)]"
                      />
                      {album?.cover_art_id ? (
                        <img
                          src={buildCoverUrl(config, album.cover_art_id, 96) ?? undefined}
                          alt={title}
                          loading="lazy"
                          className="h-10 w-10 shrink-0 rounded-[4px] border border-border-subtle object-cover"
                        />
                      ) : (
                        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-[4px] border border-border-subtle bg-bg text-ink-subtle">
                          <Disc3 className="h-4 w-4" />
                        </div>
                      )}
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          {album ? (
                            <button
                              type="button"
                              onClick={() => navigate({ name: "album", id: album.id })}
                              className="max-w-full truncate text-left text-xs font-semibold text-ink hover:text-accent-strong"
                            >
                              {title}
                            </button>
                          ) : (
                            <span className="truncate text-xs font-semibold text-ink">{title}</span>
                          )}
                          {inQueue && (
                            <span className="rounded-[3px] border border-accent-border bg-accent-soft px-1.5 py-0 text-[9px] font-semibold text-accent-strong">
                              Na fila
                            </span>
                          )}
                        </div>
                        <div className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-[11px] text-ink-muted tabular-nums">
                          <span className="truncate">{artist}</span>
                          {year ? <span>· {year}</span> : null}
                          <span>· {scanned.track_count} faixas</span>
                          <span>· {fmtBytes(scanned.total_size_bytes)}</span>
                          <span className="rounded-[3px] border border-border-subtle bg-bg px-1 py-0 text-[9px] font-semibold text-ink-subtle">
                            {scanned.audio_format}
                          </span>
                        </div>
                      </div>
                    </div>

                    <div className="flex shrink-0 items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => void handleToggleFiles(scanned.rel_dir)}
                        title="Inspecionar arquivos reais no USB"
                        className={`btn-press inline-flex items-center gap-1 rounded-[4px] border px-2 py-1 text-[10px] font-medium ${
                          filesOpen
                            ? "border-accent-border bg-accent-soft text-accent-strong"
                            : "border-border-subtle text-ink-muted hover:text-ink"
                        }`}
                      >
                        <FolderOpen className="h-3 w-3" />
                        <span className="hidden md:inline">Faixas</span>
                      </button>

                      {album && (
                        <button
                          type="button"
                          onClick={() => void toggleIpodAlbum(album.id)}
                          className={`btn-press inline-flex items-center gap-1 rounded-[4px] border px-2 py-1 text-[10px] font-semibold ${
                            inQueue
                              ? "border-accent-border bg-accent-soft text-accent-strong"
                              : "border-border text-ink-muted hover:text-ink"
                          }`}
                        >
                          {inQueue && <Check className="h-3 w-3" />}
                          <span className="hidden sm:inline">{inQueue ? "Na fila" : "+ Fila"}</span>
                        </button>
                      )}

                      {isConfirming ? (
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            disabled={isDeleting}
                            onClick={() => void handleDeleteSingle(scanned.rel_dir, title)}
                            className="btn-press rounded-[4px] bg-danger px-2 py-1 text-[10px] font-semibold text-white disabled:opacity-50"
                          >
                            {isDeleting ? "..." : "Confirmar?"}
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmSingleDir(null)}
                            className="btn-press rounded-[4px] border border-border px-1.5 py-1 text-[10px] text-ink-muted hover:text-ink"
                          >
                            Cancelar
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          title="Remover somente do dispositivo (servidor intacto)"
                          onClick={() => setConfirmSingleDir(scanned.rel_dir)}
                          className="btn-press inline-flex items-center gap-1 rounded-[4px] border border-border-subtle px-2 py-1 text-[10px] font-medium text-ink-subtle hover:border-danger/45 hover:text-danger"
                        >
                          <Trash2 className="h-3 w-3" />
                          <span className="hidden sm:inline">Remover</span>
                        </button>
                      )}
                    </div>
                  </div>

                  {/* Lazy File Inspector */}
                  {filesOpen && (
                    <div className="border-t border-border-subtle bg-bg/60 px-3 py-2.5">
                      <div className="mb-1.5 flex items-center justify-between gap-2 text-[10px] text-ink-subtle">
                        <span className="truncate font-mono">{scanned.rel_dir}</span>
                        {files && <span className="shrink-0 tabular-nums">{files.length} arquivo(s)</span>}
                      </div>
                      {loadingFilesDir === scanned.rel_dir ? (
                        <div className="flex items-center gap-2 py-2 text-[11px] text-ink-muted">
                          <Loader2 className="h-3 w-3 animate-spin text-accent" />
                          <span>Lendo arquivos...</span>
                        </div>
                      ) : files && files.length > 0 ? (
                        <div className="flex max-h-48 flex-col gap-0.5 overflow-y-auto pr-1">
                          {files.map((f) => {
                            const Icon =
                              f.kind === "audio"
                                ? FileAudio
                                : f.kind === "cover"
                                  ? FileImage
                                  : FileText;
                            return (
                              <div
                                key={f.rel_path}
                                className="flex items-center justify-between gap-3 rounded-[4px] px-1.5 py-1 text-[11px] hover:bg-surface"
                              >
                                <span className="flex min-w-0 items-center gap-2 text-ink-muted">
                                  <Icon
                                    className={`h-3 w-3 shrink-0 ${
                                      f.kind === "audio"
                                        ? "text-accent"
                                        : f.kind === "cover"
                                          ? "text-ok"
                                          : "text-ink-subtle"
                                    }`}
                                  />
                                  <span className="truncate">{f.name}</span>
                                </span>
                                <span className="shrink-0 text-[10px] text-ink-subtle tabular-nums">
                                  {fmtBytes(f.size_bytes)}
                                </span>
                              </div>
                            );
                          })}
                        </div>
                      ) : (
                        <div className="py-1 text-[11px] text-ink-subtle">
                          Nenhum arquivo retornado.
                        </div>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        ) : viewMode === "grid" ? (
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5">
            {filteredItems.map((entry) => {
              const { scanned, album } = entry;
              const title = entryTitle(entry);
              const artist = entryArtist(entry);
              const checked = selectedDirs.has(scanned.rel_dir);
              const inQueue = album ? queuedSet.has(album.id) : false;
              const isConfirming = confirmSingleDir === scanned.rel_dir;
              const isDeleting = deletingDir === scanned.rel_dir;

              return (
                <div
                  key={scanned.rel_dir}
                  className={`flex flex-col overflow-hidden rounded-[8px] border bg-surface ${
                    checked ? "border-accent-border" : "border-border-subtle hover:border-border"
                  }`}
                >
                  <div className="relative aspect-square w-full bg-bg">
                    {album?.cover_art_id ? (
                      <img
                        src={buildCoverUrl(config, album.cover_art_id, 300) ?? undefined}
                        alt={title}
                        loading="lazy"
                        onClick={() => navigate({ name: "album", id: album.id })}
                        className="h-full w-full cursor-pointer object-cover"
                      />
                    ) : (
                      <div className="flex h-full w-full items-center justify-center text-ink-subtle">
                        <Disc3 className="h-8 w-8" />
                      </div>
                    )}
                    <label className="absolute top-2 left-2 flex h-5 w-5 cursor-pointer items-center justify-center rounded-[4px] bg-bg/85 backdrop-blur-xs">
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={() => toggleSelectDir(scanned.rel_dir)}
                        className="h-3.5 w-3.5 accent-[var(--color-accent)]"
                      />
                    </label>
                    <div className="absolute right-1.5 bottom-1.5 flex items-center gap-1">
                      <span className="rounded-[3px] bg-bg/85 px-1.5 py-0.5 text-[9px] font-semibold text-ink tabular-nums backdrop-blur-xs">
                        {scanned.audio_format}
                      </span>
                      <span className="rounded-[3px] bg-bg/85 px-1.5 py-0.5 text-[9px] font-medium text-ink-muted tabular-nums backdrop-blur-xs">
                        {fmtBytes(scanned.total_size_bytes)}
                      </span>
                    </div>
                  </div>

                  <div className="flex flex-1 flex-col gap-1 p-2.5">
                    {album ? (
                      <button
                        type="button"
                        onClick={() => navigate({ name: "album", id: album.id })}
                        className="truncate text-left text-xs font-semibold text-ink hover:text-accent-strong"
                      >
                        {title}
                      </button>
                    ) : (
                      <span className="truncate text-xs font-semibold text-ink">{title}</span>
                    )}
                    <span className="truncate text-[11px] text-ink-muted">{artist}</span>

                    <div className="mt-auto flex items-center justify-between gap-1 pt-2">
                      {album ? (
                        <button
                          type="button"
                          onClick={() => void toggleIpodAlbum(album.id)}
                          className={`btn-press rounded-[4px] border px-1.5 py-0.5 text-[10px] font-semibold ${
                            inQueue
                              ? "border-accent-border bg-accent-soft text-accent-strong"
                              : "border-border text-ink-muted hover:text-ink"
                          }`}
                        >
                          {inQueue ? "Na fila" : "+ Fila"}
                        </button>
                      ) : (
                        <span className="text-[10px] text-ink-subtle">Offline</span>
                      )}

                      {isConfirming ? (
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            disabled={isDeleting}
                            onClick={() => void handleDeleteSingle(scanned.rel_dir, title)}
                            className="btn-press rounded-[4px] bg-danger px-1.5 py-0.5 text-[10px] font-semibold text-white"
                          >
                            {isDeleting ? "..." : "OK?"}
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmSingleDir(null)}
                            className="btn-press text-[10px] text-ink-subtle hover:text-ink"
                          >
                            <X className="h-3 w-3" />
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setConfirmSingleDir(scanned.rel_dir)}
                          title="Remover do dispositivo"
                          className="btn-press rounded-[4px] p-1 text-ink-subtle hover:bg-danger-soft hover:text-danger"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          /* BY ARTIST VIEW */
          <div className="flex flex-col gap-2">
            {artistGroups.map((group) => {
              const expanded = expandedArtists.has(group.key);
              const groupDirs = group.items.map((i) => i.scanned.rel_dir);
              const allSelected = groupDirs.every((d) => selectedDirs.has(d));
              const isConfirmingArtist = confirmArtistKey === group.key;

              return (
                <div
                  key={group.key}
                  className="overflow-hidden rounded-[8px] border border-border-subtle bg-surface"
                >
                  <div className="flex flex-wrap items-center justify-between gap-3 px-3.5 py-2.5">
                    <button
                      type="button"
                      onClick={() => toggleExpandArtist(group.key)}
                      className="flex min-w-0 flex-1 items-center gap-2.5 text-left"
                    >
                      {expanded ? (
                        <ChevronDown className="h-4 w-4 shrink-0 text-accent" />
                      ) : (
                        <ChevronRight className="h-4 w-4 shrink-0 text-ink-subtle" />
                      )}
                      <Mic2 className="h-4 w-4 shrink-0 text-accent" />
                      <div className="min-w-0">
                        <div className="truncate text-sm font-semibold text-ink">{group.name}</div>
                        <div className="text-[11px] text-ink-muted tabular-nums">
                          {group.items.length} {group.items.length === 1 ? "álbum" : "álbuns"} ·{" "}
                          {group.totalTracks} faixas · {fmtBytes(group.totalBytes)}
                        </div>
                      </div>
                    </button>

                    <div className="flex shrink-0 items-center gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          setConfirmBulkDelete(false);
                          setSelectedDirs((prev) => {
                            const next = new Set(prev);
                            for (const d of groupDirs) {
                              if (allSelected) next.delete(d);
                              else next.add(d);
                            }
                            return next;
                          });
                        }}
                        className="btn-press rounded-[4px] border border-border px-2 py-1 text-[10px] font-medium text-ink-muted hover:text-ink"
                      >
                        {allSelected ? "Desmarcar" : "Selecionar todos"}
                      </button>

                      {isConfirmingArtist ? (
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            disabled={bulkDeleting}
                            onClick={() => void handleBulkDelete(groupDirs, group.name)}
                            className="btn-press rounded-[4px] bg-danger px-2.5 py-1 text-[10px] font-semibold text-white disabled:opacity-50"
                          >
                            {bulkDeleting
                              ? "..."
                              : `Liberar ${fmtBytes(group.totalBytes)}?`}
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmArtistKey(null)}
                            className="btn-press rounded-[4px] border border-border px-1.5 py-1 text-[10px] text-ink-muted hover:text-ink"
                          >
                            Cancelar
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setConfirmArtistKey(group.key)}
                          className="btn-press inline-flex items-center gap-1 rounded-[4px] border border-danger/35 px-2.5 py-1 text-[10px] font-semibold text-danger hover:bg-danger-soft"
                        >
                          <Trash2 className="h-3 w-3" />
                          <span>Remover artista</span>
                        </button>
                      )}
                    </div>
                  </div>

                  {expanded && (
                    <div className="flex flex-col divide-y divide-border-subtle border-t border-border-subtle bg-bg/50">
                      {group.items.map((entry) => {
                        const { scanned, album } = entry;
                        const title = entryTitle(entry);
                        const year = entryYear(entry);
                        const isConfirming = confirmSingleDir === scanned.rel_dir;
                        const isDeleting = deletingDir === scanned.rel_dir;
                        return (
                          <div
                            key={scanned.rel_dir}
                            className="flex items-center justify-between gap-3 px-4 py-2"
                          >
                            <div className="flex min-w-0 items-center gap-3">
                              {album?.cover_art_id ? (
                                <img
                                  src={buildCoverUrl(config, album.cover_art_id, 72) ?? undefined}
                                  alt={title}
                                  loading="lazy"
                                  className="h-8 w-8 shrink-0 rounded-[4px] object-cover"
                                />
                              ) : (
                                <Disc3 className="h-4 w-4 shrink-0 text-ink-subtle" />
                              )}
                              <div className="min-w-0">
                                {album ? (
                                  <button
                                    type="button"
                                    onClick={() => navigate({ name: "album", id: album.id })}
                                    className="block max-w-full truncate text-left text-xs font-medium text-ink hover:text-accent-strong"
                                  >
                                    {title}
                                  </button>
                                ) : (
                                  <span className="block truncate text-xs font-medium text-ink">
                                    {title}
                                  </span>
                                )}
                                <span className="text-[10px] text-ink-subtle tabular-nums">
                                  {year ? `${year} · ` : ""}
                                  {scanned.track_count} faixas · {fmtBytes(scanned.total_size_bytes)} ·{" "}
                                  {scanned.audio_format}
                                </span>
                              </div>
                            </div>

                            {isConfirming ? (
                              <div className="inline-flex items-center gap-1">
                                <button
                                  type="button"
                                  disabled={isDeleting}
                                  onClick={() => void handleDeleteSingle(scanned.rel_dir, title)}
                                  className="btn-press rounded-[4px] bg-danger px-2 py-0.5 text-[10px] font-semibold text-white"
                                >
                                  {isDeleting ? "..." : "Confirmar?"}
                                </button>
                                <button
                                  type="button"
                                  onClick={() => setConfirmSingleDir(null)}
                                  className="btn-press text-[10px] text-ink-muted hover:text-ink"
                                >
                                  Cancelar
                                </button>
                              </div>
                            ) : (
                              <button
                                type="button"
                                onClick={() => setConfirmSingleDir(scanned.rel_dir)}
                                className="btn-press inline-flex items-center gap-1 rounded-[4px] border border-border-subtle px-2 py-0.5 text-[10px] text-ink-subtle hover:border-danger/45 hover:text-danger"
                              >
                                <Trash2 className="h-3 w-3" />
                                <span>Remover</span>
                              </button>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )
      ) : /* OFFLINE BODY */ loadingOffline ? (
        <div className="flex items-center justify-center gap-2 rounded-[10px] border border-border-subtle bg-surface py-12 text-xs text-ink-muted">
          <Loader2 className="h-4 w-4 animate-spin text-accent" />
          <span>Carregando snapshot offline...</span>
        </div>
      ) : filteredOfflineAlbums.length === 0 ? (
        <div className="rounded-[10px] border border-border-subtle bg-surface px-6 py-10 text-center text-xs text-ink-subtle">
          Nenhum snapshot salvo ainda para {profile.name}. Conecte o cabo USB uma vez para indexar os álbuns do aparelho.
        </div>
      ) : (
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5">
          {filteredOfflineAlbums.map((album) => (
            <button
              key={album.id}
              type="button"
              onClick={() => navigate({ name: "album", id: album.id })}
              className="btn-press flex flex-col overflow-hidden rounded-[8px] border border-border-subtle bg-surface text-left hover:border-accent-border"
            >
              <div className="relative aspect-square w-full bg-bg">
                {album.cover_art_id ? (
                  <img
                    src={buildCoverUrl(config, album.cover_art_id, 300) ?? undefined}
                    alt={album.name}
                    loading="lazy"
                    className="h-full w-full object-cover"
                  />
                ) : (
                  <div className="flex h-full w-full items-center justify-center text-ink-subtle">
                    <Disc3 className="h-8 w-8" />
                  </div>
                )}
              </div>
              <div className="flex flex-col gap-0.5 p-2.5">
                <span className="truncate text-xs font-semibold text-ink">{album.name}</span>
                <span className="truncate text-[11px] text-ink-muted">
                  {album.artist}
                  {album.year ? ` · ${album.year}` : ""}
                </span>
              </div>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
