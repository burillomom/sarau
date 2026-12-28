import { useEffect, useRef, useState } from "react";
import type { Album } from "../types/protocol";
import { getAlbums } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { StateNotice } from "../components/StateNotice";

type SortKind = "newest" | "recent" | "frequent" | "alphabetical_name" | "random";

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

let lastKind: SortKind = typeof window !== "undefined" ? readStoredSortKind() : "newest";
let cachedList: { hubUrl: string; kind: SortKind; albums: Album[] } | null = null;
let savedScrollTop = 0;

export function AlbumsView() {
  const config = useSarauStore((s) => s.config);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const restoredScrollRef = useRef(false);

  const hasMatchingCache =
    cachedList !== null && cachedList.hubUrl === config.hubUrl && cachedList.kind === lastKind;

  const [kind, setKind] = useState<SortKind>(lastKind);
  const [reloadNonce, setReloadNonce] = useState(0);
  const [albums, setAlbums] = useState<Album[]>(hasMatchingCache && cachedList ? cachedList.albums : []);
  const [loading, setLoading] = useState(!hasMatchingCache);
  const [error, setError] = useState<string | null>(null);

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

  useEffect(() => {
    const hasCache =
      cachedList !== null && cachedList.hubUrl === config.hubUrl && cachedList.kind === kind;

    // On remount with "random", preserve the previous shuffle instead of re-randomizing.
    if (kind === "random" && hasCache && reloadNonce === 0 && cachedList) {
      setAlbums(cachedList.albums);
      setLoading(false);
      setError(null);
      return;
    }

    let cancelled = false;
    if (hasCache && cachedList) {
      setAlbums(cachedList.albums);
      setLoading(false);
    } else {
      setLoading(true);
    }
    setError(null);

    getAlbums(config, kind, 60, 0)
      .then((list) => {
        if (!cancelled) {
          cachedList = { hubUrl: config.hubUrl, kind, albums: list };
          setAlbums(list);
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

  return (
    <div ref={containerRef} className="flex flex-col gap-6 pb-8">
      <header className="flex flex-col justify-between gap-4 border-b border-border pb-4 sm:flex-row sm:items-end">
        <div>
          <div className="flex items-center gap-2.5">
            <span className="sarau-square-dot" aria-hidden="true" />
            <h1 className="text-3xl font-bold tracking-tight text-ink">Álbuns</h1>
          </div>
          <p className="mt-1 text-sm tabular-nums text-ink-muted">
            {loading ? "Carregando…" : `${albums.length} discos no acervo`}
          </p>
        </div>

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
      </header>

      {loading ? (
        <StateNotice kind="loading" message="Carregando álbuns…" />
      ) : error ? (
        <StateNotice kind="error" title="Falha ao listar álbuns" message={error} showConfigure />
      ) : albums.length === 0 ? (
        <StateNotice kind="empty" message="Nenhum álbum encontrado." />
      ) : (
        <div className="album-grid">
          {albums.map((album, idx) => (
            <AlbumCard key={album.id} album={album} priority={idx < 4} />
          ))}
        </div>
      )}
    </div>
  );
}
