import { useEffect, useState } from "react";
import {
  ArrowLeft,
  ChevronDown,
  ChevronUp,
  HardDrive,
  Heart,
  ListPlus,
  Loader2,
  Play,
  Share2,
  Shuffle,
  Tag,
  Trash2,
  Upload,
} from "lucide-react";
import type { AlbumDetail, AlbumLinerNotes, Track } from "../types/protocol";
import { getAlbumDetail, getAlbumNotes } from "../lib/api";
import { isTauriEnvironment } from "../lib/config";
import { formatTotalDuration } from "../lib/format";
import {
  deviceMatchesPortableProfile,
  scanAndReconcilePortableDevice,
  syncSingleAlbumToPortableDevice,
} from "../lib/portableScan";
import { portableDeleteAlbumDir } from "../lib/tauriBridge";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumShareModal } from "../components/AlbumShareModal";
import { Artwork } from "../components/Artwork";
import { GenreEditorModal, type GenreEditorTarget } from "../components/GenreEditorModal";
import { StateNotice } from "../components/StateNotice";
import { TrackRow } from "../components/TrackRow";

export function AlbumDetailView({ id }: { id: string }) {
  const config = useSarauStore((s) => s.config);
  const playTracks = useSarauStore((s) => s.playTracks);
  const sendCommand = useSarauStore((s) => s.sendCommand);
  const toggleStar = useSarauStore((s) => s.toggleStar);
  const ipodSelected = useSarauStore((s) => s.ipodSelection.album_ids.includes(id));
  const toggleIpodAlbum = useSarauStore((s) => s.toggleIpodAlbum);
  const deviceBadges = useSarauStore((s) => s.portableAlbumDevices[id]);
  const activeProfile = useSarauStore(
    (s) =>
      s.portableProfiles.profiles.find((x) => x.id === s.portableProfiles.active_profile_id) ??
      s.portableProfiles.profiles[0],
  );
  const ipodDevices = useSarauStore((s) => s.ipodDevices);
  const activeScan = useSarauStore((s) =>
    activeProfile ? (s.portableDeviceScans[activeProfile.id] ?? null) : null,
  );
  const setPortableDeviceScan = useSarauStore((s) => s.setPortableDeviceScan);
  const refreshIpodDevices = useSarauStore((s) => s.refreshIpodDevices);
  const refreshPortableProfiles = useSarauStore((s) => s.refreshPortableProfiles);
  const refreshPortableAlbumDevices = useSarauStore((s) => s.refreshPortableAlbumDevices);
  const activeProfileShort = (() => {
    const p = activeProfile;
    if (!p) return "Portátil";
    if (p.preset === "ipod_rockbox") return "iPod";
    if (p.preset === "echo_mini") return "Echo Mini";
    if (p.preset === "sony_walkman") return "Sony";
    return p.name.slice(0, 12);
  })();
  const isTauri = isTauriEnvironment();
  const connectedDevice =
    isTauri && activeProfile
      ? (ipodDevices.find((d) => deviceMatchesPortableProfile(d, activeProfile)) ?? null)
      : null;
  const activeMatchedEntry = activeScan?.items.find((e) => e.album?.id === id) ?? null;
  const isOnActiveDevice =
    Boolean(activeMatchedEntry) ||
    Boolean(deviceBadges?.some((b) => b.profile_id === activeProfile?.id && b.synced));
  const navigate = useSarauStore((s) => s.navigate);
  const goBack = useSarauStore((s) => s.goBack);
  const currentPlayingTrackId = useSarauStore((s) =>
    s.snapshot && s.snapshot.current_index !== null
      ? (s.snapshot.queue[s.snapshot.current_index]?.id ?? null)
      : null,
  );

  const [detail, setDetail] = useState<AlbumDetail | null>(null);
  const [notes, setNotes] = useState<AlbumLinerNotes | null>(null);
  const [notesExpanded, setNotesExpanded] = useState(false);
  const [shareOpen, setShareOpen] = useState(false);
  const [genreTarget, setGenreTarget] = useState<GenreEditorTarget | null>(null);
  const [genreNotice, setGenreNotice] = useState<string | null>(null);
  const [portableBusy, setPortableBusy] = useState(false);
  const [confirmRemovePortable, setConfirmRemovePortable] = useState(false);
  const [portableNotice, setPortableNotice] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [starred, setStarred] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    setNotes(null);
    setNotesExpanded(false);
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
    getAlbumNotes(config, id, navigator.language?.slice(0, 2) || "pt")
      .then((data) => {
        if (!cancelled) setNotes(data);
      })
      .catch(() => {
        // Liner notes are optional enrichment.
      });
    return () => {
      cancelled = true;
    };
  }, [config, id]);

  if (loading) return <StateNotice kind="loading" message="Carregando disco…" />;
  if (error || !detail) {
    return <StateNotice kind="error" title="Álbum indisponível" message={error ?? "Erro"} />;
  }

  const { album, tracks } = detail;
  const genreList = album.genres?.length ? album.genres : album.genre ? [album.genre] : [];

  const reloadAlbum = () => {
    getAlbumDetail(config, id)
      .then((data) => {
        setDetail(data);
        setStarred(data.album.starred);
      })
      .catch(() => {});
  };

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
    <div className="flex flex-col gap-8 pb-10">
      <button
        type="button"
        onClick={goBack}
        className="btn-press inline-flex w-fit items-center gap-2 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs font-medium whitespace-nowrap text-ink-muted hover:bg-surface-hover hover:text-ink"
      >
        <ArrowLeft className="h-3.5 w-3.5" />
        <span>Voltar</span>
      </button>

      {/* LP Gatefold Header */}
      <header className="flex flex-col gap-6 border-b border-border pb-7 sm:flex-row sm:items-end">
        <div
          className="aspect-square w-48 shrink-0 overflow-hidden rounded-[8px] bg-surface-elevated sm:w-56"
          style={{ boxShadow: "var(--shadow-cover)" }}
        >
          <Artwork
            coverId={album.cover_art_id}
            alt={album.name}
            size={640}
            priority
            className="h-full w-full"
          />
        </div>

        <div className="flex min-w-0 flex-1 flex-col items-start gap-2.5">
          <h1 className="text-3xl font-bold tracking-tight text-ink sm:text-4xl">
            {album.name}
          </h1>

          <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-ink-muted">
            <button
              type="button"
              onClick={() => {
                if (album.artist_id) navigate({ name: "artist", id: album.artist_id });
              }}
              className="font-semibold text-ink hover:text-accent-strong hover:underline"
            >
              {album.artist}
            </button>
            {album.year && (
              <>
                <span className="sarau-datum-sep" aria-hidden="true" />
                <span className="tabular-nums">{album.year}</span>
              </>
            )}
            <span className="sarau-datum-sep" aria-hidden="true" />
            <span className="tabular-nums">
              {tracks.length} {tracks.length === 1 ? "faixa" : "faixas"}
            </span>
            <span className="sarau-datum-sep" aria-hidden="true" />
            <span className="tabular-nums">{formatTotalDuration(album.duration_ms)}</span>
            {album.audio_format && (
              <>
                <span className="sarau-datum-sep" aria-hidden="true" />
                <span className="font-medium text-accent-strong">{album.audio_format}</span>
              </>
            )}
          </div>

          <div className="mt-1 flex flex-wrap items-center gap-1.5">
            {genreList.map((g) => (
              <button
                key={g}
                type="button"
                onClick={() => navigate({ name: "genre", genre: g })}
                className="btn-press inline-flex items-center gap-1.5 rounded-[4px] border border-border-subtle bg-surface-elevated px-2.5 py-1 text-xs font-medium text-ink hover:border-accent-border hover:text-accent-strong"
              >
                <span className="h-1 w-1 bg-accent" aria-hidden="true" />
                <span>{g}</span>
              </button>
            ))}
            <button
              type="button"
              onClick={() => setGenreTarget({ kind: "album", album, trackCount: tracks.length })}
              className="btn-press inline-flex items-center gap-1.5 rounded-[4px] border border-dashed border-border px-2.5 py-1 text-xs font-medium whitespace-nowrap text-ink-muted hover:border-accent-border hover:text-ink"
            >
              <Tag className="h-3 w-3 text-accent" />
              <span>{genreList.length === 0 ? "Adicionar gêneros" : "Editar gêneros"}</span>
            </button>
          </div>

          {deviceBadges && deviceBadges.length > 0 && (
            <div className="flex flex-wrap items-center gap-1.5">
              {deviceBadges.map((b) => (
                <button
                  key={b.profile_id}
                  type="button"
                  onClick={() => navigate({ name: "ipod" })}
                  title={b.synced ? `Sincronizado em ${b.name}` : `Na fila para ${b.name}`}
                  className={`btn-press inline-flex items-center gap-1.5 rounded-[4px] border px-2 py-0.5 text-xs font-medium ${
                    b.synced
                      ? "border-ok/35 bg-ok-soft text-ok"
                      : "border-border-subtle bg-surface-elevated text-ink-muted"
                  }`}
                >
                  <HardDrive className="h-3 w-3" />
                  <span>{b.synced ? `No ${b.short_label}` : `Na fila · ${b.short_label}`}</span>
                </button>
              ))}
            </div>
          )}

          {genreNotice && (
            <button
              type="button"
              onClick={() => setGenreNotice(null)}
              className="w-fit rounded-[4px] bg-ok-soft px-3 py-1 text-xs font-medium text-ok"
            >
              {genreNotice}
            </button>
          )}

          {portableNotice && (
            <button
              type="button"
              onClick={() => setPortableNotice(null)}
              className={`w-fit rounded-[4px] px-3 py-1 text-xs font-medium ${
                portableNotice.kind === "ok"
                  ? "bg-ok-soft text-ok"
                  : "bg-danger-soft text-danger"
              }`}
            >
              {portableNotice.text}
            </button>
          )}

          <div className="mt-3 flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => playTracks(tracks, 0)}
              disabled={tracks.length === 0}
              className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-5 py-2.5 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
            >
              <Play className="h-4 w-4 translate-x-0.5 fill-current" />
              <span>Tocar disco</span>
            </button>

            <button
              type="button"
              onClick={handleShufflePlay}
              disabled={tracks.length === 0}
              className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface px-4 py-2.5 text-sm font-medium whitespace-nowrap text-ink hover:bg-surface-hover"
            >
              <Shuffle className="h-4 w-4 text-accent" />
              <span>Aleatório</span>
            </button>

            <button
              type="button"
              onClick={() => sendCommand({ action: "add_to_queue", tracks })}
              disabled={tracks.length === 0}
              aria-label="Adicionar álbum à fila"
              title="Adicionar à fila"
              className="btn-press inline-flex h-10 w-10 items-center justify-center rounded-[6px] border border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <ListPlus className="h-4 w-4" />
            </button>

            <button
              type="button"
              onClick={handleStar}
              aria-label={starred ? "Remover álbum dos favoritos" : "Favoritar álbum"}
              className={`btn-press inline-flex h-10 w-10 items-center justify-center rounded-[6px] border hover:bg-surface-hover ${
                starred
                  ? "border-accent-border bg-accent-soft text-accent"
                  : "border-border bg-surface text-ink-muted hover:text-ink"
              }`}
            >
              <Heart className={`h-4 w-4 ${starred ? "fill-current" : ""}`} />
            </button>

            <button
              type="button"
              onClick={() => setShareOpen(true)}
              aria-label="Compartilhar álbum nos Stories"
              title="Compartilhar Story"
              className="btn-press inline-flex h-10 w-10 items-center justify-center rounded-[6px] border border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <Share2 className="h-4 w-4" />
            </button>

            <button
              type="button"
              onClick={() => void toggleIpodAlbum(album.id)}
              title={
                ipodSelected
                  ? `Remover da fila de ${activeProfileShort}`
                  : `Adicionar à fila de ${activeProfileShort}`
              }
              className={`btn-press inline-flex h-10 items-center gap-1.5 rounded-[6px] border px-3 text-xs font-medium whitespace-nowrap ${
                ipodSelected
                  ? "border-accent-border bg-accent-soft text-accent-strong"
                  : "border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
              }`}
            >
              <HardDrive className="h-3.5 w-3.5" />
              <span>{ipodSelected ? `Na fila · ${activeProfileShort}` : `+ Fila · ${activeProfileShort}`}</span>
            </button>

            {connectedDevice && activeProfile && !isOnActiveDevice && (
              <button
                type="button"
                disabled={portableBusy}
                onClick={() => {
                  setPortableBusy(true);
                  setPortableNotice(null);
                  syncSingleAlbumToPortableDevice(
                    config,
                    activeProfile,
                    connectedDevice.mount_path,
                    album.id,
                  )
                    .then(({ report, scan }) => {
                      setPortableDeviceScan(activeProfile.id, scan);
                      void refreshIpodDevices();
                      void refreshPortableProfiles();
                      void refreshPortableAlbumDevices();
                      setPortableNotice({
                        kind: report.errors.length > 0 && report.copied_tracks === 0 ? "err" : "ok",
                        text: `Enviado para ${activeProfileShort}: ${report.copied_tracks} faixa(s) copiada(s).`,
                      });
                    })
                    .catch((err) => {
                      setPortableNotice({
                        kind: "err",
                        text: err instanceof Error ? err.message : "Erro ao enviar álbum.",
                      });
                    })
                    .finally(() => setPortableBusy(false));
                }}
                className="btn-press inline-flex h-10 items-center gap-1.5 rounded-[6px] bg-accent px-3.5 text-xs font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong disabled:opacity-50"
              >
                {portableBusy ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : (
                  <Upload className="h-3.5 w-3.5" />
                )}
                <span>Enviar p/ {activeProfileShort}</span>
              </button>
            )}

            {connectedDevice && activeProfile && isOnActiveDevice && (
              confirmRemovePortable ? (
                <div className="inline-flex h-10 items-center gap-1.5">
                  <button
                    type="button"
                    disabled={portableBusy}
                    onClick={() => {
                      setPortableBusy(true);
                      setPortableNotice(null);
                      const resolveAndDelete = async () => {
                        let relDir = activeMatchedEntry?.scanned.rel_dir ?? null;
                        if (!relDir) {
                          const fresh = await scanAndReconcilePortableDevice(
                            config,
                            activeProfile,
                            connectedDevice.mount_path,
                          );
                          setPortableDeviceScan(activeProfile.id, fresh);
                          relDir =
                            fresh.items.find((e) => e.album?.id === album.id)?.scanned.rel_dir ??
                            null;
                        }
                        if (!relDir) {
                          throw new Error("Pasta deste álbum não encontrada no dispositivo.");
                        }
                        await portableDeleteAlbumDir(connectedDevice.mount_path, relDir);
                        const after = await scanAndReconcilePortableDevice(
                          config,
                          activeProfile,
                          connectedDevice.mount_path,
                        );
                        setPortableDeviceScan(activeProfile.id, after);
                        void refreshIpodDevices();
                        void refreshPortableProfiles();
                        void refreshPortableAlbumDevices();
                      };
                      resolveAndDelete()
                        .then(() => {
                          setConfirmRemovePortable(false);
                          setPortableNotice({
                            kind: "ok",
                            text: `Removido de ${activeProfileShort}. Servidor intacto.`,
                          });
                        })
                        .catch((err) => {
                          setPortableNotice({
                            kind: "err",
                            text: err instanceof Error ? err.message : "Erro ao remover.",
                          });
                        })
                        .finally(() => setPortableBusy(false));
                    }}
                    className="btn-press inline-flex h-10 items-center gap-1.5 rounded-[6px] bg-danger px-3 text-xs font-semibold whitespace-nowrap text-white disabled:opacity-50"
                  >
                    {portableBusy ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : null}
                    <span>Confirmar remoção?</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => setConfirmRemovePortable(false)}
                    className="btn-press h-10 rounded-[6px] border border-border bg-surface px-2.5 text-xs text-ink-muted hover:text-ink"
                  >
                    Cancelar
                  </button>
                </div>
              ) : (
                <button
                  type="button"
                  onClick={() => setConfirmRemovePortable(true)}
                  title={`Remover somente de ${activeProfileShort} (servidor intacto)`}
                  className="btn-press inline-flex h-10 items-center gap-1.5 rounded-[6px] border border-danger/35 bg-danger-soft px-3 text-xs font-medium whitespace-nowrap text-danger hover:bg-danger hover:text-white"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                  <span>Remover do {activeProfileShort}</span>
                </button>
              )
            )}
          </div>
        </div>
      </header>

      {/* Tracklist Ledger */}
      <div className="flex flex-col">
        <div className="grid grid-cols-[2rem_minmax(0,1fr)_auto_auto_3.5rem] gap-3 border-b border-border px-3 pb-2 text-xs font-medium text-ink-subtle">
          <span className="text-center">#</span>
          <span>Faixa</span>
          <span className="hidden lg:block">Formato</span>
          <span />
          <span className="text-right">Duração</span>
        </div>
        <div className="flex flex-col">
          {tracks.map((track, idx) => (
            <TrackRow
              key={track.id}
              track={track}
              index={idx}
              allTracks={tracks}
              showAlbum={false}
              onEditGenres={(tr: Track) => setGenreTarget({ kind: "track", track: tr })}
            />
          ))}
        </div>
      </div>

      {/* Editorial Liner Notes Insert */}
      {notes &&
        (notes.notes || notes.label || notes.catalog_number || notes.credits.length > 0) && (
          <section className="flex flex-col gap-5 border-t-2 border-border pt-6">
            <div className="flex flex-wrap items-baseline justify-between gap-3">
              <h2 className="flex items-center gap-2.5 text-lg font-bold tracking-tight text-ink">
                <span className="sarau-square-dot" aria-hidden="true" />
                <span>Encarte e ficha técnica</span>
              </h2>
              <div className="flex flex-wrap items-center gap-2.5 text-xs tabular-nums text-ink-subtle">
                {notes.label && <span className="text-ink-muted">{notes.label}</span>}
                {notes.label && notes.catalog_number && (
                  <span className="sarau-datum-sep" aria-hidden="true" />
                )}
                {notes.catalog_number && <span>Catálogo {notes.catalog_number}</span>}
                {notes.country && (
                  <>
                    <span className="sarau-datum-sep" aria-hidden="true" />
                    <span>{notes.country}</span>
                  </>
                )}
                {notes.release_date && (
                  <>
                    <span className="sarau-datum-sep" aria-hidden="true" />
                    <span>{notes.release_date}</span>
                  </>
                )}
              </div>
            </div>

            {notes.notes && (
              <div className="max-w-[65ch]">
                <p
                  className={`text-[15px] leading-relaxed whitespace-pre-line text-ink-muted ${
                    notesExpanded ? "" : "line-clamp-4"
                  }`}
                >
                  {notes.notes}
                </p>
                {notes.notes.length > 260 && (
                  <button
                    type="button"
                    onClick={() => setNotesExpanded((v) => !v)}
                    className="mt-2.5 inline-flex items-center gap-1 text-xs font-semibold whitespace-nowrap text-accent-strong hover:underline"
                  >
                    {notesExpanded ? (
                      <>
                        <span>Recolher</span>
                        <ChevronUp className="h-3.5 w-3.5" />
                      </>
                    ) : (
                      <>
                        <span>Ler encarte</span>
                        <ChevronDown className="h-3.5 w-3.5" />
                      </>
                    )}
                  </button>
                )}
              </div>
            )}

            {notes.credits.length > 0 && (
              <div className="grid grid-cols-1 gap-x-8 gap-y-2 border-t border-border-subtle pt-4 sm:grid-cols-2 lg:grid-cols-3">
                {notes.credits.map((credit, idx) => (
                  <div
                    key={`${credit.role}-${credit.name}-${idx}`}
                    className="flex items-baseline justify-between gap-3 border-b border-border-subtle/50 pb-1.5 text-xs"
                  >
                    <span className="shrink-0 text-ink-subtle">{credit.role}</span>
                    <span className="truncate font-medium text-ink">{credit.name}</span>
                  </div>
                ))}
              </div>
            )}
          </section>
        )}

      <AlbumShareModal
        open={shareOpen}
        onClose={() => setShareOpen(false)}
        detail={detail}
        currentPlayingTrackId={currentPlayingTrackId}
      />

      <GenreEditorModal
        target={genreTarget}
        onClose={() => setGenreTarget(null)}
        onSaved={(res) => {
          setGenreTarget(null);
          setGenreNotice(`${res.updated_files} faixas gravadas nas tags`);
          reloadAlbum();
        }}
      />
    </div>
  );
}
