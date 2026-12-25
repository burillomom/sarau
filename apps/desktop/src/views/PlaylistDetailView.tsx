import { useEffect, useState } from "react";
import { ArrowLeft, HardDrive, ListMusic, ListPlus, Play, Shuffle } from "lucide-react";
import type { PlaylistDetail } from "../types/protocol";
import { getPlaylistDetail } from "../lib/api";
import { formatTotalDuration } from "../lib/format";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";
import { TrackRow } from "../components/TrackRow";

export function PlaylistDetailView({ id }: { id: string }) {
  const config = useSarauStore((s) => s.config);
  const playTracks = useSarauStore((s) => s.playTracks);
  const sendCommand = useSarauStore((s) => s.sendCommand);
  const goBack = useSarauStore((s) => s.goBack);
  const ipodSelected = useSarauStore((s) => s.ipodSelection.playlist_ids.includes(id));
  const toggleIpodPlaylist = useSarauStore((s) => s.toggleIpodPlaylist);

  const [detail, setDetail] = useState<PlaylistDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getPlaylistDetail(config, id)
      .then((data) => {
        if (!cancelled) {
          setDetail(data);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar playlist.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, id]);

  if (loading) return <StateNotice kind="loading" message="Carregando playlist..." />;
  if (error || !detail) {
    return <StateNotice kind="error" title="Playlist indisponível" message={error ?? "Erro"} />;
  }

  const { playlist, tracks } = detail;

  const handleShuffle = () => {
    if (tracks.length === 0) return;
    sendCommand({ action: "set_shuffle", enabled: true });
    playTracks(tracks, Math.floor(Math.random() * tracks.length));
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
        <div className="h-44 w-44 shrink-0 overflow-hidden rounded-xl bg-surface-elevated sm:h-52 sm:w-52">
          {playlist.cover_art_id ? (
            <Artwork
              coverId={playlist.cover_art_id}
              alt={playlist.name}
              size={600}
              className="h-full w-full"
            />
          ) : (
            <div className="flex h-full w-full items-center justify-center text-ink-subtle">
              <ListMusic className="h-14 w-14" />
            </div>
          )}
        </div>

        <div className="flex min-w-0 flex-col gap-2">
          <span className="text-xs font-medium text-ink-subtle">Playlist</span>
          <h1 className="text-3xl font-semibold tracking-tight text-ink sm:text-4xl">
            {playlist.name}
          </h1>
          {playlist.comment && (
            <p className="max-w-xl text-sm text-ink-muted">{playlist.comment}</p>
          )}
          <div className="flex items-center gap-4 text-sm text-ink-muted tabular-nums">
            <span>
              {tracks.length} {tracks.length === 1 ? "faixa" : "faixas"}
            </span>
            <span>{formatTotalDuration(playlist.duration_ms)}</span>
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
              onClick={handleShuffle}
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
              aria-label="Adicionar playlist à fila"
              title="Adicionar à fila"
              className="btn-press inline-flex h-10 w-10 items-center justify-center rounded-full border border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <ListPlus className="h-4 w-4" />
            </button>
            <button
              type="button"
              onClick={() => void toggleIpodPlaylist(playlist.id)}
              className={`btn-press inline-flex h-10 items-center gap-1.5 rounded-full border px-3.5 text-xs font-medium whitespace-nowrap ${
                ipodSelected
                  ? "border-accent-border bg-accent-soft text-accent-strong"
                  : "border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
              }`}
            >
              <HardDrive className="h-3.5 w-3.5" />
              <span>{ipodSelected ? "No iPod" : "iPod"}</span>
            </button>
          </div>
        </div>
      </header>

      {tracks.length === 0 ? (
        <StateNotice kind="empty" message="Esta playlist ainda não tem músicas." />
      ) : (
        <div className="flex flex-col">
          {tracks.map((track, idx) => (
            <TrackRow key={`${track.id}-${idx}`} track={track} index={idx} allTracks={tracks} />
          ))}
        </div>
      )}
    </div>
  );
}
