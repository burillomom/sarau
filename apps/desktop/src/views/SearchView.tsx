import { useEffect, useRef, useState } from "react";
import { Search as SearchIcon } from "lucide-react";
import type { SearchResults } from "../types/protocol";
import { searchLibrary } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { StateNotice } from "../components/StateNotice";
import { TrackRow } from "../components/TrackRow";

export function SearchView({ initialQuery = "" }: { initialQuery?: string }) {
  const config = useSarauStore((s) => s.config);
  const navigate = useSarauStore((s) => s.navigate);
  const [query, setQuery] = useState(initialQuery);
  const [results, setResults] = useState<SearchResults | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  useEffect(() => {
    const trimmed = query.trim();
    if (!trimmed) {
      setResults(null);
      setError(null);
      return;
    }

    let cancelled = false;
    const timer = window.setTimeout(() => {
      setLoading(true);
      setError(null);
      searchLibrary(config, trimmed)
        .then((data) => {
          if (!cancelled) {
            setResults(data);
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

  const noMatches =
    results &&
    results.artists.length === 0 &&
    results.albums.length === 0 &&
    results.tracks.length === 0;

  return (
    <div className="flex flex-col gap-8">
      <header className="flex flex-col gap-4">
        <h1 className="text-3xl font-semibold tracking-tight text-ink">Buscar</h1>
        <div className="relative max-w-xl">
          <SearchIcon className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-ink-subtle" />
          <input
            ref={inputRef}
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Artistas, álbuns ou faixas..."
            className="w-full rounded-xl border border-border bg-surface py-3 pr-4 pl-10 text-sm text-ink placeholder:text-ink-subtle"
          />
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
