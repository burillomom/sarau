import { Play } from "lucide-react";
import type { Album } from "../types/protocol";
import { getAlbumDetail } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "./Artwork";

interface AlbumCardProps {
  album: Album;
  hideArtist?: boolean;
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

export function AlbumCard({ album, hideArtist = false }: AlbumCardProps) {
  const navigate = useSarauStore((s) => s.navigate);
  const config = useSarauStore((s) => s.config);
  const playTracks = useSarauStore((s) => s.playTracks);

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
    <div className="group flex min-w-0 flex-col gap-2.5">
      <div
        role="button"
        tabIndex={0}
        onClick={() => navigate({ name: "album", id: album.id })}
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            navigate({ name: "album", id: album.id });
          }
        }}
        className="relative aspect-square w-full overflow-hidden rounded-lg bg-surface-elevated"
      >
        <Artwork
          coverId={album.cover_art_id}
          alt={album.name}
          size={400}
          className="artwork-zoom h-full w-full"
        />
        {album.audio_format && (
          <span
            className={`pointer-events-none absolute top-2 left-2 rounded-md border px-1.5 py-0.5 font-mono text-[10px] font-semibold tracking-wide backdrop-blur-md ${
              lossless
                ? "border-accent/45 bg-bg/75 text-accent-strong"
                : "border-white/15 bg-bg/72 text-ink-muted"
            }`}
          >
            {album.audio_format}
          </span>
        )}
        <button
          type="button"
          onClick={handleQuickPlay}
          aria-label={`Tocar ${album.name}`}
          className="quick-play-btn btn-press absolute right-2.5 bottom-2.5 flex h-10 w-10 translate-y-1.5 items-center justify-center rounded-full bg-accent text-accent-ink opacity-0 shadow-lg group-hover:translate-y-0 group-hover:opacity-100 hover:bg-accent-strong focus-visible:translate-y-0 focus-visible:opacity-100"
        >
          <Play className="h-4 w-4 translate-x-0.5 fill-current" />
        </button>
      </div>

      <button
        type="button"
        onClick={() => navigate({ name: "album", id: album.id })}
        className="flex min-w-0 flex-col items-start text-left"
      >
        <span className="w-full truncate text-sm font-medium text-ink group-hover:text-accent-strong">
          {album.name}
        </span>
        <span className="w-full truncate text-xs text-ink-muted tabular-nums">
          {hideArtist
            ? album.year
              ? `${album.year}`
              : "Álbum"
            : `${album.artist}${album.year ? ` · ${album.year}` : ""}`}
        </span>
      </button>
    </div>
  );
}
