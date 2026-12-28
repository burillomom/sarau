import { useEffect, useMemo, useRef, useState } from "react";
import { CheckSquare, HardDrive, Loader2, Upload, X } from "lucide-react";
import type { Album, IpodSyncProgress, PortableProfile } from "../types/protocol";
import { getAlbums, savePortableProfiles } from "../lib/api";
import { isTauriEnvironment } from "../lib/config";
import {
  deviceMatchesPortableProfile,
  findBestDeviceForProfile,
  syncSelectedAlbumsToPortableDevice,
} from "../lib/portableScan";
import { ipodCancelSync, tauriListen } from "../lib/tauriBridge";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { StateNotice } from "../components/StateNotice";

type SortKind = "newest" | "recent" | "frequent" | "alphabetical_name" | "random";

const PAGE_SIZE = 60;

const SORT_OPTIONS: Array<{ id: SortKind; label: string }> = [
  { id: "newest", label: "Recentes" },
  { id: "recent", label: "Tocados" },
  { id: "frequent", label: "Mais ouvidos" },
  { id: "alphabetical_name", label: "A-Z" },
  { id: "random", label: "Aleatório" },
];

const SORT_STORAGE_KEY = "sarau.albums.sortKind";
const VALID_SORT_KINDS = new Set<SortKind>(SORT_OPTIONS.map((o) => o.id));

function readStoredSortKind(): SortKind {
  try {
    const raw = window.localStorage.getItem(SORT_STORAGE_KEY) as SortKind | null;
    if (raw && VALID_SORT_KINDS.has(raw)) return raw;
  } catch {
    // ignore storage errors
  }
  return "newest";
}

function writeStoredSortKind(kind: SortKind): void {
  try {
    window.localStorage.setItem(SORT_STORAGE_KEY, kind);
  } catch {
    // ignore storage errors
  }
}

function profileShortLabel(profile: PortableProfile | undefined): string {
  if (!profile) return "Portátil";
  if (profile.preset === "ipod_rockbox") return "iPod";
  if (profile.preset === "echo_mini") return "Echo Mini";
  if (profile.preset === "sony_walkman") return "Sony";
  return profile.name.slice(0, 12);
}

let lastKind: SortKind = typeof window !== "undefined" ? readStoredSortKind() : "newest";
let cachedList: { hubUrl: string; kind: SortKind; albums: Album[]; hasMore: boolean } | null = null;
let savedScrollTop = 0;

