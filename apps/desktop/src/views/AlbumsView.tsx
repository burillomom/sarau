import { useEffect, useState } from "react";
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
  { id: "alphabetical_name", label: "A–Z" },
  { id: "random", label: "Aleatório" },
];

export function AlbumsView() {
  const config = useSarauStore((s) => s.config);
  const [kind, setKind] = useState<SortKind>("newest");
  const [albums, setAlbums] = useState<Album[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getAlbums(config, kind, 60, 0)
      .then((list) => {
        if (!cancelled) {
          setAlbums(list);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar álbuns.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, kind]);

  return (
    <div className="flex flex-col gap-6">
      <header className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <h1 className="text-3xl font-semibold tracking-tight text-ink">Álbuns</h1>
          <p className="mt-1 text-sm text-ink-muted tabular-nums">
            {loading ? "Carregando..." : `${albums.length} exibidos`}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-1.5" role="tablist" aria-label="Ordenação de álbuns">
          {SORT_OPTIONS.map((opt) => (
            <button
              key={opt.id}
              type="button"
              role="tab"
              aria-selected={kind === opt.id}
              onClick={() => setKind(opt.id)}
              className={`btn-press rounded-full px-3.5 py-1.5 text-xs font-medium ${
                kind === opt.id
                  ? "bg-accent text-accent-ink"
                  : "bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </header>

      {loading ? (
        <StateNotice kind="loading" message="Carregando álbuns..." />
      ) : error ? (
        <StateNotice kind="error" title="Falha ao listar álbuns" message={error} showConfigure />
      ) : albums.length === 0 ? (
        <StateNotice kind="empty" message="Nenhum álbum encontrado." />
      ) : (
        <div className="album-grid">
          {albums.map((album) => (
            <AlbumCard key={album.id} album={album} />
          ))}
        </div>
      )}
    </div>
  );
}
