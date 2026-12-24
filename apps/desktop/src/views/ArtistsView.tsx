import { useEffect, useState } from "react";
import { Mic2 } from "lucide-react";
import type { Artist } from "../types/protocol";
import { getArtists } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";

export function ArtistsView() {
  const config = useSarauStore((s) => s.config);
  const navigate = useSarauStore((s) => s.navigate);
  const [artists, setArtists] = useState<Artist[]>([]);
  const [filter, setFilter] = useState("");
  const [sort, setSort] = useState<"name" | "albums">("name");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getArtists(config)
      .then((list) => {
        if (!cancelled) {
          setArtists(list);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar artistas.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config]);

  const filtered = (filter.trim()
    ? artists.filter((a) => a.name.toLowerCase().includes(filter.trim().toLowerCase()))
    : [...artists]
  ).sort((a, b) =>
    sort === "albums"
      ? b.album_count - a.album_count || a.name.localeCompare(b.name)
      : a.name.localeCompare(b.name),
  );

  return (
    <div className="flex flex-col gap-6 pb-8">
      <header className="flex flex-col justify-between gap-4 border-b border-border pb-4 sm:flex-row sm:items-end">
        <div>
          <div className="flex items-center gap-2.5">
            <span className="sarau-square-dot" aria-hidden="true" />
            <h1 className="text-3xl font-bold tracking-tight text-ink">Artistas</h1>
          </div>
          <p className="mt-1 text-sm tabular-nums text-ink-muted">
            {loading ? "Carregando…" : `${filtered.length} artistas`}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="flex items-center gap-1 rounded-[8px] border border-border-subtle bg-surface p-1">
            {(
              [
                ["name", "A-Z"],
                ["albums", "Mais álbuns"],
              ] as const
            ).map(([mode, label]) => (
              <button
                key={mode}
                type="button"
                onClick={() => setSort(mode)}
                className={`btn-press rounded-[5px] px-3 py-1 text-xs font-medium whitespace-nowrap ${
                  sort === mode ? "bg-accent text-accent-ink" : "text-ink-muted hover:text-ink"
                }`}
              >
                {label}
              </button>
            ))}
          </div>
          <input
            type="search"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
            placeholder="Filtrar artistas…"
            className="w-full rounded-[6px] border border-border bg-surface px-3.5 py-2 text-sm text-ink placeholder:text-ink-subtle sm:w-56"
          />
        </div>
      </header>

      {loading ? (
        <StateNotice kind="loading" message="Carregando artistas…" />
      ) : error ? (
        <StateNotice kind="error" title="Falha ao listar artistas" message={error} showConfigure />
      ) : filtered.length === 0 ? (
        <StateNotice kind="empty" message="Nenhum artista encontrado." />
      ) : (
        <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5">
          {filtered.map((artist, idx) => (
            <button
              key={artist.id}
              type="button"
              onClick={() => navigate({ name: "artist", id: artist.id })}
              className="group flex min-w-0 flex-col items-start gap-2 text-left"
            >
              <div className="aspect-square w-full overflow-hidden rounded-[8px] border border-border-subtle bg-surface-elevated transition-[border-color] duration-200 group-hover:border-accent-border">
                {artist.cover_art_id ? (
                  <Artwork
                    coverId={artist.cover_art_id}
                    alt={artist.name}
                    size={320}
                    priority={idx < 5}
                    className="h-full w-full"
                  />
                ) : (
                  <div className="flex h-full w-full items-center justify-center text-ink-subtle">
                    <Mic2 className="h-8 w-8" />
                  </div>
                )}
              </div>
              <div className="w-full min-w-0">
                <div className="truncate text-sm font-semibold text-ink group-hover:text-accent-strong">
                  {artist.name}
                </div>
                <div className="text-xs tabular-nums text-ink-muted">
                  {artist.album_count} {artist.album_count === 1 ? "álbum" : "álbuns"}
                </div>
              </div>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
