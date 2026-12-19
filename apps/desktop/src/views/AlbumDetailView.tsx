import { useEffect, useState } from "react";
import { ArrowLeft, Heart, ListPlus, Play, Shuffle } from "lucide-react";
import type { AlbumDetail } from "../types/protocol";
import { getAlbumDetail } from "../lib/api";
import { formatTotalDuration } from "../lib/format";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";
import { TrackRow } from "../components/TrackRow";

export function AlbumDetailView({ id }: { id: string }) {
  const config = useSarauStore((s) => s.config);
  const playTracks = useSarauStore((s) => s.playTracks);
  const sendCommand = useSarauStore((s) => s.sendCommand);
  const toggleStar = useSarauStore((s) => s.toggleStar);
  const navigate = useSarauStore((s) => s.navigate);
  const goBack = useSarauStore((s) => s.goBack);

  const [detail, setDetail] = useState<AlbumDetail | null>(null);
  const [starred, setStarred] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getAlbumDetail(config, id)
      .then((data) => {
        if (!cancelled) {
          setDetail(data);
          setStarred(data.album.starred);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar álbum.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, id]);

  if (loading) return <StateNotice kind="loading" message="Carregando álbum..." />;
  if (error || !detail) {
    return <StateNotice kind="error" title="Álbum indisponível" message={error ?? "Erro"} />;
  }

  const { album, tracks } = detail;

  const handleShufflePlay = () => {
    if (tracks.length === 0) return;
    sendCommand({ action: "set_shuffle", enabled: true });
    const startIdx = Math.floor(Math.random() * tracks.length);
    playTracks(tracks, startIdx);
  };

  const handleStar = async () => {
    const prev = starred;
    setStarred(!prev);
    const result = await toggleStar(album.id, prev);
    setStarred(result);
  };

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
        <div
          className="aspect-square w-44 shrink-0 overflow-hidden rounded-xl bg-surface-elevated sm:w-52"
          style={{ boxShadow: "var(--shadow-cover)" }}
        >
          <Artwork coverId={album.cover_art_id} alt={album.name} size={600} className="h-full w-full" />
        </div>

        <div className="flex min-w-0 flex-col gap-2">
          <span className="text-xs font-medium text-ink-subtle">Álbum</span>
          <h1 className="text-3xl font-semibold tracking-tight text-ink sm:text-4xl">
            {album.name}
          </h1>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-ink-muted">
            <button
              type="button"
              onClick={() => {
                if (album.artist_id) navigate({ name: "artist", id: album.artist_id });
              }}
              className="font-medium text-ink hover:underline"
            >
              {album.artist}
            </button>
            {album.year && <span className="tabular-nums">{album.year}</span>}
            <span className="tabular-nums">
              {tracks.length} {tracks.length === 1 ? "faixa" : "faixas"}
            </span>
            <span className="tabular-nums">{formatTotalDuration(album.duration_ms)}</span>
          </div>

          <div className="mt-3 flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={() => playTracks(tracks, 0)}
              disabled={tracks.length === 0}
              className="btn-press inline-flex items-center gap-2 rounded-full bg-accent px-5 py-2.5 text-sm font-semibold text-accent-ink hover:bg-accent-strong"
            >
              <Play className="h-4 w-4 fill-current" />
              <span>Tocar</span>
            </button>

            <button
              type="button"
              onClick={handleShufflePlay}
              disabled={tracks.length === 0}
              className="btn-press inline-flex items-center gap-2 rounded-full border border-border bg-surface px-4 py-2.5 text-sm font-medium text-ink hover:bg-surface-hover"
            >
              <Shuffle className="h-4 w-4" />
              <span>Aleatório</span>
            </button>

            <button
              type="button"
              onClick={() => sendCommand({ action: "add_to_queue", tracks })}
              disabled={tracks.length === 0}
              aria-label="Adicionar álbum à fila"
              title="Adicionar à fila"
              className="btn-press inline-flex h-10 w-10 items-center justify-center rounded-full border border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <ListPlus className="h-4 w-4" />
            </button>

            <button
              type="button"
              onClick={handleStar}
              aria-label={starred ? "Remover álbum dos favoritos" : "Favoritar álbum"}
              className={`btn-press inline-flex h-10 w-10 items-center justify-center rounded-full border border-border bg-surface hover:bg-surface-hover ${
                starred ? "text-accent" : "text-ink-muted hover:text-ink"
              }`}
            >
              <Heart className={`h-4 w-4 ${starred ? "fill-current" : ""}`} />
            </button>
          </div>
        </div>
      </header>

      <div className="flex flex-col">
        <div className="grid grid-cols-[2rem_minmax(0,1fr)_auto_auto_3.5rem] gap-3 border-b border-border-subtle px-3 pb-2 text-xs font-medium text-ink-subtle">
          <span className="text-center">#</span>
          <span>Título</span>
          <span className="hidden lg:block">Formato</span>
          <span />
          <span className="text-right">Duração</span>
        </div>
        <div className="mt-1 flex flex-col">
          {tracks.map((track, idx) => (
            <TrackRow
              key={track.id}
              track={track}
              index={idx}
              allTracks={tracks}
              showAlbum={false}
            />
          ))}
        </div>
      </div>
    </div>
  );
}
