import { Check, Play } from "lucide-react";
import type { Album } from "../types/protocol";
import { getAlbumDetail } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "./Artwork";

interface AlbumCardProps {
  album: Album;
  hideArtist?: boolean;
  priority?: boolean;
  selectable?: boolean;
  selected?: boolean;
  onToggleSelect?: (albumId: string) => void;
}

export function isLosslessFormat(label: string | null | undefined): boolean {
  if (!label) return false;
  const up = label.toUpperCase();
  return (
    up.includes("FLAC") ||
    up.includes("ALAC") ||
    up.includes("WAV") ||
    up.includes("AIFF") ||
    up.includes("DSD") ||
    up.includes("APE")
  );
}

export function AlbumCard({
  album,
  hideArtist = false,
  priority = false,
  selectable = false,
  selected = false,
  onToggleSelect,
}: AlbumCardProps) {
  const navigate = useSarauStore((s) => s.navigate);
  const config = useSarauStore((s) => s.config);
  const playTracks = useSarauStore((s) => s.playTracks);
  const deviceBadges = useSarauStore((s) => s.portableAlbumDevices[album.id]);

  const handlePrimaryClick = () => {
    if (selectable) {
      onToggleSelect?.(album.id);
      return;
    }
    navigate({ name: "album", id: album.id });
  };

  const handleQuickPlay = async (e: React.MouseEvent) => {
    e.stopPropagation();
    try {
      const detail = await getAlbumDetail(config, album.id);
      if (detail.tracks.length > 0) {
        playTracks(detail.tracks, 0);
      }
    } catch {
      navigate({ name: "album", id: album.id });
    }
  };

  const lossless = isLosslessFormat(album.audio_format);

  return (
    <div className="group flex min-w-0 flex-col gap-2">
      <div
        role="button"
        tabIndex={0}
        aria-pressed={selectable ? selected : undefined}
        onClick={handlePrimaryClick}
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            handlePrimaryClick();
          }
        }}
        className={`relative aspect-square w-full overflow-hidden rounded-[6px] bg-surface-elevated transition-[box-shadow] duration-200 ${
          selectable && selected
            ? "ring-2 ring-accent"
            : "ring-1 ring-ink/10 group-hover:ring-accent-border"
        }`}
      >
        <Artwork
          coverId={album.cover_art_id}
          alt={album.name}
          size={420}
          priority={priority}
          className={`h-full w-full transition-opacity ${
            selectable && !selected ? "opacity-80 group-hover:opacity-100" : ""
          }`}
        />
        {album.audio_format && (
          <span
            className={`pointer-events-none absolute top-2 left-2 inline-flex items-center gap-1 rounded-[3px] border px-1.5 py-0.5 text-[10px] font-semibold tabular-nums ${
              lossless
                ? "border-accent-border bg-bg/85 text-accent-strong"
                : "border-border bg-bg/82 text-ink-muted"
            }`}
          >
            {lossless && <span className="h-1 w-1 bg-accent" aria-hidden="true" />}
            <span>{album.audio_format}</span>
          </span>
        )}
        {selectable ? (
          <span
            aria-hidden="true"
            className={`pointer-events-none absolute top-2 right-2 flex h-6 w-6 items-center justify-center rounded-[5px] border transition-colors ${
              selected
                ? "border-accent bg-accent text-accent-ink shadow-sm"
                : "border-ink/40 bg-bg/80 text-transparent backdrop-blur-xs group-hover:border-accent"
            }`}
          >
            <Check className="h-4 w-4 stroke-[2.5]" />
          </span>
        ) : (
          <button
            type="button"
            onClick={handleQuickPlay}
            aria-label={`Tocar ${album.name}`}
            className="quick-play-btn btn-press absolute right-2 bottom-2 flex h-9 w-9 translate-y-1.5 items-center justify-center rounded-[6px] bg-accent text-accent-ink opacity-0 group-hover:translate-y-0 group-hover:opacity-100 hover:bg-accent-strong focus-visible:translate-y-0 focus-visible:opacity-100"
          >
            <Play className="h-4 w-4 translate-x-0.5 fill-current" />
          </button>
        )}
      </div>

      <button
        type="button"
        onClick={handlePrimaryClick}
        className="flex min-w-0 flex-col items-start gap-0.5 text-left"
      >
        <span className="w-full truncate text-sm font-semibold text-ink group-hover:text-accent-strong">
          {album.name}
        </span>
        <span className="flex w-full items-baseline justify-between gap-2 text-xs text-ink-muted">
          <span className="min-w-0 flex-1 truncate">
            {hideArtist ? (album.year ? `${album.year}` : "Álbum") : album.artist}
          </span>
          {!hideArtist && album.year ? (
            <span className="shrink-0 text-[11px] tabular-nums text-ink-subtle">{album.year}</span>
          ) : null}
        </span>
      </button>
      {deviceBadges && deviceBadges.length > 0 && (
        <div className="flex flex-wrap items-center gap-1 pt-0.5">
          {deviceBadges.map((b) => (
            <span
              key={b.profile_id}
              title={b.synced ? `Sincronizado em ${b.name}` : `Na fila para ${b.name}`}
              className={`inline-flex items-center gap-1 rounded-[3px] border px-1.5 py-0.2 text-[10px] font-medium leading-4 ${
                b.synced
                  ? "border-ok/35 bg-ok-soft text-ok"
                  : "border-border-subtle bg-surface-elevated text-ink-subtle"
              }`}
            >
              <span
                className={`h-1.5 w-1.5 rounded-full ${
                  b.synced ? "bg-ok" : "border border-current"
                }`}
                aria-hidden="true"
              />
              <span>{b.short_label}</span>
            </span>
          ))}
        </div>
      )}
    </div>
  );
}
