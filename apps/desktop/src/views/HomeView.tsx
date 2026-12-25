import { useEffect, useRef, useState } from "react";
import { motion } from "motion/react";
import {
  ArrowUpRight,
  Cloud,
  CloudDrizzle,
  CloudFog,
  CloudLightning,
  CloudRain,
  CloudSnow,
  CloudSun,
  Loader2,
  Moon,
  Pause,
  Play,
  RefreshCw,
  Sun,
} from "lucide-react";
import type { Album, Artist, HomeShelf } from "../types/protocol";
import { getAlbumDetail, getAlbums, getHome, getMix, type MixOptions } from "../lib/api";
import { resolveLocale, useStrings } from "../lib/i18n";
import { formatShortDate, useLiveClock } from "../lib/moment";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard, isLosslessFormat } from "../components/AlbumCard";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";

function Shelf({
  title,
  count,
  albums,
  action,
}: {
  title: string;
  count?: number;
  albums: Album[];
  action?: React.ReactNode;
}) {
  if (albums.length === 0) return null;
  return (
    <section className="flex flex-col gap-4 border-t border-border-subtle pt-7">
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-baseline gap-2.5">
          <h2 className="text-xl font-bold tracking-tight text-ink">{title}</h2>
          {typeof count === "number" && count > 0 && (
            <span className="text-xs tabular-nums text-ink-subtle">{count}</span>
          )}
        </div>
        {action}
      </div>
      <div className="album-grid">
        {albums.slice(0, 12).map((album) => (
          <AlbumCard key={album.id} album={album} />
        ))}
      </div>
    </section>
  );
}

function WeatherIcon({
  condition,
  hour,
}: {
  condition?: string | null;
  hour: number;
}) {
  const cls = "h-4 w-4 shrink-0 text-accent-strong";
  switch (condition) {
    case "clear":
      return hour >= 6 && hour <= 18 ? <Sun className={cls} /> : <Moon className={cls} />;
    case "partly_cloudy":
      return <CloudSun className={cls} />;
    case "cloudy":
      return <Cloud className={cls} />;
    case "fog":
      return <CloudFog className={cls} />;
    case "drizzle":
      return <CloudDrizzle className={cls} />;
    case "rain":
      return <CloudRain className={cls} />;
    case "snow":
      return <CloudSnow className={cls} />;
    case "storm":
      return <CloudLightning className={cls} />;
    default:
      return hour >= 6 && hour <= 18 ? <Sun className={cls} /> : <Moon className={cls} />;
  }
}

interface QuickMixItem {
  key: string;
  title: string;
  subtitle: string;
  opts: MixOptions;
  disableShuffle?: boolean;
}

