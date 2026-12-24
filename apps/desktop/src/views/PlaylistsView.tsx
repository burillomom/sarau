import { useEffect, useState } from "react";
import { ListMusic } from "lucide-react";
import { formatTotalDuration } from "../lib/format";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";

export function PlaylistsView() {
  const playlists = useSarauStore((s) => s.playlists);
  const refreshPlaylists = useSarauStore((s) => s.refreshPlaylists);
  const navigate = useSarauStore((s) => s.navigate);
  const [loading, setLoading] = useState(playlists.length === 0);

  useEffect(() => {
    let cancelled = false;
    refreshPlaylists().finally(() => {
      if (!cancelled) setLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [refreshPlaylists]);

  return (
    <div className="flex flex-col gap-6">
      <header>
        <h1 className="text-3xl font-semibold tracking-tight text-ink">Playlists</h1>
        <p className="mt-1 text-sm text-ink-muted tabular-nums">
          {playlists.length} {playlists.length === 1 ? "playlist" : "playlists"}
        </p>
      </header>

      {loading ? (
        <StateNotice kind="loading" message="Carregando playlists..." />
      ) : playlists.length === 0 ? (
        <StateNotice
          kind="empty"
          title="Nenhuma playlist encontrada"
          message="Crie playlists no Navidrome e elas aparecerão aqui automaticamente."
        />
      ) : (
        <div className="album-grid">
          {playlists.map((pl) => (
            <button
              key={pl.id}
              type="button"
              onClick={() => navigate({ name: "playlist", id: pl.id })}
              className="group flex min-w-0 flex-col gap-2.5 text-left"
            >
              <div className="aspect-square w-full overflow-hidden rounded-[6px] border border-border-subtle bg-surface-elevated group-hover:border-accent-border">
                {pl.cover_art_id ? (
                  <Artwork
                    coverId={pl.cover_art_id}
                    alt={pl.name}
                    size={400}
                    className="h-full w-full"
                  />
                ) : (
                  <div className="flex h-full w-full items-center justify-center text-ink-subtle">
                    <ListMusic className="h-10 w-10" />
                  </div>
                )}
              </div>
              <div className="min-w-0">
                <div className="truncate text-sm font-medium text-ink group-hover:text-accent-strong">
                  {pl.name}
                </div>
                <div className="truncate text-xs text-ink-muted tabular-nums">
                  {pl.song_count} {pl.song_count === 1 ? "faixa" : "faixas"} ({formatTotalDuration(pl.duration_ms)})
                </div>
              </div>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
