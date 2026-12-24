import { useEffect, useState } from "react";
import { Play } from "lucide-react";
import type { StarredItems } from "../types/protocol";
import { getStarred } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { StateNotice } from "../components/StateNotice";
import { TrackRow } from "../components/TrackRow";

export function FavoritesView() {
  const config = useSarauStore((s) => s.config);
  const playTracks = useSarauStore((s) => s.playTracks);
  const [starred, setStarred] = useState<StarredItems | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getStarred(config)
      .then((data) => {
        if (!cancelled) {
          setStarred(data);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar favoritos.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config]);

  if (loading) return <StateNotice kind="loading" message="Carregando favoritos..." />;
  if (error || !starred) {
    return <StateNotice kind="error" title="Erro ao carregar favoritos" message={error ?? "Erro"} showConfigure />;
  }

  const isEmpty = starred.albums.length === 0 && starred.tracks.length === 0;

  return (
    <div className="flex flex-col gap-10">
      <header className="flex items-end justify-between gap-4">
        <div>
          <h1 className="text-3xl font-semibold tracking-tight text-ink">Favoritos</h1>
          <p className="mt-1 text-sm text-ink-muted tabular-nums">
            {starred.tracks.length} faixas e {starred.albums.length} álbuns
          </p>
        </div>

        {starred.tracks.length > 0 && (
          <button
            type="button"
            onClick={() => playTracks(starred.tracks, 0)}
            className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-5 py-2 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
          >
            <Play className="h-4 w-4 fill-current" />
            <span>Tocar faixas</span>
          </button>
        )}
      </header>

      {isEmpty ? (
        <StateNotice
          kind="empty"
          title="Nenhum favorito ainda"
          message="Marque músicas ou álbuns com o ícone de coração para reuni-los aqui."
        />
      ) : (
        <>
          {starred.albums.length > 0 && (
            <section className="flex flex-col gap-4">
              <h2 className="text-lg font-semibold tracking-tight text-ink">Álbuns</h2>
              <div className="album-grid">
                {starred.albums.map((album) => (
                  <AlbumCard key={album.id} album={album} />
                ))}
              </div>
            </section>
          )}

          {starred.tracks.length > 0 && (
            <section className="flex flex-col gap-3">
              <h2 className="text-lg font-semibold tracking-tight text-ink">Músicas</h2>
              <div className="flex flex-col">
                {starred.tracks.map((track, idx) => (
                  <TrackRow
                    key={track.id}
                    track={track}
                    index={idx}
                    allTracks={starred.tracks}
                    onStarChanged={(id, next) => {
                      if (!next) {
                        setStarred((prev) =>
                          prev
                            ? { ...prev, tracks: prev.tracks.filter((t) => t.id !== id) }
                            : prev,
                        );
                      }
                    }}
                  />
                ))}
              </div>
            </section>
          )}
        </>
      )}
    </div>
  );
}
