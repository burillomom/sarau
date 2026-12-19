import { useEffect, useState } from "react";
import { ArrowLeft, Mic2 } from "lucide-react";
import type { ArtistDetail } from "../types/protocol";
import { getArtistDetail } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";

export function ArtistDetailView({ id }: { id: string }) {
  const config = useSarauStore((s) => s.config);
  const goBack = useSarauStore((s) => s.goBack);
  const [detail, setDetail] = useState<ArtistDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getArtistDetail(config, id)
      .then((data) => {
        if (!cancelled) {
          setDetail(data);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar artista.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, id]);

  if (loading) return <StateNotice kind="loading" message="Carregando artista..." />;
  if (error || !detail) {
    return <StateNotice kind="error" title="Artista indisponível" message={error ?? "Erro"} />;
  }

  return (
    <div className="flex flex-col gap-8">
      <button
        type="button"
        onClick={goBack}
        className="btn-press inline-flex w-fit items-center gap-2 rounded-md text-sm text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="h-4 w-4" />
        <span>Voltar</span>
      </button>

      <header className="flex flex-col gap-6 sm:flex-row sm:items-end">
        <div className="h-36 w-36 shrink-0 overflow-hidden rounded-full bg-surface-elevated">
          {detail.artist.cover_art_id ? (
            <Artwork
              coverId={detail.artist.cover_art_id}
              alt={detail.artist.name}
              size={400}
              className="h-full w-full"
            />
          ) : (
            <div className="flex h-full w-full items-center justify-center text-ink-subtle">
              <Mic2 className="h-12 w-12" />
            </div>
          )}
        </div>

        <div>
          <span className="text-xs font-medium text-ink-subtle">Artista</span>
          <h1 className="mt-1 text-3xl font-semibold tracking-tight text-ink sm:text-4xl">
            {detail.artist.name}
          </h1>
          <p className="mt-1 text-sm text-ink-muted tabular-nums">
            {detail.albums.length} {detail.albums.length === 1 ? "álbum" : "álbuns"}
          </p>
        </div>
      </header>

      <section className="flex flex-col gap-4">
        <h2 className="text-lg font-semibold tracking-tight text-ink">Discografia</h2>
        {detail.albums.length === 0 ? (
          <StateNotice kind="empty" message="Nenhum álbum listado para este artista." />
        ) : (
          <div className="album-grid">
            {detail.albums.map((album) => (
              <AlbumCard key={album.id} album={album} />
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
