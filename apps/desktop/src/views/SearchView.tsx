import { useEffect, useRef, useState } from "react";
import { Play, Quote, RefreshCw, Search as SearchIcon } from "lucide-react";
import type {
  LyricsIndexStatus,
  LyricsSearchHit,
  LyricsSearchResponse,
  SearchResults,
  Track,
} from "../types/protocol";
import {
  getAlbumDetail,
  getLyricsIndexStatus,
  searchLibrary,
  searchLyrics,
  startLyricsIndex,
} from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";
import { TrackRow } from "../components/TrackRow";

export function SearchView({ initialQuery = "" }: { initialQuery?: string }) {
  const config = useSarauStore((s) => s.config);
  const navigate = useSarauStore((s) => s.navigate);
  const playTracks = useSarauStore((s) => s.playTracks);
  const [query, setQuery] = useState(initialQuery);
  const [results, setResults] = useState<SearchResults | null>(null);
  const [lyricsRes, setLyricsRes] = useState<LyricsSearchResponse | null>(null);
  const [indexStatus, setIndexStatus] = useState<LyricsIndexStatus | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
    let cancelled = false;
    getLyricsIndexStatus(config)
      .then((s) => {
        if (!cancelled) setIndexStatus(s);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [config]);

  useEffect(() => {
    if (!indexStatus?.running) return;
    let cancelled = false;
    const id = window.setInterval(() => {
      getLyricsIndexStatus(config)
        .then((s) => {
          if (!cancelled) setIndexStatus(s);
        })
        .catch(() => {});
    }, 2000);
    return () => {
      cancelled = true;
      window.clearInterval(id);
    };
  }, [config, indexStatus?.running]);

  useEffect(() => {
    const trimmed = query.trim();
    if (!trimmed) {
      setResults(null);
      setLyricsRes(null);
      setError(null);
      return;
    }

    let cancelled = false;
    const timer = window.setTimeout(() => {
      setLoading(true);
      setError(null);
      const lyricsPromise =
        trimmed.length >= 3
          ? searchLyrics(config, trimmed, 12).catch(() => null)
          : Promise.resolve(null);

      Promise.all([searchLibrary(config, trimmed), lyricsPromise])
        .then(([data, lyr]) => {
          if (!cancelled) {
            setResults(data);
            setLyricsRes(lyr);
            setLoading(false);
          }
        })
        .catch((err) => {
          if (!cancelled) {
            setError(err instanceof Error ? err.message : "Erro ao buscar.");
            setLoading(false);
          }
        });
    }, 220);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [config, query]);

  const handleStartIndex = async () => {
    try {
      const status = await startLyricsIndex(config);
      setIndexStatus(status);
    } catch {
      // non-fatal
    }
  };

  const handlePlayLyricHit = async (hit: LyricsSearchHit) => {
    if (hit.album_id) {
      try {
        const detail = await getAlbumDetail(config, hit.album_id);
        const idx = detail.tracks.findIndex((t) => t.id === hit.track_id);
        if (idx >= 0) {
          playTracks(detail.tracks, idx);
          return;
        }
      } catch {
        // fallback below
      }
    }
    const synthetic: Track = {
      id: hit.track_id,
      title: hit.title,
      artist: hit.artist,
      artist_id: hit.artist_id ?? null,
      album: hit.album,
      album_id: hit.album_id ?? null,
      duration_ms: 0,
      track_number: null,
      disc_number: null,
      year: null,
      cover_art_id: hit.cover_art_id ?? null,
      content_type: null,
      suffix: null,
      bit_rate: null,
      starred: false,
    };
    playTracks([synthetic], 0);
  };

  const lyricHits = lyricsRes?.hits ?? [];
  const indexedCount = indexStatus?.indexed_count ?? lyricsRes?.indexed_count ?? 0;

  const noMatches =
    results &&
    results.artists.length === 0 &&
    results.albums.length === 0 &&
    results.tracks.length === 0 &&
    lyricHits.length === 0;

  return (
    <div className="flex flex-col gap-8">
      <header className="flex flex-col gap-4">
        <h1 className="text-3xl font-semibold tracking-tight text-ink">Buscar</h1>
        <div className="flex flex-wrap items-center gap-3">
          <div className="relative w-full max-w-xl">
            <SearchIcon className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-ink-subtle" />
            <input
              ref={inputRef}
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Artistas, álbuns, faixas ou trechos de letra..."
              className="w-full rounded-xl border border-border bg-surface py-3 pr-4 pl-10 text-sm text-ink placeholder:text-ink-subtle"
            />
          </div>

          <div className="flex items-center gap-2">
            <span className="rounded-full border border-border-subtle bg-surface px-3 py-1 font-mono text-[11px] text-ink-subtle">
              {indexStatus?.running
                ? `Indexando ${indexStatus.processed_albums}/${indexStatus.total_albums || "…"} · ${indexedCount} letras`
                : `${indexedCount} letras indexadas`}
            </span>
            <button
              type="button"
              onClick={handleStartIndex}
              disabled={indexStatus?.running}
              className="btn-press inline-flex items-center gap-1.5 rounded-full border border-border bg-surface px-3 py-1 text-xs font-medium text-ink hover:bg-surface-hover disabled:opacity-50"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 text-accent ${indexStatus?.running ? "animate-spin" : ""}`}
              />
              <span>{indexStatus?.running ? "Indexando..." : "Indexar letras"}</span>
            </button>
          </div>
        </div>
      </header>

      {!query.trim() ? (
        <p className="text-sm text-ink-muted">
          Digite um termo para pesquisar em toda a sua biblioteca do Navidrome.
        </p>
      ) : loading ? (
        <StateNotice kind="loading" message="Buscando..." />
      ) : error ? (
        <StateNotice kind="error" title="Falha na busca" message={error} showConfigure />
      ) : noMatches ? (
        <StateNotice
          kind="empty"
          title="Nenhum resultado"
          message={`Nada encontrado para "${query.trim()}".`}
        />
      ) : (
        results && (
          <div className="flex flex-col gap-10">
            {results.artists.length > 0 && (
              <section className="flex flex-col gap-3">
                <h2 className="text-lg font-semibold tracking-tight text-ink">Artistas</h2>
                <div className="flex flex-wrap gap-2">
                  {results.artists.map((artist) => (
                    <button
                      key={artist.id}
                      type="button"
                      onClick={() => navigate({ name: "artist", id: artist.id })}
                      className="btn-press rounded-full border border-border bg-surface px-4 py-1.5 text-sm font-medium text-ink hover:bg-surface-hover"
                    >
                      {artist.name}
                    </button>
                  ))}
                </div>
              </section>
            )}

            {results.albums.length > 0 && (
              <section className="flex flex-col gap-4">
                <h2 className="text-lg font-semibold tracking-tight text-ink">Álbuns</h2>
                <div className="album-grid">
                  {results.albums.slice(0, 12).map((album) => (
                    <AlbumCard key={album.id} album={album} />
                  ))}
                </div>
              </section>
            )}

            {lyricHits.length > 0 && (
              <section className="flex flex-col gap-3">
                <h2 className="flex items-center gap-2 text-lg font-semibold tracking-tight text-ink">
                  <Quote className="h-4 w-4 text-accent" />
                  <span>Nas letras</span>
                </h2>
                <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
                  {lyricHits.map((hit) => (
                    <div
                      key={hit.track_id}
                      className="group flex items-start gap-3 rounded-xl border border-border-subtle bg-surface p-3 hover:bg-surface-hover"
                    >
                      <button
                        type="button"
                        onClick={() => handlePlayLyricHit(hit)}
                        className="relative h-14 w-14 shrink-0 overflow-hidden rounded-lg bg-surface-elevated"
                        aria-label={`Tocar ${hit.title}`}
                      >
                        <Artwork
                          coverId={hit.cover_art_id ?? null}
                          alt={hit.album}
                          size={120}
                          className="h-full w-full"
                        />
                        <span className="absolute inset-0 flex items-center justify-center bg-black/45 opacity-0 transition-opacity group-hover:opacity-100">
                          <Play className="h-5 w-5 fill-white text-white" />
                        </span>
                      </button>
                      <div className="min-w-0 flex-1">
                        <div className="flex items-baseline justify-between gap-2">
                          <button
                            type="button"
                            onClick={() => handlePlayLyricHit(hit)}
                            className="truncate text-sm font-semibold text-ink hover:underline"
                          >
                            {hit.title}
                          </button>
                          <span className="shrink-0 truncate text-[11px] text-ink-subtle">
                            {hit.artist}
                          </span>
                        </div>
                        <p className="mt-1 font-serif text-[13px] leading-snug text-accent">
                          “{hit.matched_line}”
                        </p>
                        {(hit.prev_line || hit.next_line) && (
                          <p className="mt-0.5 truncate text-[11px] text-ink-subtle">
                            {[hit.prev_line, hit.next_line].filter(Boolean).join(" · ")}
                          </p>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              </section>
            )}

            {results.tracks.length > 0 && (
              <section className="flex flex-col gap-3">
                <h2 className="text-lg font-semibold tracking-tight text-ink">Músicas</h2>
                <div className="flex flex-col">
                  {results.tracks.map((track, idx) => (
                    <TrackRow
                      key={track.id}
                      track={track}
                      index={idx}
                      allTracks={results.tracks}
                    />
                  ))}
                </div>
              </section>
            )}
          </div>
        )
      )}
    </div>
  );
}