export function AlbumsView() {
  const config = useSarauStore((s) => s.config);
  const portableProfiles = useSarauStore((s) => s.portableProfiles);
  const ipodDevices = useSarauStore((s) => s.ipodDevices);
  const portableDeviceScans = useSarauStore((s) => s.portableDeviceScans);
  const setPortableDeviceScan = useSarauStore((s) => s.setPortableDeviceScan);
  const refreshIpodDevices = useSarauStore((s) => s.refreshIpodDevices);
  const refreshPortableProfiles = useSarauStore((s) => s.refreshPortableProfiles);
  const refreshPortableAlbumDevices = useSarauStore((s) => s.refreshPortableAlbumDevices);

  const isTauri = isTauriEnvironment();
  const containerRef = useRef<HTMLDivElement | null>(null);
  const restoredScrollRef = useRef(false);

  const hasMatchingCache =
    cachedList !== null && cachedList.hubUrl === config.hubUrl && cachedList.kind === lastKind;

  const [kind, setKind] = useState<SortKind>(lastKind);
  const [reloadNonce, setReloadNonce] = useState(0);
  const [albums, setAlbums] = useState<Album[]>(hasMatchingCache && cachedList ? cachedList.albums : []);
  const [hasMore, setHasMore] = useState<boolean>(hasMatchingCache && cachedList ? cachedList.hasMore : false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [loading, setLoading] = useState(!hasMatchingCache);
  const [error, setError] = useState<string | null>(null);

  // Multi-select & direct DAP send state
  const [selectMode, setSelectMode] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(() => new Set());
  const [targetProfileId, setTargetProfileId] = useState<string>(() => {
    const connected = portableProfiles.profiles.find((p) =>
      ipodDevices.some((d) => deviceMatchesPortableProfile(d, p)),
    );
    return connected?.id ?? portableProfiles.active_profile_id;
  });
  const [sending, setSending] = useState(false);
  const [queueBusy, setQueueBusy] = useState(false);
  const [progress, setProgress] = useState<IpodSyncProgress | null>(null);
  const [notice, setNotice] = useState<{ kind: "ok" | "err"; text: string } | null>(null);

  const targetProfile = useMemo(
    () =>
      portableProfiles.profiles.find((p) => p.id === targetProfileId) ??
      portableProfiles.profiles.find((p) => p.id === portableProfiles.active_profile_id) ??
      portableProfiles.profiles[0],
    [portableProfiles, targetProfileId],
  );

  const connectedDevice = useMemo(() => {
    if (!isTauri || !targetProfile) return null;
    return findBestDeviceForProfile(ipodDevices, targetProfile);
  }, [isTauri, ipodDevices, targetProfile]);

  const targetSyncedSet = useMemo(() => {
    const s = new Set<string>(targetProfile?.synced_album_ids ?? []);
    if (targetProfile) {
      const scan = portableDeviceScans[targetProfile.id];
      if (scan) {
        for (const aid of scan.matchedAlbumIds) s.add(aid);
      }
    }
    return s;
  }, [targetProfile, portableDeviceScans]);

  // Subscribe to USB sync progress while sending from AlbumsView.
  useEffect(() => {
    if (!isTauri) return;
    let dispose: (() => void) | null = null;
    void tauriListen<IpodSyncProgress>("ipod-sync-progress", (evt) => {
      setProgress(evt);
    }).then((fn) => {
      dispose = fn;
    });
    return () => {
      dispose?.();
    };
  }, [isTauri]);

  // Keep targetProfileId pointing to a connected DAP when opening select mode.
  useEffect(() => {
    if (!selectMode) return;
    const currentConnected =
      targetProfile && ipodDevices.some((d) => deviceMatchesPortableProfile(d, targetProfile));
    if (!currentConnected) {
      const firstConnected = portableProfiles.profiles.find((p) =>
        ipodDevices.some((d) => deviceMatchesPortableProfile(d, p)),
      );
      if (firstConnected) setTargetProfileId(firstConnected.id);
    }
  }, [selectMode, ipodDevices, portableProfiles.profiles, targetProfile]);

  // Allow Escape to exit select mode quickly (when not actively sending).
  useEffect(() => {
    if (!selectMode || sending) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setSelectMode(false);
        setSelectedIds(new Set());
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [selectMode, sending]);

  const handleSelectKind = (next: SortKind) => {
    const main = containerRef.current?.closest("main");
    savedScrollTop = 0;
    if (main) main.scrollTop = 0;
    if (next === kind) {
      if (next === "random") {
        cachedList = null;
        setReloadNonce((n) => n + 1);
      }
      return;
    }
    lastKind = next;
    writeStoredSortKind(next);
    setKind(next);
  };

  const handleToggleSelectMode = () => {
    if (sending) return;
    if (selectMode) {
      setSelectMode(false);
      setSelectedIds(new Set());
    } else {
      setNotice(null);
      setSelectMode(true);
      void refreshIpodDevices();
    }
  };

  const toggleAlbumSelection = (albumId: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(albumId)) next.delete(albumId);
      else next.add(albumId);
      return next;
    });
  };

  const handleLoadMore = async () => {
    if (loadingMore || !hasMore) return;
    setLoadingMore(true);
    try {
      const nextPage = await getAlbums(config, kind, PAGE_SIZE, albums.length);
      const seen = new Set(albums.map((a) => a.id));
      const merged = [...albums, ...nextPage.filter((a) => !seen.has(a.id))];
      const more = nextPage.length >= PAGE_SIZE;
      cachedList = { hubUrl: config.hubUrl, kind, albums: merged, hasMore: more };
      setAlbums(merged);
      setHasMore(more);
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao carregar mais álbuns.",
      });
    } finally {
      setLoadingMore(false);
    }
  };

  const handleQueueSelected = async () => {
    if (!targetProfile || selectedIds.size === 0) return;
    setQueueBusy(true);
    setNotice(null);
    try {
      const mergedIds = Array.from(
        new Set([...targetProfile.selection.album_ids, ...Array.from(selectedIds)]),
      );
      const nextState = {
        ...portableProfiles,
        profiles: portableProfiles.profiles.map((p) =>
          p.id === targetProfile.id
            ? { ...p, selection: { ...p.selection, album_ids: mergedIds } }
            : p,
        ),
      };
      await savePortableProfiles(config, nextState);
      await Promise.all([refreshPortableProfiles(), refreshPortableAlbumDevices()]);
      setNotice({
        kind: "ok",
        text: `${selectedIds.size} álbum(ns) adicionado(s) à fila de ${targetProfile.name}.`,
      });
      setSelectedIds(new Set());
      setSelectMode(false);
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao adicionar álbuns à fila.",
      });
    } finally {
      setQueueBusy(false);
    }
  };

  const handleSendSelected = async () => {
    if (!targetProfile || !connectedDevice || selectedIds.size === 0) return;
    setSending(true);
    setProgress(null);
    setNotice(null);
    const ids = Array.from(selectedIds);
    try {
      const { report, scan } = await syncSelectedAlbumsToPortableDevice(
        config,
        targetProfile,
        connectedDevice.mount_path,
        ids,
      );
      setPortableDeviceScan(targetProfile.id, scan);
      await Promise.all([
        refreshIpodDevices(),
        refreshPortableProfiles(),
        refreshPortableAlbumDevices(),
      ]);
      if (report.cancelled) {
        setNotice({ kind: "err", text: "Envio cancelado." });
      } else {
        setNotice({
          kind: report.errors.length > 0 && report.copied_tracks === 0 ? "err" : "ok",
          text: `${ids.length} álbum(ns) processado(s) para ${connectedDevice.label}: ${report.copied_tracks} faixa(s) copiada(s), ${report.skipped_tracks} já presente(s).`,
        });
        setSelectedIds(new Set());
        setSelectMode(false);
      }
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Falha ao enviar álbuns selecionados.",
      });
    } finally {
      setSending(false);
      setProgress(null);
    }
  };

  useEffect(() => {
    const hasCache =
      cachedList !== null && cachedList.hubUrl === config.hubUrl && cachedList.kind === kind;

    // On remount with "random", preserve the previous shuffle instead of re-randomizing.
    if (kind === "random" && hasCache && reloadNonce === 0 && cachedList) {
      setAlbums(cachedList.albums);
      setHasMore(cachedList.hasMore);
      setLoading(false);
      setError(null);
      return;
    }

    let cancelled = false;
    const targetCount = hasCache && cachedList ? Math.max(PAGE_SIZE, cachedList.albums.length) : PAGE_SIZE;
    if (hasCache && cachedList) {
      setAlbums(cachedList.albums);
      setHasMore(cachedList.hasMore);
      setLoading(false);
    } else {
      setLoading(true);
    }
    setError(null);

    getAlbums(config, kind, targetCount, 0)
      .then((list) => {
        if (!cancelled) {
          const more = list.length >= targetCount;
          cachedList = { hubUrl: config.hubUrl, kind, albums: list, hasMore: more };
          setAlbums(list);
          setHasMore(more);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          if (!hasCache) {
            setError(err instanceof Error ? err.message : "Erro ao carregar álbuns.");
          }
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, kind, reloadNonce]);

  useEffect(() => {
    const main = containerRef.current?.closest("main");
    if (!main) return;
    const onScroll = () => {
      savedScrollTop = main.scrollTop;
    };
    main.addEventListener("scroll", onScroll, { passive: true });
    return () => {
      main.removeEventListener("scroll", onScroll);
    };
  }, []);

  useEffect(() => {
    if (loading || restoredScrollRef.current) return;
    restoredScrollRef.current = true;
    const main = containerRef.current?.closest("main");
    if (!main || savedScrollTop <= 0) return;
    const target = savedScrollTop;
    const raf = window.requestAnimationFrame(() => {
      main.scrollTop = target;
    });
    return () => window.cancelAnimationFrame(raf);
  }, [loading, albums.length]);

  const allSelected = albums.length > 0 && albums.every((a) => selectedIds.has(a.id));
  const targetShort = profileShortLabel(targetProfile);

  return (
    <div ref={containerRef} className="flex flex-col gap-6 pb-8">
      <header className="flex flex-col justify-between gap-4 border-b border-border pb-4 sm:flex-row sm:items-end">
        <div>
          <div className="flex items-center gap-2.5">
            <span className="sarau-square-dot" aria-hidden="true" />
            <h1 className="text-3xl font-bold tracking-tight text-ink">Álbuns</h1>
          </div>
          <p className="mt-1 text-sm tabular-nums text-ink-muted">
            {loading ? "Carregando…" : `${albums.length} discos carregados`}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleToggleSelectMode}
            disabled={sending}
            className={`btn-press inline-flex items-center gap-1.5 rounded-[8px] border px-3 py-2 text-xs font-semibold whitespace-nowrap ${
              selectMode
                ? "border-accent-border bg-accent-soft text-accent-strong"
                : "border-border-subtle bg-surface text-ink-muted hover:border-border hover:text-ink"
            }`}
          >
            <CheckSquare className="h-3.5 w-3.5" />
            <span>{selectMode ? "Concluir seleção" : "Selecionar"}</span>
          </button>

          <div
            className="flex flex-wrap items-center gap-1 rounded-[8px] border border-border-subtle bg-surface p-1"
            role="tablist"
            aria-label="Ordenação de álbuns"
          >
            {SORT_OPTIONS.map((opt) => (
              <button
                key={opt.id}
                type="button"
                role="tab"
                aria-selected={kind === opt.id}
                onClick={() => handleSelectKind(opt.id)}
                className={`btn-press rounded-[5px] px-3 py-1.5 text-xs font-medium whitespace-nowrap ${
                  kind === opt.id
                    ? "bg-accent text-accent-ink"
                    : "text-ink-muted hover:bg-surface-hover hover:text-ink"
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>
        </div>
      </header>

      {notice && (
        <div
          className={`flex items-center justify-between gap-3 rounded-[6px] border px-3.5 py-2.5 text-xs font-medium ${
            notice.kind === "ok"
              ? "border-ok/35 bg-ok-soft text-ok"
              : "border-danger/35 bg-danger-soft text-danger"
          }`}
        >
          <span>{notice.text}</span>
          <button type="button" onClick={() => setNotice(null)} aria-label="Fechar aviso">
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      )}

      {/* Sticky multi-select action bar */}
      {selectMode && (
        <section className="sticky top-2 z-20 flex flex-col gap-2.5 rounded-[10px] border border-accent-border bg-surface-elevated p-3 shadow-lg">
          <div className="flex flex-wrap items-center justify-between gap-2.5">
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <button
                type="button"
                disabled={sending || albums.length === 0}
                onClick={() =>
                  setSelectedIds(allSelected ? new Set() : new Set(albums.map((a) => a.id)))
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
                  {allSelected ? "Desmarcar tudo" : `Selecionar tudo (${albums.length})`}
                </span>
              </button>

              <button
                type="button"
                disabled={sending || albums.length === 0}
                onClick={() =>
                  setSelectedIds(
                    new Set(albums.filter((a) => !targetSyncedSet.has(a.id)).map((a) => a.id)),
                  )
                }
                className="btn-press rounded-[5px] border border-border-subtle bg-bg px-2.5 py-1 font-medium text-ink-muted hover:text-ink"
              >
                Só fora do aparelho
              </button>

              {selectedIds.size > 0 && (
                <button
                  type="button"
                  disabled={sending}
                  onClick={() => setSelectedIds(new Set())}
                  className="btn-press px-1.5 py-1 font-medium text-accent-strong hover:underline"
                >
                  Limpar ({selectedIds.size})
                </button>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {portableProfiles.profiles.length > 0 && (
                <div className="inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-bg px-2 py-1 text-xs">
                  <span
                    className={`h-1.5 w-1.5 shrink-0 rounded-full ${
                      connectedDevice ? "bg-ok" : "bg-ink-subtle/40"
                    }`}
                    aria-hidden="true"
                  />
                  <select
                    value={targetProfile?.id ?? ""}
                    disabled={sending}
                    onChange={(e) => setTargetProfileId(e.target.value)}
                    aria-label="Perfil portátil de destino"
                    className="bg-transparent text-xs font-medium text-ink focus:outline-none"
                  >
                    {portableProfiles.profiles.map((p) => {
                      const online = ipodDevices.some((d) => deviceMatchesPortableProfile(d, p));
                      return (
                        <option key={p.id} value={p.id} className="bg-surface text-ink">
                          {p.name}
                          {online ? " (Conectado)" : ""}
                        </option>
                      );
                    })}
                  </select>
                </div>
              )}

              <button
                type="button"
                disabled={selectedIds.size === 0 || queueBusy || sending || !targetProfile}
                onClick={() => void handleQueueSelected()}
                className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-surface px-3 py-1.5 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
              >
                {queueBusy ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
                ) : (
                  <HardDrive className="h-3.5 w-3.5 text-accent" />
                )}
                <span>+ Fila ({targetShort})</span>
              </button>

              {connectedDevice &&
                (sending ? (
                  <button
                    type="button"
                    onClick={() => ipodCancelSync()}
                    className="btn-press inline-flex items-center gap-1.5 rounded-[6px] bg-danger px-3 py-1.5 text-xs font-semibold text-white"
                  >
                    <X className="h-3.5 w-3.5" />
                    <span>Cancelar</span>
                  </button>
                ) : (
                  <button
                    type="button"
                    disabled={selectedIds.size === 0}
                    onClick={() => void handleSendSelected()}
                    className="btn-press inline-flex items-center gap-1.5 rounded-[6px] bg-accent px-3.5 py-1.5 text-xs font-semibold text-accent-ink hover:bg-accent-strong disabled:opacity-50"
                  >
                    <Upload className="h-3.5 w-3.5" />
                    <span>
                      Enviar {selectedIds.size > 0 ? `${selectedIds.size} ` : ""}p/{" "}
                      {connectedDevice.label}
                    </span>
                  </button>
                ))}
            </div>
          </div>

          {sending && progress && (
            <div className="flex flex-col gap-1 border-t border-border-subtle pt-2">
              <div className="flex items-center justify-between gap-2 text-[11px]">
                <span className="flex min-w-0 items-center gap-1.5 text-ink">
                  <Loader2 className="h-3 w-3 shrink-0 animate-spin text-accent" />
                  <span className="truncate">{progress.current_item}</span>
                </span>
                <span className="shrink-0 text-ink-muted tabular-nums">
                  {progress.done}/{progress.total}
                </span>
              </div>
              <div className="h-1.5 w-full overflow-hidden rounded-[2px] bg-bg">
                <div
                  className="h-full bg-accent transition-all duration-200"
                  style={{
                    width: `${progress.total > 0 ? Math.round((progress.done / progress.total) * 100) : 0}%`,
                  }}
                />
              </div>
            </div>
          )}
        </section>
      )}

      {loading ? (
        <StateNotice kind="loading" message="Carregando álbuns…" />
      ) : error ? (
        <StateNotice kind="error" title="Falha ao listar álbuns" message={error} showConfigure />
      ) : albums.length === 0 ? (
        <StateNotice kind="empty" message="Nenhum álbum encontrado." />
      ) : (
        <>
          <div className="album-grid">
            {albums.map((album, idx) => (
              <AlbumCard
                key={album.id}
                album={album}
                priority={idx < 4}
                selectable={selectMode}
                selected={selectedIds.has(album.id)}
                onToggleSelect={toggleAlbumSelection}
              />
            ))}
          </div>

          {hasMore && (
            <div className="flex justify-center pt-2">
              <button
                type="button"
                disabled={loadingMore}
                onClick={() => void handleLoadMore()}
                className="btn-press inline-flex items-center gap-2 rounded-[8px] border border-border bg-surface px-5 py-2 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
              >
                {loadingMore && <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />}
                <span>Carregar mais álbuns</span>
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
