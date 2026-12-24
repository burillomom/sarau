import { useEffect, useMemo, useState } from "react";
import { LayoutGroup, motion } from "motion/react";
import {
  ArrowLeft,
  CheckCircle2,
  Disc3,
  Download,
  Heart,
  Loader2,
  Mic2,
  Play,
  Shuffle,
  Tag,
} from "lucide-react";
import type {
  ArtistDetail,
  ArtistDiscographyCheck,
  DownloadJob,
  MissingAlbum,
} from "../types/protocol";
import { getArtistDetail, getArtistDiscography, getMix } from "../lib/api";
import { formatDuration } from "../lib/format";
import { resolveLocale } from "../lib/i18n";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard, isLosslessFormat } from "../components/AlbumCard";
import { Artwork } from "../components/Artwork";
import { GenreEditorModal } from "../components/GenreEditorModal";
import { StateNotice } from "../components/StateNotice";

type AlbumSort = "newest" | "oldest" | "title";

function findMatchingJob(jobs: DownloadJob[], artist: string, title: string): DownloadJob | undefined {
  const na = artist.trim().toLowerCase();
  const nt = title.trim().toLowerCase();
  return jobs.find(
    (j) => j.artist.trim().toLowerCase() === na && j.album.trim().toLowerCase() === nt,
  );
}

function MissingAlbumCard({
  album,
  artistName,
  slskdEnabled,
  job,
  onDownload,
  onOpenAlbum,
}: {
  album: MissingAlbum;
  artistName: string;
  slskdEnabled: boolean;
  job?: DownloadJob;
  onDownload: () => void;
  onOpenAlbum: (albumId: string) => void;
}) {
  const [imgFailed, setImgFailed] = useState(false);

  const badgeLabel = job
    ? job.status === "searching"
      ? "Buscando..."
      : job.status === "downloading"
        ? `${job.quality_label ?? "FLAC"} ${job.percent}%`
        : job.status === "processing"
          ? "Tags..."
          : job.status === "completed"
            ? "Pronto!"
            : job.status === "failed"
              ? "Tentar novamente"
              : "Baixar"
    : slskdEnabled
      ? "Baixar"
      : "Faltando";

  const interactive = slskdEnabled || Boolean(job?.navidrome_album_id);
  const active =
    job && (job.status === "searching" || job.status === "downloading" || job.status === "processing");

  const handleClick = () => {
    if (job?.navidrome_album_id) {
      onOpenAlbum(job.navidrome_album_id);
      return;
    }
    if (slskdEnabled && !active) {
      onDownload();
    }
  };

  return (
    <button
      type="button"
      onClick={handleClick}
      disabled={!interactive}
      title={
        job?.navidrome_album_id
          ? `Abrir ${album.title}`
          : slskdEnabled
            ? `Baixar ${artistName} — ${album.title} (FLAC 16/44 → MP3 320)`
            : album.title
      }
      className={`group flex min-w-0 flex-col gap-2 text-left transition-opacity ${
        interactive ? "cursor-pointer opacity-90 hover:opacity-100" : "cursor-default opacity-80"
      }`}
    >
      <div className="relative aspect-square w-full overflow-hidden rounded-lg border border-dashed border-border bg-surface/60">
        {!imgFailed ? (
          <img
            src={album.cover_url}
            alt={album.title}
            loading="lazy"
            onError={() => setImgFailed(true)}
            className={`h-full w-full object-cover transition-[opacity,filter] duration-200 ${
              job?.status === "completed"
                ? "opacity-100"
                : "opacity-75 grayscale-[28%] group-hover:opacity-95 group-hover:grayscale-0"
            }`}
          />
        ) : (
          <div className="flex h-full w-full items-center justify-center text-ink-subtle">
            <Disc3 className="h-10 w-10 opacity-60" />
          </div>
        )}
        <span
          className={`pointer-events-none absolute top-2 left-2 inline-flex items-center gap-1 rounded-md border px-1.5 py-0.5 font-mono text-[10px] font-medium backdrop-blur-md ${
            job?.status === "completed"
              ? "border-ok/45 bg-bg/85 text-ok"
              : active
                ? "border-accent/45 bg-bg/85 text-accent-strong"
                : job?.status === "failed"
                  ? "border-danger/45 bg-bg/85 text-danger"
                  : slskdEnabled
                    ? "border-accent/35 bg-bg/85 text-accent-strong"
                    : "border-white/15 bg-bg/80 text-ink-muted"
          }`}
        >
          {active && <Loader2 className="h-2.5 w-2.5 animate-spin" />}
          {job?.status === "completed" && <CheckCircle2 className="h-2.5 w-2.5" />}
          {!job && slskdEnabled && <Download className="h-2.5 w-2.5" />}
          <span>{badgeLabel}</span>
        </span>
      </div>
      <div className="min-w-0">
        <div className="truncate text-sm font-medium text-ink/90 group-hover:text-ink">
          {album.title}
        </div>
        <div className="truncate font-mono text-xs text-ink-subtle tabular-nums">
          {album.year ?? "Estúdio"}
        </div>
      </div>
    </button>
  );
}