export function HomeView() {
  const t = useStrings();
  const config = useSarauStore((s) => s.config);
  const weather = useSarauStore((s) => s.weather);
  const snapshot = useSarauStore((s) => s.snapshot);
  const playTracks = useSarauStore((s) => s.playTracks);
  const togglePlayPause = useSarauStore((s) => s.togglePlayPause);
  const sendCommand = useSarauStore((s) => s.sendCommand);
  const setSetupOpen = useSarauStore((s) => s.setSetupOpen);
  const navigate = useSarauStore((s) => s.navigate);

  const currentTrack =
    snapshot && snapshot.current_index !== null
      ? (snapshot.queue[snapshot.current_index] ?? null)
      : null;
  const isPlaying = snapshot?.status === "playing";
  const hasLoadedRef = useRef(false);

  const clock = useLiveClock();
  const locale = resolveLocale(config.locale);
  const shortDate = formatShortDate(locale).toLowerCase();

  const [shelf, setShelf] = useState<HomeShelf | null>(null);
  const [randomAlbums, setRandomAlbums] = useState<HomeShelf["random"]>([]);
  const [rerollingRandom, setRerollingRandom] = useState(false);
  const [randomTurns, setRandomTurns] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [leadPlaying, setLeadPlaying] = useState(false);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getHome(config)
      .then((data) => {
        if (!cancelled) {
          hasLoadedRef.current = true;
          setShelf(data);
          setRandomAlbums(data.random);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar sua biblioteca.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config]);

  useEffect(() => {
    if (!hasLoadedRef.current || !currentTrack) return;
    let cancelled = false;
    const timer = window.setTimeout(() => {
      getHome(config)
        .then((data) => {
          if (!cancelled) setShelf(data);
        })
        .catch(() => {
          // keep current shelf on transient error
        });
    }, 1500);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [config, currentTrack?.album_id, currentTrack?.id]);

  useEffect(() => {
    const onVisibility = () => {
      if (document.visibilityState === "visible" && hasLoadedRef.current) {
        getHome(config)
          .then((data) => setShelf(data))
          .catch(() => {
            // keep current shelf on transient error
          });
      }
    };
    document.addEventListener("visibilitychange", onVisibility);
    return () => document.removeEventListener("visibilitychange", onVisibility);
  }, [config]);

  const launchMix = async (key: string, opts: MixOptions, disableShuffle = false) => {
    if (busyKey) return;
    setBusyKey(key);
    try {
      const mix = await getMix(config, { size: 40, ...opts });
      if (mix.tracks.length > 0) {
        if (disableShuffle) {
          sendCommand({ action: "set_shuffle", enabled: false });
        }
        playTracks(mix.tracks, 0);
      }
    } catch {
      // ignore transient error
    } finally {
      setBusyKey(null);
    }
  };

  const playAlbumDirect = async (album: Album) => {
    if (leadPlaying) return;
    setLeadPlaying(true);
    try {
      const detail = await getAlbumDetail(config, album.id);
      if (detail.tracks.length > 0) {
        sendCommand({ action: "set_shuffle", enabled: false });
        playTracks(detail.tracks, 0);
      }
    } catch {
      navigate({ name: "album", id: album.id });
    } finally {
      setLeadPlaying(false);
    }
  };

  if (loading) {
    return <StateNotice kind="loading" message="Carregando acervo…" />;
  }

  if (error || !shelf) {
    return (
      <div className="py-12">
        <StateNotice
          kind="error"
          title="Não foi possível conectar ao Hub"
          message={error ?? "Verifique se o Sarau Hub e o Navidrome estão em execução."}
          showConfigure
        />
      </div>
    );
  }

  const isEmpty =
    shelf.recent.length === 0 &&
    shelf.newest.length === 0 &&
    shelf.frequent.length === 0 &&
    shelf.random.length === 0;

  if (isEmpty) {
    return (
      <div className="py-12">
        <StateNotice
          kind="empty"
          title="Biblioteca vazia"
          message="Adicione músicas ao seu servidor Navidrome para começar a ouvir no Sarau."
        />
      </div>
    );
  }

  const fallbackAlbum =
    shelf.recent[0] ?? shelf.newest[0] ?? shelf.frequent[0] ?? shelf.random[0] ?? null;

  const matchedAlbum = currentTrack?.album_id
    ? ([...shelf.recent, ...shelf.newest, ...shelf.frequent, ...shelf.random].find(
        (a) => a.id === currentTrack.album_id,
      ) ?? null)
    : null;

  const leadDisplay = currentTrack
    ? {
        isLive: true,
        albumId: currentTrack.album_id ?? matchedAlbum?.id ?? null,
        albumName: matchedAlbum?.name ?? (currentTrack.album || currentTrack.title),
        artistName: currentTrack.artist || matchedAlbum?.artist || "",
        artistId: currentTrack.artist_id ?? matchedAlbum?.artist_id ?? null,
        coverArtId: currentTrack.cover_art_id ?? matchedAlbum?.cover_art_id ?? null,
        year: matchedAlbum?.year ?? currentTrack.year ?? null,
        songCount: matchedAlbum?.song_count ?? 0,
        audioFormat:
          matchedAlbum?.audio_format ??
          (currentTrack.suffix ? currentTrack.suffix.toUpperCase() : null),
        trackTitle: currentTrack.title,
        trackNumber: currentTrack.track_number,
      }
    : fallbackAlbum
      ? {
          isLive: false,
          albumId: fallbackAlbum.id,
          albumName: fallbackAlbum.name,
          artistName: fallbackAlbum.artist,
          artistId: fallbackAlbum.artist_id,
          coverArtId: fallbackAlbum.cover_art_id,
          year: fallbackAlbum.year,
          songCount: fallbackAlbum.song_count,
          audioFormat: fallbackAlbum.audio_format ?? null,
          trackTitle: null,
          trackNumber: null,
        }
      : null;

  const recentLedger = shelf.recent.filter((a) => a.id !== leadDisplay?.albumId).slice(0, 4);
  const topArtists: Artist[] = shelf.top_artists ?? [];
  const topGenres = shelf.top_genres ?? [];

  const quickMixes: QuickMixItem[] = [
    {
      key: "random",
      title: t.mixDiscovery,
      subtitle: t.mixDiscoverySub,
      opts: { kind: "random" },
    },
    {
      key: "albums",
      title: t.mixAlbums,
      subtitle: t.mixAlbumsSub,
      opts: { kind: "albums" },
      disableShuffle: true,
    },
    ...topGenres.slice(0, 2).map((g) => ({
      key: `genre-${g.name}`,
      title: g.name,
      subtitle: "Mix do gênero",
      opts: { kind: "genre" as const, genre: g.name },
    })),
    ...topArtists.slice(0, 2).map((a) => ({
      key: `artist-${a.id}`,
      title: a.name,
      subtitle: t.mixAlbumsSub,
      opts: { kind: "artist" as const, id: a.id },
      disableShuffle: true,
    })),
  ];

  return (
    <div className="flex flex-col gap-10 pb-8">
      {/* Masthead with compact clock + weather (icon + temp + city only) */}
      <header className="flex flex-wrap items-baseline justify-between gap-4 border-b border-border pb-4">
        <div className="flex items-center gap-3">
          <span className="sarau-square-dot" aria-hidden="true" />
          <h1 className="text-3xl font-bold tracking-tight text-ink">Sala de escuta</h1>
        </div>
        {config.showMomentCard && (
          <div className="flex items-center gap-3.5 text-sm">
            <span className="flex items-baseline gap-2">
              <span className="font-bold tabular-nums text-ink">{clock.timeText}</span>
              <span className="text-ink-subtle">{shortDate}</span>
            </span>
            {weather?.current ? (
              <>
                <span className="sarau-datum-sep" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => setSetupOpen(true)}
                  className="flex items-center gap-1.5 text-ink-muted hover:text-ink"
                >
                  <WeatherIcon condition={weather.current.condition} hour={clock.hour} />
                  <span className="font-bold tabular-nums text-ink">
                    {Math.round(weather.current.temperature_c)}°
                  </span>
                  {weather.location?.name && <span>{weather.location.name}</span>}
                </button>
              </>
            ) : (
              !weather?.configured && (
                <button
                  type="button"
                  onClick={() => setSetupOpen(true)}
                  className="text-xs text-ink-muted hover:text-ink"
                >
                  {t.momentSetCityHint}
                </button>
              )
            )}
          </div>
        )}
      </header>

      {/* 1. Asymmetric Lead Gatefold + Recent Rotations Ledger */}
      {leadDisplay && (
        <section className="grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1.45fr)_minmax(0,1fr)]">
          <div className="flex flex-col gap-5 rounded-[8px] border border-border-subtle bg-surface p-5 sm:flex-row sm:items-center">
            {leadDisplay.albumId ? (
              <button
                type="button"
                onClick={() => navigate({ name: "album", id: leadDisplay.albumId! })}
                className="aspect-square w-40 shrink-0 overflow-hidden rounded-[6px] bg-surface-elevated sm:w-48"
                style={{ boxShadow: "var(--shadow-cover)" }}
              >
                <Artwork
                  coverId={leadDisplay.coverArtId}
                  alt={leadDisplay.albumName}
                  size={600}
                  priority
                  className="h-full w-full"
                />
              </button>
            ) : (
              <div
                className="aspect-square w-40 shrink-0 overflow-hidden rounded-[6px] bg-surface-elevated sm:w-48"
                style={{ boxShadow: "var(--shadow-cover)" }}
              >
                <Artwork
                  coverId={leadDisplay.coverArtId}
                  alt={leadDisplay.albumName}
                  size={600}
                  priority
                  className="h-full w-full"
                />
              </div>
            )}

            <div className="flex min-w-0 flex-1 flex-col items-start gap-2">
              <div
                className={`flex items-center gap-2 text-xs font-medium ${
                  leadDisplay.isLive && isPlaying ? "text-accent-strong" : "text-ink-subtle"
                }`}
              >
                {leadDisplay.isLive && isPlaying ? (
                  <span className="inline-flex h-3 items-end gap-[2px]" aria-hidden="true">
                    <span className="eq-bar" />
                    <span className="eq-bar" />
                    <span className="eq-bar" />
                  </span>
                ) : (
                  <span className="sarau-square-dot" aria-hidden="true" />
                )}
                <span>
                  {leadDisplay.isLive
                    ? isPlaying
                      ? "Na vitrola"
                      : "Pausado na vitrola"
                    : "Último na vitrola"}
                </span>
              </div>
              {leadDisplay.albumId ? (
                <button
                  type="button"
                  onClick={() => navigate({ name: "album", id: leadDisplay.albumId! })}
                  className="max-w-full text-left text-2xl font-bold tracking-tight text-ink hover:text-accent-strong"
                >
                  {leadDisplay.albumName}
                </button>
              ) : (
                <div className="max-w-full text-left text-2xl font-bold tracking-tight text-ink">
                  {leadDisplay.albumName}
                </div>
              )}
              <button
                type="button"
                onClick={() => {
                  if (leadDisplay.artistId) navigate({ name: "artist", id: leadDisplay.artistId });
                }}
                className="max-w-full truncate text-sm font-medium text-ink-muted hover:text-ink"
              >
                {leadDisplay.artistName}
              </button>

              {leadDisplay.trackTitle && (
                <div className="flex max-w-full items-center gap-2 rounded-[4px] border border-border-subtle bg-surface-elevated px-2.5 py-1 text-xs">
                  <span className="sarau-square-dot shrink-0" aria-hidden="true" />
                  {leadDisplay.trackNumber != null && leadDisplay.trackNumber > 0 && (
                    <span className="shrink-0 tabular-nums text-ink-subtle">
                      {String(leadDisplay.trackNumber).padStart(2, "0")}
                    </span>
                  )}
                  <span className="truncate font-medium text-ink">{leadDisplay.trackTitle}</span>
                </div>
              )}

              <div className="mt-0.5 flex flex-wrap items-center gap-2.5 text-xs text-ink-subtle tabular-nums">
                {leadDisplay.year && <span>{leadDisplay.year}</span>}
                {leadDisplay.year && leadDisplay.songCount > 0 && (
                  <span className="sarau-datum-sep" aria-hidden="true" />
                )}
                {leadDisplay.songCount > 0 && (
                  <span>
                    {leadDisplay.songCount} {leadDisplay.songCount === 1 ? "faixa" : "faixas"}
                  </span>
                )}
                {leadDisplay.audioFormat && (
                  <>
                    {(leadDisplay.year || leadDisplay.songCount > 0) && (
                      <span className="sarau-datum-sep" aria-hidden="true" />
                    )}
                    <span
                      className={
                        isLosslessFormat(leadDisplay.audioFormat)
                          ? "font-semibold text-accent-strong"
                          : "text-ink-muted"
                      }
                    >
                      {leadDisplay.audioFormat}
                    </span>
                  </>
                )}
              </div>

              <div className="mt-3 flex flex-wrap items-center gap-2.5">
                {leadDisplay.isLive ? (
                  <button
                    type="button"
                    onClick={() => togglePlayPause()}
                    className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-4 py-2 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
                  >
                    {isPlaying ? (
                      <Pause className="h-4 w-4 fill-current" />
                    ) : (
                      <Play className="h-4 w-4 translate-x-0.5 fill-current" />
                    )}
                    <span>{isPlaying ? "Pausar" : "Continuar"}</span>
                  </button>
                ) : (
                  fallbackAlbum && (
                    <button
                      type="button"
                      disabled={leadPlaying}
                      onClick={() => void playAlbumDirect(fallbackAlbum)}
                      className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-4 py-2 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
                    >
                      {leadPlaying ? (
                        <Loader2 className="h-4 w-4 animate-spin" />
                      ) : (
                        <Play className="h-4 w-4 translate-x-0.5 fill-current" />
                      )}
                      <span>Tocar disco</span>
                    </button>
                  )
                )}
                {leadDisplay.albumId && (
                  <button
                    type="button"
                    onClick={() => navigate({ name: "album", id: leadDisplay.albumId! })}
                    className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-surface-elevated px-3.5 py-2 text-sm font-medium whitespace-nowrap text-ink hover:bg-surface-hover"
                  >
                    <span>Abrir ficha</span>
                    <ArrowUpRight className="h-3.5 w-3.5 text-ink-muted" />
                  </button>
                )}
              </div>
            </div>
          </div>

          {recentLedger.length > 0 && (
            <div className="flex flex-col justify-between rounded-[8px] border border-border-subtle bg-surface p-4">
              <div className="mb-2 flex items-center justify-between border-b border-border-subtle pb-2">
                <h2 className="text-sm font-semibold text-ink">Últimas rotações</h2>
                <span className="text-xs tabular-nums text-ink-subtle">
                  {String(recentLedger.length).padStart(2, "0")}
                </span>
              </div>
              <div className="flex flex-1 flex-col divide-y divide-border-subtle/60">
                {recentLedger.map((album, idx) => (
                  <button
                    key={album.id}
                    type="button"
                    onClick={() => navigate({ name: "album", id: album.id })}
                    className="row-hover group flex items-center gap-3 py-2 text-left hover:bg-surface-hover"
                  >
                    <span className="w-5 text-xs tabular-nums text-ink-subtle">
                      {String(idx + 1).padStart(2, "0")}
                    </span>
                    <Artwork
                      coverId={album.cover_art_id}
                      alt={album.name}
                      size={120}
                      className="h-10 w-10 shrink-0 rounded-[4px]"
                    />
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-sm font-medium text-ink group-hover:text-accent-strong">
                        {album.name}
                      </div>
                      <div className="truncate text-xs text-ink-muted">{album.artist}</div>
                    </div>
                    {album.year && (
                      <span className="shrink-0 text-xs tabular-nums text-ink-subtle">
                        {album.year}
                      </span>
                    )}
                  </button>
                ))}
              </div>
            </div>
          )}
        </section>
      )}

      {/* 2. Curated Sessions Index (numbered architectural strips) */}
      <section className="flex flex-col gap-4">
        <div className="flex items-baseline justify-between">
          <h2 className="text-xl font-bold tracking-tight text-ink">Sessões do acervo</h2>
          <span className="text-xs tabular-nums text-ink-subtle">
            {String(quickMixes.length).padStart(2, "0")} misturas
          </span>
        </div>
        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
          {quickMixes.map((mix, idx) => {
            const busy = busyKey === mix.key;
            return (
              <button
                key={mix.key}
                type="button"
                disabled={busy}
                onClick={() => void launchMix(mix.key, mix.opts, mix.disableShuffle)}
                className="btn-press group relative flex items-center gap-3.5 overflow-hidden rounded-[6px] border border-border-subtle bg-surface px-4 py-3 text-left hover:border-accent-border hover:bg-surface-hover"
              >
                <span className="w-5 shrink-0 text-xs font-semibold tabular-nums text-ink-subtle group-hover:text-accent">
                  {String(idx + 1).padStart(2, "0")}
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-semibold text-ink">{mix.title}</p>
                  <p className="truncate text-xs text-ink-muted">{mix.subtitle}</p>
                </div>
                <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-[5px] bg-surface-elevated text-accent group-hover:bg-accent group-hover:text-accent-ink">
                  {busy ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : (
                    <Play className="h-3.5 w-3.5 translate-x-0.5 fill-current" />
                  )}
                </span>
              </button>
            );
          })}
        </div>
      </section>

      {/* 3. Recently Added Sleeves */}
      <Shelf
        title={t.recentlyAdded}
        count={shelf.newest.length}
        albums={shelf.newest}
      />

      {/* 4. Asymmetric Split: Ranked Most Played Ledger + Top Artists Portraits */}
      {(shelf.frequent.length > 0 || topArtists.length > 0) && (
        <section className="grid grid-cols-1 gap-8 border-t border-border-subtle pt-7 lg:grid-cols-[minmax(0,1.25fr)_minmax(0,1fr)]">
          {shelf.frequent.length > 0 && (
            <div className="flex flex-col gap-3">
              <h2 className="text-xl font-bold tracking-tight text-ink">{t.mostPlayed}</h2>
              <div className="flex flex-col divide-y divide-border-subtle/60 border-t border-b border-border-subtle">
                {shelf.frequent.slice(0, 6).map((album, idx) => (
                  <button
                    key={album.id}
                    type="button"
                    onClick={() => navigate({ name: "album", id: album.id })}
                    className="row-hover group flex items-center gap-3.5 py-2.5 text-left hover:bg-surface-hover"
                  >
                    <span className="w-6 text-xs font-semibold tabular-nums text-ink-subtle group-hover:text-accent-strong">
                      {String(idx + 1).padStart(2, "0")}
                    </span>
                    <Artwork
                      coverId={album.cover_art_id}
                      alt={album.name}
                      size={120}
                      className="h-11 w-11 shrink-0 rounded-[4px]"
                    />
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-sm font-semibold text-ink group-hover:text-accent-strong">
                        {album.name}
                      </div>
                      <div className="truncate text-xs text-ink-muted">{album.artist}</div>
                    </div>
                    {album.audio_format && (
                      <span className="hidden rounded-[3px] border border-border-subtle bg-surface-elevated px-1.5 py-0.5 text-[10px] font-medium text-ink-muted sm:inline-block">
                        {album.audio_format}
                      </span>
                    )}
                    {album.year && (
                      <span className="w-10 text-right text-xs tabular-nums text-ink-subtle">
                        {album.year}
                      </span>
                    )}
                  </button>
                ))}
              </div>
            </div>
          )}

          {topArtists.length > 0 && (
            <div className="flex flex-col gap-3">
              <h2 className="text-xl font-bold tracking-tight text-ink">{t.topArtistsTitle}</h2>
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
                {topArtists.slice(0, 6).map((artist) => (
                  <button
                    key={artist.id}
                    type="button"
                    onClick={() => navigate({ name: "artist", id: artist.id })}
                    className="btn-press group flex flex-col items-start gap-2 text-left"
                  >
                    <div className="aspect-square w-full overflow-hidden rounded-[6px] border border-border-subtle bg-surface-elevated">
                      <Artwork
                        coverId={artist.cover_art_id}
                        alt={artist.name}
                        size={320}
                        className="h-full w-full"
                      />
                    </div>
                    <span className="w-full truncate text-xs font-semibold text-ink group-hover:text-accent-strong">
                      {artist.name}
                    </span>
                  </button>
                ))}
              </div>
            </div>
          )}
        </section>
      )}

      {/* 5. Random Digging Shelf */}
      <Shelf
        title={t.randomAlbums}
        albums={randomAlbums}
        action={
          <button
            type="button"
            disabled={rerollingRandom}
            onClick={async () => {
              setRandomTurns((n) => n + 1);
              setRerollingRandom(true);
              try {
                const next = await getAlbums(config, "random", 12);
                if (next.length > 0) setRandomAlbums(next);
              } finally {
                setRerollingRandom(false);
              }
            }}
            className="btn-press flex items-center gap-1.5 rounded-[6px] border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium whitespace-nowrap text-ink-muted hover:border-accent-border hover:text-ink disabled:opacity-60"
          >
            <motion.span
              animate={{ rotate: randomTurns * 360 }}
              transition={{ type: "spring", stiffness: 300, damping: 22 }}
              className="inline-flex"
            >
              <RefreshCw className="h-3.5 w-3.5 text-accent" />
            </motion.span>
            <span>{t.momentReroll}</span>
          </button>
        }
      />
    </div>
  );
}
