import { useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "motion/react";
import {
  Cpu,
  Globe,
  Heart,
  Laptop,
  ListMusic,
  Maximize2,
  MonitorSpeaker,
  PartyPopper,
  Pause,
  Play,
  Radio,
  Repeat,
  Repeat1,
  Shuffle,
  SkipBack,
  SkipForward,
  Smartphone,
  Speaker,
  Tv,
  Volume2,
  VolumeX,
} from "lucide-react";
import type { DeviceKind } from "../types/protocol";
import { formatAudioSpec, formatDuration } from "../lib/format";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "./Artwork";
import { ScrubSlider } from "./ScrubSlider";
import { SleepTimerButton } from "./SleepTimerPopover";

function ActiveDeviceIcon({ kind }: { kind: DeviceKind | undefined }) {
  switch (kind) {
    case "desktop":
      return <Laptop className="h-4 w-4 shrink-0" />;
    case "web":
      return <Globe className="h-4 w-4 shrink-0" />;
    case "android":
      return <Smartphone className="h-4 w-4 shrink-0" />;
    case "fire_tv":
      return <Tv className="h-4 w-4 shrink-0" />;
    case "alexa":
      return <Speaker className="h-4 w-4 shrink-0" />;
    case "daemon":
      return <Cpu className="h-4 w-4 shrink-0" />;
    default:
      return <MonitorSpeaker className="h-4 w-4 shrink-0" />;
  }
}

export function PlayerBar() {
  const snapshot = useSarauStore((s) => s.snapshot);
  const config = useSarauStore((s) => s.config);
  const positionMs = useSarauStore((s) => s.positionMs);
  const queueOpen = useSarauStore((s) => s.queueOpen);
  const devicePickerOpen = useSarauStore((s) => s.devicePickerOpen);
  const setQueueOpen = useSarauStore((s) => s.setQueueOpen);
  const setDevicePickerOpen = useSarauStore((s) => s.setDevicePickerOpen);
  const setNowPlayingOpen = useSarauStore((s) => s.setNowPlayingOpen);
  const setPartyOpen = useSarauStore((s) => s.setPartyOpen);
  const partyStatus = useSarauStore((s) => s.partyStatus);
  const togglePlayPause = useSarauStore((s) => s.togglePlayPause);
  const nextTrack = useSarauStore((s) => s.nextTrack);
  const previousTrack = useSarauStore((s) => s.previousTrack);
  const seekTo = useSarauStore((s) => s.seekTo);
  const setVolume = useSarauStore((s) => s.setVolume);
  const cycleRepeat = useSarauStore((s) => s.cycleRepeat);
  const toggleShuffle = useSarauStore((s) => s.toggleShuffle);
  const toggleRadio = useSarauStore((s) => s.toggleRadio);
  const handoffTo = useSarauStore((s) => s.handoffTo);
  const toggleStar = useSarauStore((s) => s.toggleStar);
  const navigate = useSarauStore((s) => s.navigate);

  const track =
    snapshot && snapshot.current_index !== null
      ? snapshot.queue[snapshot.current_index]
      : undefined;
  const isPlaying = snapshot?.status === "playing";
  const durationMs = track?.duration_ms ?? 0;
  const volume = snapshot?.volume ?? 80;
  const activeDevice = snapshot?.devices.find((d) => d.id === snapshot.active_device_id);
  const isPlayingElsewhere =
    Boolean(snapshot?.active_device_id) && snapshot?.active_device_id !== config.deviceId;
  const audioSpec = track ? formatAudioSpec(track.suffix, track.bit_rate) : "";

  const [dragPosMs, setDragPosMs] = useState<number | null>(null);
  const [dragVolume, setDragVolume] = useState<number | null>(null);
  const lastNonZeroVolumeRef = useRef(100);
  const [starred, setStarred] = useState(track?.starred ?? false);
  const [heartPopKey, setHeartPopKey] = useState(0);

  useEffect(() => {
    if (volume > 0) {
      lastNonZeroVolumeRef.current = volume;
    }
  }, [volume]);

  useEffect(() => {
    setStarred(track?.starred ?? false);
  }, [track?.id, track?.starred]);

  const displayedPosMs = dragPosMs !== null ? dragPosMs : positionMs;
  const displayedVolume = dragVolume !== null ? dragVolume : volume;
  const progressRatio = durationMs > 0 ? Math.min(1, Math.max(0, displayedPosMs / durationMs)) : 0;

  const handleToggleStar = async () => {
    if (!track) return;
    const prev = starred;
    setStarred(!prev);
    if (!prev) setHeartPopKey((k) => k + 1);
    const result = await toggleStar(track.id, prev);
    setStarred(result);
  };

  return (
    <footer
      className="relative z-20 shrink-0 border-t border-border bg-surface"
      style={{ boxShadow: "var(--shadow-console)" }}
    >
      {track && (
        <div
          className="mobile-progress-hairline md:hidden"
          style={{ ["--ratio" as string]: progressRatio }}
          aria-hidden="true"
        >
          <div className="mobile-progress-hairline-fill" />
        </div>
      )}

      {isPlayingElsewhere && activeDevice && (
        <div className="flex items-center justify-between border-b border-border-subtle bg-accent-soft px-4 py-1 text-xs text-accent-strong md:px-6">
          <span className="flex items-center gap-2 truncate">
            <span className="sarau-square-dot" aria-hidden="true" />
            <ActiveDeviceIcon kind={activeDevice.kind} />
            <span className="truncate">
              Reproduzindo em <strong>{activeDevice.name}</strong>
            </span>
          </span>
          <button
            type="button"
            onClick={() => handoffTo(config.deviceId)}
            className="btn-press shrink-0 whitespace-nowrap font-semibold underline underline-offset-2 hover:text-ink"
          >
            Ouvir aqui
          </button>
        </div>
      )}

      <div className="grid h-[82px] grid-cols-[minmax(0,1fr)_auto] items-center gap-4 px-4 md:grid-cols-[minmax(0,1.15fr)_minmax(0,1.55fr)_minmax(0,1.15fr)] md:px-6">
        {/* Track info */}
        <div className="flex min-w-0 items-center gap-3">
          {track ? (
            <>
              <button
                type="button"
                onClick={() => setNowPlayingOpen(true)}
                aria-label="Expandir sala de escuta"
                className="group relative h-12 w-12 shrink-0 overflow-hidden rounded-[4px] bg-surface-elevated ring-1 ring-ink/10"
              >
                <Artwork
                  coverId={track.cover_art_id}
                  alt={track.album}
                  size={160}
                  className="h-full w-full"
                />
                <span className="absolute inset-0 flex items-center justify-center bg-scrim opacity-0 transition-opacity duration-150 group-hover:opacity-100">
                  <Maximize2 className="h-4 w-4 text-ink" />
                </span>
              </button>
              <motion.div
                key={track.id}
                initial={{ opacity: 0, y: 4 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
                className="min-w-0 flex-1"
              >
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      if (track.album_id) navigate({ name: "album", id: track.album_id });
                    }}
                    className="block max-w-full truncate text-left text-sm font-semibold text-ink hover:underline"
                  >
                    {track.title}
                  </button>
                  {audioSpec && (
                    <span className="hidden shrink-0 rounded-[3px] border border-border bg-surface-elevated px-1.5 py-0.5 text-[10px] font-medium tabular-nums text-ink-muted lg:inline-block">
                      {audioSpec}
                    </span>
                  )}
                </div>
                <button
                  type="button"
                  onClick={() => {
                    if (track.artist_id) navigate({ name: "artist", id: track.artist_id });
                  }}
                  className="block max-w-full truncate text-left text-xs text-ink-muted hover:text-ink"
                >
                  {track.artist}
                </button>
              </motion.div>
              <button
                type="button"
                onClick={handleToggleStar}
                aria-label={starred ? "Remover dos favoritos" : "Favoritar faixa"}
                className={`btn-press hidden shrink-0 rounded-md p-1.5 hover:bg-surface-hover sm:inline-flex ${
                  starred ? "text-accent" : "text-ink-subtle hover:text-ink"
                }`}
              >
                <motion.span
                  key={heartPopKey}
                  initial={heartPopKey > 0 ? { scale: 1.24 } : false}
                  animate={{ scale: 1 }}
                  transition={{ type: "spring", stiffness: 520, damping: 20 }}
                  className="inline-flex"
                >
                  <Heart className={`h-4 w-4 ${starred ? "fill-current" : ""}`} />
                </motion.span>
              </button>
            </>
          ) : (
            <div className="flex items-center gap-2.5 text-xs text-ink-subtle">
              <span className="h-1.5 w-1.5 bg-border" aria-hidden="true" />
              <span>Vitrola em repouso</span>
            </div>
          )}
        </div>

        {/* Center hi-fi transport deck */}
        <div className="flex flex-col items-center gap-1.5">
          <div className="flex items-center gap-2 md:gap-3">
            <button
              type="button"
              onClick={toggleShuffle}
              aria-label="Ordem aleatória"
              className={`btn-press hidden rounded-md p-1.5 sm:inline-flex ${
                snapshot?.shuffle ? "bg-accent-soft text-accent-strong" : "text-ink-muted hover:bg-surface-hover hover:text-ink"
              }`}
            >
              <Shuffle className="h-4 w-4" />
            </button>

            <button
              type="button"
              onClick={previousTrack}
              disabled={!track}
              aria-label="Faixa anterior"
              className="btn-press rounded-md p-1.5 text-ink hover:bg-surface-hover"
            >
              <SkipBack className="h-4 w-4 fill-current" />
            </button>

            <button
              type="button"
              onClick={togglePlayPause}
              disabled={!track}
              aria-label={isPlaying ? "Pausar" : "Tocar"}
              className="btn-press flex h-9 w-11 items-center justify-center rounded-md bg-accent text-accent-ink hover:bg-accent-strong"
            >
              <AnimatePresence mode="wait" initial={false}>
                {isPlaying ? (
                  <motion.span
                    key="pause"
                    initial={{ opacity: 0, scale: 0.9 }}
                    animate={{ opacity: 1, scale: 1 }}
                    exit={{ opacity: 0, scale: 0.9 }}
                    transition={{ duration: 0.11 }}
                    className="inline-flex"
                  >
                    <Pause className="h-4 w-4 fill-current" />
                  </motion.span>
                ) : (
                  <motion.span
                    key="play"
                    initial={{ opacity: 0, scale: 0.9 }}
                    animate={{ opacity: 1, scale: 1 }}
                    exit={{ opacity: 0, scale: 0.9 }}
                    transition={{ duration: 0.11 }}
                    className="inline-flex"
                  >
                    <Play className="h-4 w-4 translate-x-0.5 fill-current" />
                  </motion.span>
                )}
              </AnimatePresence>
            </button>

            <button
              type="button"
              onClick={nextTrack}
              disabled={!track}
              aria-label="Próxima faixa"
              className="btn-press rounded-md p-1.5 text-ink hover:bg-surface-hover"
            >
              <SkipForward className="h-4 w-4 fill-current" />
            </button>

            <button
              type="button"
              onClick={cycleRepeat}
              aria-label="Modo de repetição"
              className={`btn-press hidden rounded-md p-1.5 sm:inline-flex ${
                snapshot?.repeat !== "off"
                  ? "bg-accent-soft text-accent-strong"
                  : "text-ink-muted hover:bg-surface-hover hover:text-ink"
              }`}
            >
              {snapshot?.repeat === "one" ? (
                <Repeat1 className="h-4 w-4" />
              ) : (
                <Repeat className="h-4 w-4" />
              )}
            </button>
          </div>

          <div className="hidden w-full max-w-md items-center gap-2.5 md:flex">
            <span className="w-10 text-right text-[11px] tabular-nums text-ink-muted">
              {formatDuration(displayedPosMs)}
            </span>
            <ScrubSlider
              value={displayedPosMs}
              max={Math.max(durationMs, 1)}
              disabled={!track}
              ariaLabel="Posição da reprodução"
              onChange={(val) => setDragPosMs(val)}
              onCommit={(val) => {
                setDragPosMs(null);
                seekTo(val);
              }}
              className="flex-1"
            />
            <span className="w-10 text-[11px] tabular-nums text-ink-muted">
              {formatDuration(durationMs)}
            </span>
          </div>
        </div>

        {/* Right console controls */}
        <div className="hidden items-center justify-end gap-1 md:flex">
          <button
            type="button"
            onClick={toggleRadio}
            aria-label="Rádio infinita"
            title={snapshot?.radio_enabled ? "Rádio infinita ativa" : "Ativar rádio infinita"}
            className={`btn-press rounded-md p-2 ${
              snapshot?.radio_enabled
                ? "bg-accent-soft text-accent-strong"
                : "text-ink-muted hover:bg-surface-hover hover:text-ink"
            }`}
          >
            <Radio className="h-4 w-4" />
          </button>

          <SleepTimerButton />

          <button
            type="button"
            onClick={() => setPartyOpen(true)}
            aria-label="Modo Festa"
            title="Modo Festa (QR Code)"
            className={`btn-press rounded-md p-2 ${
              partyStatus?.active
                ? "bg-accent-soft text-accent-strong"
                : "text-ink-muted hover:bg-surface-hover hover:text-ink"
            }`}
          >
            <PartyPopper className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={() => setQueueOpen(!queueOpen)}
            aria-label="Abrir fila"
            title="Fila"
            className={`btn-press rounded-md p-2 ${
              queueOpen
                ? "bg-surface-active text-accent-strong"
                : "text-ink-muted hover:bg-surface-hover hover:text-ink"
            }`}
          >
            <ListMusic className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={() => setDevicePickerOpen(!devicePickerOpen)}
            aria-label="Dispositivos conectados"
            title="Dispositivos"
            className={`btn-press flex items-center gap-1.5 rounded-md border px-2.5 py-1.5 text-xs font-medium ${
              devicePickerOpen || isPlayingElsewhere
                ? "border-accent-border bg-accent-soft text-accent-strong"
                : "border-border-subtle bg-surface-elevated text-ink-muted hover:text-ink"
            }`}
          >
            <ActiveDeviceIcon kind={activeDevice?.kind} />
            <span className="max-w-28 truncate whitespace-nowrap">
              {activeDevice?.name ?? "Dispositivos"}
            </span>
          </button>

          <div
            className="ml-1 flex w-24 items-center gap-1.5"
            title={`Volume: ${Math.round(displayedVolume)}%`}
            onWheel={(e) => {
              e.preventDefault();
              const step = e.deltaY < 0 ? 5 : -5;
              const next = Math.max(0, Math.min(100, Math.round(displayedVolume + step)));
              setDragVolume(null);
              setVolume(next);
            }}
          >
            <button
              type="button"
              onClick={() => setVolume(volume > 0 ? 0 : lastNonZeroVolumeRef.current || 100)}
              aria-label={volume > 0 ? "Silenciar" : "Restaurar volume"}
              className="btn-press rounded-md p-1 text-ink-muted hover:text-ink"
            >
              {displayedVolume <= 0 ? (
                <VolumeX className="h-4 w-4" />
              ) : (
                <Volume2 className="h-4 w-4" />
              )}
            </button>
            <ScrubSlider
              value={displayedVolume}
              max={100}
              ariaLabel="Volume"
              onChange={(val) => {
                setDragVolume(val);
                setVolume(val, { localOnly: true });
              }}
              onCommit={(val) => {
                setDragVolume(null);
                setVolume(val);
              }}
              className="flex-1"
            />
          </div>
        </div>
      </div>
    </footer>
  );
}