export function ArtistDetailView({ id }: { id: string }) {
  const config = useSarauStore((s) => s.config);
  const goBack = useSarauStore((s) => s.goBack);
  const navigate = useSarauStore((s) => s.navigate);
  const playTracks = useSarauStore((s) => s.playTracks);
  const toggleStar = useSarauStore((s) => s.toggleStar);
  const slskdEnabled = useSarauStore((s) => s.slskdEnabled);
  const downloadJobs = useSarauStore((s) => s.downloadJobs);
  const requestAlbumDownload = useSarauStore((s) => s.requestAlbumDownload);

  const [detail, setDetail] = useState<ArtistDetail | null>(null);
  const [discography, setDiscography] = useState<ArtistDiscographyCheck | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [bioExpanded, setBioExpanded] = useState(false);
  const [showAllTracks, setShowAllTracks] = useState(false);
  const [albumSort, setAlbumSort] = useState<AlbumSort>("newest");
  const [starred, setStarred] = useState(false);
  const [mixing, setMixing] = useState(false);
  const [genreEditorOpen, setGenreEditorOpen] = useState(false);
  const [genreNotice, setGenreNotice] = useState<string | null>(null);

  const lang = resolveLocale(config.locale);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    setDiscography(null);
    setBioExpanded(false);
    setShowAllTracks(false);

    getArtistDetail(config, id)
      .then((data) => {
        if (!cancelled) {
          setDetail(data);
          setStarred(data.artist.starred);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar artista.");
          setLoading(false);
        }
      });

    getArtistDiscography(config, id, lang)
      .then((check) => {
        if (!cancelled) setDiscography(check);
      })
      .catch(() => {
        // Non-blocking optional enrichment.
      });

    return () => {
      cancelled = true;
    };
  }, [config, id, lang]);

  const sortedAlbums = useMemo(() => {
    const list = [...(detail?.albums ?? [])];
    if (albumSort === "oldest") {
      list.sort((a, b) => (a.year ?? 9999) - (b.year ?? 9999) || a.name.localeCompare(b.name));
    } else if (albumSort === "title") {
      list.sort((a, b) => a.name.localeCompare(b.name));
    } else {
      list.sort((a, b) => (b.year ?? 0) - (a.year ?? 0) || a.name.localeCompare(b.name));
    }
    return list;
  }, [detail?.albums, albumSort]);

  if (loading) return <StateNotice kind="loading" message="Carregando artista..." />;
  if (error || !detail) {
    return <StateNotice kind="error" title="Artista indisponível" message={error ?? "Erro"} />;
  }

  const totalTracks = detail.albums.reduce((acc, a) => acc + (a.song_count || 0), 0);
  const years = detail.albums.map((a) => a.year).filter((y): y is number => Boolean(y && y > 0));
  const eraText =
    years.length > 0
      ? Math.min(...years) === Math.max(...years)
        ? `${Math.min(...years)}`
        : `${Math.min(...years)}–${Math.max(...years)}`
      : null;

  const biography = detail.biography || discography?.biography || null;
  const topTracks = detail.top_tracks ?? [];
  const visibleTracks = showAllTracks ? topTracks : topTracks.slice(0, 5);
  const similarArtists = detail.similar_artists ?? [];
  const missingAlbums = discography?.missing_albums ?? [];

  const handleMix = async () => {
    setMixing(true);
    try {
      const mix = await getMix(config, { kind: "artist", id: detail.artist.id, size: 40 });
      if (mix.tracks.length > 0) playTracks(mix.tracks, 0);
    } finally {
      setMixing(false);
    }
  };

  return (
    <div className="flex flex-col gap-10 pb-10">
      <button
        type="button"
        onClick={goBack}
        className="btn-press inline-flex w-fit items-center gap-2 rounded-md text-sm text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="h-4 w-4" />
        <span>Voltar</span>
      </button>

      {/* Cinematic Artist Hero */}
      <header className="relative flex flex-col gap-6 overflow-hidden rounded-3xl border border-border-subtle bg-gradient-to-br from-accent/18 via-surface to-surface p-6 sm:flex-row sm:items-end sm:p-8">
        <div
          className="h-36 w-36 shrink-0 overflow-hidden rounded-full border border-white/10 bg-surface-elevated sm:h-44 sm:w-44"
          style={{ boxShadow: "var(--shadow-cover)" }}
        >
          {detail.artist.cover_art_id ? (
            <Artwork
              coverId={detail.artist.cover_art_id}
              alt={detail.artist.name}
              size={500}
              className="h-full w-full"
            />
          ) : (
            <div className="flex h-full w-full items-center justify-center text-ink-subtle">
              <Mic2 className="h-14 w-14" />
            </div>
          )}
        </div>

        <div className="min-w-0 flex-1">
          <span className="text-xs font-medium text-accent-strong">
            Artista
          </span>
          <h1 className="mt-1 text-3xl font-bold tracking-tight text-ink sm:text-5xl">
            {detail.artist.name}
          </h1>
          <p className="mt-2 flex flex-wrap items-center gap-x-2.5 gap-y-1 text-sm text-ink-muted tabular-nums">
            <span>
              {detail.albums.length} {detail.albums.length === 1 ? "álbum" : "álbuns"}
            </span>
            {totalTracks > 0 && (
              <>
                <span className="opacity-45">·</span>
                <span>{totalTracks} faixas</span>
              </>
            )}
            {eraText && (
              <>
                <span className="opacity-45">·</span>
                <span className="font-mono text-xs">{eraText}</span>
              </>
            )}
            {discography && discography.total_studio_albums > 0 && (
              <>
                <span className="opacity-45">·</span>
                <span className="rounded-full bg-surface-elevated px-2.5 py-0.5 text-xs text-ink">
                  {discography.owned_studio_albums}/{discography.total_studio_albums} de estúdio
                </span>
              </>
            )}
          </p>

          <div className="mt-5 flex flex-wrap items-center gap-2.5">
            {topTracks.length > 0 && (
              <button
                type="button"
                onClick={() => playTracks(topTracks, 0)}
                className="btn-press inline-flex items-center gap-2 rounded-full bg-accent px-5 py-2.5 text-sm font-semibold text-accent-ink hover:bg-accent-strong"
              >
                <Play className="h-4 w-4 translate-x-0.5 fill-current" />
                <span>Tocar populares</span>
              </button>
            )}
            <button
              type="button"
              disabled={mixing}
              onClick={handleMix}
              className="btn-press inline-flex items-center gap-2 rounded-full border border-border bg-surface-elevated px-4 py-2.5 text-sm font-medium text-ink hover:bg-surface-hover disabled:opacity-50"
            >
              <Shuffle className="h-4 w-4 text-accent" />
              <span>{mixing ? "Montando..." : "Mix do artista"}</span>
            </button>
            <button
              type="button"
              onClick={async () => {
                const prev = starred;
                setStarred(!prev);
                const res = await toggleStar(detail.artist.id, prev);
                setStarred(res);
              }}
              aria-label={starred ? "Remover dos favoritos" : "Favoritar artista"}
              className={`btn-press inline-flex h-10 w-10 items-center justify-center rounded-full border ${
                starred
                  ? "border-accent/50 bg-accent-soft text-accent"
                  : "border-border bg-surface-elevated text-ink-muted hover:text-ink"
              }`}
            >
              <Heart className={`h-4 w-4 ${starred ? "fill-current" : ""}`} />
            </button>
            <button
              type="button"
              onClick={() => setGenreEditorOpen(true)}
              className="btn-press inline-flex items-center gap-2 rounded-full bg-surface-elevated px-4 py-2.5 text-sm font-medium text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <Tag className="h-4 w-4" />
              <span>Editar gêneros</span>
            </button>
          </div>
          {genreNotice && (
            <button
              type="button"
              onClick={() => setGenreNotice(null)}
              className="mt-2 inline-block rounded-full bg-emerald-500/12 px-3 py-1 text-xs text-emerald-300"
            >
              {genreNotice}
            </button>
          )}
        </div>
      </header>

      {/* Top Tracks */}
      {topTracks.length > 0 && (
        <section className="flex flex-col gap-3">
          <div className="flex items-center justify-between">
            <h2 className="text-xl font-semibold tracking-tight text-ink">Faixas mais famosas</h2>
            {topTracks.length > 5 && (
              <button
                type="button"
                onClick={() => setShowAllTracks((v) => !v)}
                className="text-xs font-semibold text-accent-strong hover:underline"
              >
                {showAllTracks ? "Ver menos" : `Ver todas (${topTracks.length})`}
              </button>
            )}
          </div>
          <div className="flex flex-col divide-y divide-border-subtle rounded-2xl border border-border-subtle bg-surface/60">
            {visibleTracks.map((track, idx) => {
              const fmt = track.suffix?.toUpperCase();
              const lossless = isLosslessFormat(fmt);
              return (
                <button
                  key={`${track.id}-${idx}`}
                  type="button"
                  onClick={() => playTracks(topTracks, idx)}
                  className="group flex items-center gap-3.5 px-4 py-2.5 text-left transition-colors hover:bg-surface-hover"
                >
                  <span className="w-5 text-center font-mono text-xs text-ink-subtle group-hover:text-accent">
                    {idx + 1}
                  </span>
                  <Artwork
                    coverId={track.cover_art_id}
                    alt={track.album}
                    size={96}
                    className="h-10 w-10 shrink-0 rounded-md"
                  />
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-sm font-medium text-ink group-hover:text-accent-strong">
                      {track.title}
                    </div>
                    <div className="truncate text-xs text-ink-muted">
                      {track.album}
                      {track.year ? ` · ${track.year}` : ""}
                    </div>
                  </div>
                  {fmt && (
                    <span
                      className={`hidden rounded px-1.5 py-0.5 font-mono text-[10px] font-semibold sm:inline-block ${
                        lossless
                          ? "bg-accent-soft text-accent-strong"
                          : "bg-surface-elevated text-ink-subtle"
                      }`}
                    >
                      {fmt}
                    </span>
                  )}
                  <span className="font-mono text-xs text-ink-subtle tabular-nums">
                    {formatDuration(track.duration_ms)}
                  </span>
                </button>
              );
            })}
          </div>
        </section>
      )}

      {/* Discography */}
      <section className="flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-xl font-semibold tracking-tight text-ink">Discografia</h2>
          <LayoutGroup id="artist-album-sort">
            <div className="flex items-center gap-1 rounded-full border border-border bg-surface p-1">
              {(
                [
                  ["newest", "Recentes"],
                  ["oldest", "Antigos"],
                  ["title", "A–Z"],
                ] as const
              ).map(([mode, label]) => {
                const active = albumSort === mode;
                return (
                  <button
                    key={mode}
                    type="button"
                    onClick={() => setAlbumSort(mode)}
                    className={`btn-press relative rounded-full px-3 py-1 text-xs font-medium ${
                      active ? "text-accent-ink" : "text-ink-muted hover:text-ink"
                    }`}
                  >
                    {active && (
                      <motion.span
                        layoutId="artist-sort-pill"
                        transition={{ type: "spring", stiffness: 500, damping: 36 }}
                        className="pointer-events-none absolute inset-0 rounded-full bg-accent"
                      />
                    )}
                    <span className="relative z-10">{label}</span>
                  </button>
                );
              })}
            </div>
          </LayoutGroup>
        </div>

        {sortedAlbums.length === 0 ? (
          <StateNotice kind="empty" message="Nenhum álbum listado para este artista." />
        ) : (
          <div className="album-grid">
            {sortedAlbums.map((album) => (
              <AlbumCard key={album.id} album={album} hideArtist />
            ))}
          </div>
        )}
      </section>

      {/* Missing Discography (MusicBrainz) */}
      {missingAlbums.length > 0 && (
        <section className="flex flex-col gap-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-xl font-semibold tracking-tight text-ink">
                Faltando na sua biblioteca
              </h2>
              <p className="text-xs text-ink-muted">
                Álbuns de estúdio encontrados no MusicBrainz que ainda não estão no seu Navidrome.
              </p>
            </div>
            {discography && discography.total_studio_albums > 0 && (
              <span className="rounded-full border border-border bg-surface px-3 py-1 font-mono text-xs text-ink-muted">
                {discography.owned_studio_albums} de {discography.total_studio_albums} completos
              </span>
            )}
          </div>
          <div className="album-grid">
            {missingAlbums.map((m) => (
              <MissingAlbumCard
                key={m.mbid}
                album={m}
                artistName={detail.artist.name}
                slskdEnabled={slskdEnabled}
                job={findMatchingJob(downloadJobs, detail.artist.name, m.title)}
                onDownload={() =>
                  void requestAlbumDownload({
                    artist: detail.artist.name,
                    album: m.title,
                    year: m.year ?? null,
                    mbid: m.mbid,
                    cover_url: m.cover_url,
                  })
                }
                onOpenAlbum={(albumId) => navigate({ name: "album", id: albumId })}
              />
            ))}
          </div>
        </section>
      )}

      {/* Similar Artists */}
      {similarArtists.length > 0 && (
        <section className="flex flex-col gap-4">
          <h2 className="text-xl font-semibold tracking-tight text-ink">Artistas parecidos</h2>
          <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 md:grid-cols-5 lg:grid-cols-6">
            {similarArtists.slice(0, 6).map((sim) => (
              <button
                key={sim.id}
                type="button"
                onClick={() => navigate({ name: "artist", id: sim.id })}
                className="group flex min-w-0 flex-col items-center gap-2 rounded-xl p-2 text-center hover:bg-surface-hover"
              >
                <div className="aspect-square w-full overflow-hidden rounded-full bg-surface-elevated">
                  {sim.cover_art_id ? (
                    <Artwork
                      coverId={sim.cover_art_id}
                      alt={sim.name}
                      size={240}
                      className="artwork-zoom h-full w-full"
                    />
                  ) : (
                    <div className="flex h-full w-full items-center justify-center text-ink-subtle">
                      <Mic2 className="h-7 w-7" />
                    </div>
                  )}
                </div>
                <span className="w-full truncate text-xs font-medium text-ink group-hover:text-accent-strong">
                  {sim.name}
                </span>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Band Synopsis / Biography */}
      {biography && (
        <section className="rounded-2xl border border-border-subtle bg-surface/75 p-5 sm:p-6">
          <h2 className="text-sm font-semibold tracking-wider text-ink-subtle uppercase">Sobre</h2>
          <p
            className={`mt-2 max-w-4xl text-sm leading-relaxed text-ink-muted ${
              bioExpanded ? "" : "line-clamp-3"
            }`}
          >
            {biography}
          </p>
          {biography.length > 220 && (
            <button
              type="button"
              onClick={() => setBioExpanded((e) => !e)}
              className="mt-2 text-xs font-semibold text-accent-strong hover:underline"
            >
              {bioExpanded ? "Mostrar menos" : "Ler mais"}
            </button>
          )}
        </section>
      )}

      <GenreEditorModal
        target={
          genreEditorOpen
            ? { kind: "artist", artist: detail.artist, albumCount: detail.albums.length }
            : null
        }
        onClose={() => setGenreEditorOpen(false)}
        onSaved={(res) => {
          setGenreEditorOpen(false);
          setGenreNotice(`${res.updated_files} faixas em ${res.updated_albums} álbuns atualizadas`);
        }}
      />
    </div>
  );
}
