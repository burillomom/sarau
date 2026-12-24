import { useState } from "react";
import { motion } from "motion/react";
import { Heart, ListEnd, ListPlus, Play, Tag } from "lucide-react";
import type { Track } from "../types/protocol";
import { formatAudioSpec, formatDuration } from "../lib/format";
import { useSarauStore } from "../store/useSarauStore";

interface TrackRowProps {
  track: Track;
  index: number;
  allTracks: Track[];
  showAlbum?: boolean;
  onStarChanged?: (trackId: string, starred: boolean) => void;
  onEditGenres?: (track: Track) => void;
}

export function TrackRow({
  track,
  index,
  allTracks,
  showAlbum = true,
  onStarChanged,
  onEditGenres,
}: TrackRowProps) {
  const snapshot = useSarauStore((s) => s.snapshot);
  const playTracks = useSarauStore((s) => s.playTracks);
  const sendCommand = useSarauStore((s) => s.sendCommand);
  const toggleStar = useSarauStore((s) => s.toggleStar);
  const navigate = useSarauStore((s) => s.navigate);
  const [starred, setStarred] = useState(track.starred);
  const [heartPopKey, setHeartPopKey] = useState(0);

  const currentTrack =
    snapshot && snapshot.current_index !== null
      ? snapshot.queue[snapshot.current_index]
      : undefined;
  const isCurrent = currentTrack?.id === track.id;
  const isPlaying = isCurrent && snapshot?.status === "playing";
  const spec = formatAudioSpec(track.suffix, track.bit_rate);
  const trackNum = String(track.track_number ?? index + 1).padStart(2, "0");

  const handleStar = async (e: React.MouseEvent) => {
    e.stopPropagation();
    const prev = starred;
    setStarred(!prev);
    if (!prev) setHeartPopKey((k) => k + 1);
    const result = await toggleStar(track.id, prev);
    setStarred(result);
    onStarChanged?.(track.id, result);
  };

  return (
    <div
      role="button"
      tabIndex={0}
      onClick={() => playTracks(allTracks, index)}
      onKeyDown={(e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          playTracks(allTracks, index);
        }
      }}
      className={`row-hover group relative grid items-center gap-3 border-b border-border-subtle/55 px-3 py-2.5 text-sm ${
        showAlbum
          ? "grid-cols-[2rem_minmax(0,2fr)_minmax(0,1.2fr)_auto_auto_3.5rem]"
          : "grid-cols-[2rem_minmax(0,1fr)_auto_auto_3.5rem]"
      } ${
        isCurrent
          ? "bg-surface-active text-accent-strong"
          : "hover:bg-surface-hover"
      }`}
    >
      {isCurrent && (
        <span
          className="pointer-events-none absolute top-0 bottom-0 left-0 w-[2px] bg-accent"
          aria-hidden="true"
        />
      )}

      <div className="flex w-8 items-center justify-center text-xs tabular-nums text-ink-subtle">
        {isCurrent ? (
          <span
            className={`inline-flex h-3 items-end gap-[2px] ${isPlaying ? "" : "eq-paused"}`}
            aria-label={isPlaying ? "Tocando" : "Pausado"}
          >
            <span className="eq-bar" />
            <span className="eq-bar" />
            <span className="eq-bar" />
          </span>
        ) : (
          <>
            <span className="group-hover:hidden">{trackNum}</span>
            <Play className="hidden h-3.5 w-3.5 fill-current text-accent-strong group-hover:block" />
          </>
        )}
      </div>

      <div className="flex min-w-0 flex-col">
        <span className={`truncate font-medium ${isCurrent ? "text-accent-strong" : "text-ink"}`}>
          {track.title}
        </span>
        <span className="truncate text-xs text-ink-muted">{track.artist}</span>
      </div>

      {showAlbum && (
        <button
          type="button"
          onClick={(e) => {
            if (!track.album_id) return;
            e.stopPropagation();
            navigate({ name: "album", id: track.album_id });
          }}
          className="hidden truncate text-left text-xs text-ink-muted hover:text-ink sm:block"
        >
          {track.album}
        </button>
      )}

      <div className="hidden items-center gap-1 lg:flex">
        {spec && (
          <span className="rounded-[3px] border border-border-subtle bg-surface-elevated px-1.5 py-0.5 text-[11px] tabular-nums text-ink-subtle">
            {spec}
          </span>
        )}
      </div>

      <div className="flex items-center gap-1">
        {onEditGenres && (
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onEditGenres(track);
            }}
            aria-label={`Editar gêneros de ${track.title}`}
            title="Editar gêneros"
            className="btn-press hidden rounded-[4px] p-1 text-ink-subtle opacity-0 group-hover:opacity-100 hover:bg-surface-elevated hover:text-ink focus-visible:opacity-100 sm:inline-flex"
          >
            <Tag className="h-3.5 w-3.5" />
          </button>
        )}
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            sendCommand({ action: "play_next", tracks: [track] });
          }}
          aria-label={`Tocar ${track.title} a seguir`}
          title="Tocar a seguir"
          className="btn-press hidden rounded-[4px] p-1 text-ink-subtle opacity-0 group-hover:opacity-100 hover:bg-surface-elevated hover:text-ink focus-visible:opacity-100 sm:inline-flex"
        >
          <ListEnd className="h-3.5 w-3.5" />
        </button>
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            sendCommand({ action: "add_to_queue", tracks: [track] });
          }}
          aria-label={`Adicionar ${track.title} à fila`}
          title="Adicionar à fila"
          className="btn-press hidden rounded-[4px] p-1 text-ink-subtle opacity-0 group-hover:opacity-100 hover:bg-surface-elevated hover:text-ink focus-visible:opacity-100 sm:inline-flex"
        >
          <ListPlus className="h-3.5 w-3.5" />
        </button>
        <button
          type="button"
          onClick={handleStar}
          aria-label={starred ? `Remover ${track.title} dos favoritos` : `Favoritar ${track.title}`}
          className={`btn-press rounded-[4px] p-1 hover:bg-surface-elevated ${
            starred
              ? "text-accent opacity-100"
              : "text-ink-subtle opacity-0 group-hover:opacity-100 hover:text-ink focus-visible:opacity-100"
          }`}
        >
          <motion.span
            key={heartPopKey}
            initial={heartPopKey > 0 ? { scale: 1.24 } : false}
            animate={{ scale: 1 }}
            transition={{ type: "spring", stiffness: 520, damping: 18 }}
            className="inline-flex"
          >
            <Heart className={`h-3.5 w-3.5 ${starred ? "fill-current" : ""}`} />
          </motion.span>
        </button>
      </div>

      <div className="text-right text-xs tabular-nums text-ink-muted">
        {formatDuration(track.duration_ms)}
      </div>
    </div>
  );
}
