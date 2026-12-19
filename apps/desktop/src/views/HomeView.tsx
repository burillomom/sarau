import { useEffect, useState } from "react";
import { AnimatePresence, motion } from "motion/react";
import {
  Cloud,
  CloudDrizzle,
  CloudFog,
  CloudLightning,
  CloudRain,
  CloudSnow,
  CloudSun,
  Loader2,
  Moon,
  Play,
  RefreshCw,
  Sparkles,
  Sun,
} from "lucide-react";
import type { Artist, HomeShelf } from "../types/protocol";
import { getAlbums, getHome, getMix, type MixOptions } from "../lib/api";
import { resolveLocale, useStrings } from "../lib/i18n";
import {
  formatConditionLabel,
  formatShortDate,
  pickMomentPhrase,
  useLiveClock,
} from "../lib/moment";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { Artwork } from "../components/Artwork";
import { StateNotice } from "../components/StateNotice";

function Shelf({
  title,
  albums,
  action,
}: {
  title: string;
  albums: HomeShelf["recent"];
  action?: React.ReactNode;
}) {
  if (albums.length === 0) return null;
  return (
    <section className="flex flex-col gap-4">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-semibold tracking-tight text-ink">{title}</h2>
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
  const cls = "h-5 w-5 shrink-0 text-accent-strong";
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
  const playTracks = useSarauStore((s) => s.playTracks);
  const sendCommand = useSarauStore((s) => s.sendCommand);
  const setSetupOpen = useSarauStore((s) => s.setSetupOpen);
  const navigate = useSarauStore((s) => s.navigate);

  const [shelf, setShelf] = useState<HomeShelf | null>(null);
  const [randomAlbums, setRandomAlbums] = useState<HomeShelf["random"]>([]);
  const [rerollingRandom, setRerollingRandom] = useState(false);
  const [randomTurns, setRandomTurns] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [rerollSeed, setRerollSeed] = useState(0);

  const clock = useLiveClock();
  const locale = resolveLocale(config.locale);
  const condition = weather?.current?.condition ?? null;
  const tempC = weather?.current?.temperature_c ?? null;
  const phrase = pickMomentPhrase(locale, clock.hour, clock.weekday, condition, tempC, rerollSeed);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getHome(config)
      .then((data) => {
        if (!cancelled) {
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

  if (loading) {
    return <StateNotice kind="loading" message="Carregando biblioteca..." />;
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
      subtitle: "Mix",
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

  const shortDate = formatShortDate(locale);
  const condLabel = formatConditionLabel(condition, locale);

  return (
    <div className="flex flex-col gap-10">
      {config.showMomentCard ? (
        <section
          className="relative overflow-hidden rounded-2xl border border-border/60 px-6 py-5 md:px-7 md:py-6"
          style={{
            background:
              "linear-gradient(135deg, color-mix(in srgb, var(--accent) 16%, var(--surface-elevated)), var(--surface))",
          }}
        >
          <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
            <div className="flex max-w-2xl flex-col gap-1.5">
              <div className="flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                <span className="font-medium text-accent-strong">
                  {shortDate}
                  {weather?.location?.name ? ` · ${weather.location.name}` : ""}
                </span>
                {!weather?.configured && (
                  <button
                    type="button"
                    onClick={() => setSetupOpen(true)}
                    className="rounded-full border border-border/70 bg-surface/60 px-2.5 py-0.5 text-[11px] text-ink-muted hover:border-accent hover:text-ink"
                  >
                    {t.momentSetCityHint}
                  </button>
                )}
              </div>
              <button
                type="button"
                onClick={() => setRerollSeed((s) => s + 1)}
                className="text-left"
              >
                <AnimatePresence mode="wait" initial={false}>
                  <motion.h1
                    key={phrase}
                    initial={{ opacity: 0, y: 3 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -3 }}
                    transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
                    className="text-xl font-medium tracking-tight text-ink md:text-2xl"
                  >
                    {phrase}
                  </motion.h1>
                </AnimatePresence>
              </button>
            </div>

            <div className="flex shrink-0 items-center gap-4">
              {weather?.current && (
                <div className="flex items-center gap-2.5 rounded-xl border border-border/50 bg-surface/55 px-3.5 py-2">
                  <WeatherIcon condition={condition} hour={clock.hour} />
                  <div className="flex flex-col leading-tight">
                    <span className="font-mono text-base font-semibold tabular-nums text-ink">
                      {Math.round(weather.current.temperature_c)}°C
                    </span>
                    {condLabel && (
                      <span className="text-[11px] text-ink-muted">{condLabel}</span>
                    )}
                  </div>
                </div>
              )}
              <span className="font-mono text-3xl font-semibold tracking-tight tabular-nums text-ink md:text-4xl">
                {clock.timeText}
              </span>
            </div>
          </div>
        </section>
      ) : (
        <header>
          <h1 className="text-3xl font-semibold tracking-tight text-ink">{t.navHome}</h1>
        </header>
      )}

      <Shelf title={t.recentlyPlayed} albums={shelf.recent} />
      <Shelf title={t.recentlyAdded} albums={shelf.newest} />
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
            className="btn-press flex items-center gap-1.5 rounded-full border border-border bg-surface-elevated px-3 py-1 text-xs text-ink-muted hover:border-accent hover:text-ink disabled:opacity-60"
          >
            <motion.span
              animate={{ rotate: randomTurns * 360 }}
              transition={{ type: "spring", stiffness: 300, damping: 22 }}
              className="inline-flex"
            >
              <RefreshCw className="h-3.5 w-3.5" />
            </motion.span>
            <span>{t.momentReroll}</span>
          </button>
        }
      />
      <Shelf title={t.mostPlayed} albums={shelf.frequent} />

      <section className="flex flex-col gap-4">
        <h2 className="text-lg font-semibold tracking-tight text-ink">{t.mixesTitle}</h2>
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-3 xl:grid-cols-6">
          {quickMixes.map((mix) => {
            const busy = busyKey === mix.key;
            return (
              <button
                key={mix.key}
                type="button"
                disabled={busy}
                onClick={() => void launchMix(mix.key, mix.opts, mix.disableShuffle)}
                className="btn-press flex flex-col justify-between gap-3 rounded-xl border border-border/60 bg-surface-elevated/85 p-4 text-left hover:border-accent/60 hover:bg-surface-hover"
              >
                <div className="flex w-full items-center justify-between">
                  <Sparkles className="h-4 w-4 text-accent-strong" />
                  {busy ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin text-accent-strong" />
                  ) : (
                    <Play className="h-3.5 w-3.5 fill-current text-accent" />
                  )}
                </div>
                <div className="min-w-0">
                  <p className="truncate text-sm font-semibold text-ink">{mix.title}</p>
                  <p className="truncate text-xs text-ink-muted">{mix.subtitle}</p>
                </div>
              </button>
            );
          })}
        </div>
      </section>

      {topArtists.length > 0 && (
        <section className="flex flex-col gap-4">
          <h2 className="text-lg font-semibold tracking-tight text-ink">{t.topArtistsTitle}</h2>
          <div className="grid grid-cols-3 gap-4 sm:grid-cols-4 md:grid-cols-6">
            {topArtists.slice(0, 6).map((artist) => (
              <button
                key={artist.id}
                type="button"
                onClick={() => navigate({ name: "artist", id: artist.id })}
                className="btn-press group flex flex-col items-center gap-2 text-center"
              >
                <div className="aspect-square w-full overflow-hidden rounded-full border border-border/50 bg-surface-elevated">
                  <Artwork
                    coverId={artist.cover_art_id}
                    alt={artist.name}
                    size={320}
                    className="h-full w-full transition-transform duration-300 group-hover:scale-105"
                  />
                </div>
                <span className="max-w-full truncate text-xs font-medium text-ink">
                  {artist.name}
                </span>
              </button>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
