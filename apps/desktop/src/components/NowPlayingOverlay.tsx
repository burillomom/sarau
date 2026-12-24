import { useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, LayoutGroup, motion } from "motion/react";
import {
  ChevronDown,
  Disc3,
  FileText,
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
  Waves,
} from "lucide-react";
import type { Lyrics } from "../types/protocol";
import { getLyrics } from "../lib/api";
import { formatAudioSpec, formatDuration } from "../lib/format";
import { useStrings } from "../lib/i18n";
import { useLiveClock } from "../lib/moment";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "./Artwork";
import { AudioVisualizerCanvas, type VisualizerStyle } from "./AudioVisualizerCanvas";
import { ScrubSlider } from "./ScrubSlider";
import { SleepTimerButton } from "./SleepTimerPopover";

export function NowPlayingOverlay() {
  const t = useStrings();
  const open = useSarauStore((s) => s.nowPlayingOpen);
  const setOpen = useSarauStore((s) => s.setNowPlayingOpen);
  const config = useSarauStore((s) => s.config);
  const snapshot = useSarauStore((s) => s.snapshot);
  const weather = useSarauStore((s) => s.weather);
  const positionMs = useSarauStore((s) => s.positionMs);
  const togglePlayPause = useSarauStore((s) => s.togglePlayPause);
  const nextTrack = useSarauStore((s) => s.nextTrack);
  const previousTrack = useSarauStore((s) => s.previousTrack);
  const seekTo = useSarauStore((s) => s.seekTo);
  const cycleRepeat = useSarauStore((s) => s.cycleRepeat);
  const toggleShuffle = useSarauStore((s) => s.toggleShuffle);
  const toggleRadio = useSarauStore((s) => s.toggleRadio);
  const setPartyOpen = useSarauStore((s) => s.setPartyOpen);
  const partyStatus = useSarauStore((s) => s.partyStatus);
  const setDevicePickerOpen = useSarauStore((s) => s.setDevicePickerOpen);
  const navigate = useSarauStore((s) => s.navigate);

  const [tab, setTab] = useState<"cover" | "visualizer" | "lyrics">("cover");
  const [visStyle, setVisStyle] = useState<VisualizerStyle>("aurora");
  const clock = useLiveClock();
  const [lyrics, setLyrics] = useState<Lyrics | null>(null);
  const [lyricsLoading, setLyricsLoading] = useState(false);
  const [lyricsTrackId, setLyricsTrackId] = useState<string | null>(null);
  const [dragPosMs, setDragPosMs] = useState<number | null>(null);
  const activeLineRef = useRef<HTMLButtonElement | null>(null);

  const track =
    snapshot && snapshot.current_index !== null
      ? snapshot.queue[snapshot.current_index]
      : undefined;
  const isPlaying = snapshot?.status === "playing";
  const durationMs = track?.duration_ms ?? 0;
  const activeDevice = snapshot?.devices.find((d) => d.id === snapshot.active_device_id);
  const audioSpec = track ? formatAudioSpec(track.suffix, track.bit_rate) : "";
  const displayedPosMs = dragPosMs !== null ? dragPosMs : positionMs;

  useEffect(() => {
    if (!open || tab !== "lyrics" || !track) return;
    if (lyricsTrackId === track.id) return;

    let cancelled = false;
    setLyricsLoading(true);
    setLyrics(null);
    getLyrics(config, track.id, track.artist, track.title)
      .then((data) => {
        if (!cancelled) {
          setLyrics(data);
          setLyricsTrackId(track.id);
          setLyricsLoading(false);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setLyrics({ synced: false, lines: [], source: null });
          setLyricsTrackId(track.id);
          setLyricsLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [config, lyricsTrackId, open, tab, track]);

  const activeLineIndex = useMemo(() => {
    if (!lyrics || !lyrics.synced) return -1;
    let found = -1;
    for (let i = 0; i < lyrics.lines.length; i += 1) {
      const start = lyrics.lines[i].start_ms;
      if (start !== null && start <= positionMs) {
        found = i;
      }
    }
    return found;
  }, [lyrics, positionMs]);

  useEffect(() => {
    if (tab !== "lyrics" || activeLineIndex < 0) return;
    activeLineRef.current?.scrollIntoView({ behavior: "smooth", block: "center" });
  }, [activeLineIndex, tab]);

  return (
    <AnimatePresence>
      {open && track && (
        <motion.div
          initial={{ opacity: 0, y: 18, scale: 0.99 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: 10, scale: 0.99 }}
          transition={{ type: "spring", duration: 0.36, bounce: 0 }}
          className="ambient-overlay fixed inset-0 z-50 flex flex-col justify-between px-6 py-6 md:px-12 md:py-8"
        >
          {tab === "visualizer" && (
            <div className="pointer-events-none absolute inset-0 overflow-hidden">
              <AudioVisualizerCanvas style={visStyle} isPlaying={isPlaying} />
            </div>
          )}

          {/* Top console bar */}
          <div className="relative z-10 mx-auto flex w-full max-w-6xl items-center justify-between gap-3">
            <button
              type="button"
              onClick={() => setOpen(false)}
              aria-label="Minimizar player"
              className="btn-press flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-sm text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <ChevronDown className="h-4 w-4" />
              <span className="hidden whitespace-nowrap sm:inline">{t.back}</span>
            </button>

            <LayoutGroup id="np-tabs">
              <div
                className="flex items-center gap-1 rounded-lg border border-border-subtle bg-surface p-1"
                role="tablist"
                aria-label="Visualização da sala de escuta"
              >
                {(
                  [
                    ["cover", t.cover, Disc3],
                    ["visualizer", t.visualizer, Waves],
                    ["lyrics", t.lyrics, FileText],
                  ] as const
                ).map(([id, label, Icon]) => {
                  const active = tab === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      role="tab"
                      aria-selected={active}
                      onClick={() => setTab(id)}
                      className={`btn-press relative flex items-center gap-1.5 rounded-[5px] px-3 py-1 text-xs font-medium ${
                        active ? "text-accent-ink" : "text-ink-muted hover:text-ink"
                      }`}
                    >
                      {active && (
                        <motion.span
                          layoutId="np-tab-pill"
                          transition={{ type: "spring", stiffness: 520, damping: 36 }}
                          className="pointer-events-none absolute inset-0 rounded-[5px] bg-accent"
                        />
                      )}
                      <span className="relative z-10 flex items-center gap-1.5 whitespace-nowrap">
                        <Icon className="h-3.5 w-3.5" />
                        <span>{label}</span>
                      </span>
                    </button>
                  );
                })}
              </div>
            </LayoutGroup>

            <div className="flex items-center gap-2">
              {tab === "visualizer" && (
                <div className="hidden items-center gap-2.5 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs tabular-nums text-ink-muted md:flex">
                  <span className="font-semibold text-ink">{clock.timeText}</span>
                  {weather?.current && (
                    <>
                      <span className="sarau-datum-sep" aria-hidden="true" />
                      <span className="text-ink">
                        {Math.round(weather.current.temperature_c)}°
                      </span>
                      {weather.location?.name && (
                        <span className="text-ink-muted">{weather.location.name}</span>
                      )}
                    </>
                  )}
                </div>
              )}
              <button
                type="button"
                onClick={() => setDevicePickerOpen(true)}
                className="btn-press flex items-center gap-2 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-sm text-ink hover:bg-surface-hover"
              >
                <MonitorSpeaker className="h-4 w-4 text-accent" />
                <span className="hidden max-w-36 truncate whitespace-nowrap sm:inline">
                  {activeDevice?.name ?? t.connectedDevices}
                </span>
              </button>
            </div>
          </div>

          <AnimatePresence mode="wait" initial={false}>
            {tab === "visualizer" ? (
              <motion.div
                key="stage-visualizer"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
                className="relative z-10 mx-auto flex w-full max-w-4xl flex-1 flex-col items-center justify-center gap-6 py-4"
              >
                <motion.div
                  animate={{ scale: isPlaying ? 1 : 0.94 }}
                  transition={{ type: "spring", stiffness: 300, damping: 26 }}
                  className={`aspect-square w-full max-w-xs overflow-hidden bg-surface-elevated transition-[border-radius] duration-500 ${
                    visStyle === "vinyl" ? "rounded-full" : "rounded-lg"
                  }`}
                  style={{ boxShadow: "var(--shadow-cover)" }}
                >
                  <motion.div
                    key={track.id}
                    initial={{ opacity: 0, scale: 0.96 }}
                    animate={{ opacity: 1, scale: 1 }}
                    transition={{ duration: 0.24, ease: [0.22, 1, 0.36, 1] }}
                    className="h-full w-full"
                  >
                    <Artwork
                      coverId={track.cover_art_id}
                      alt={track.album}
                      size={800}
                      priority
                      className="h-full w-full"
                    />
                  </motion.div>
                </motion.div>

                <div className="flex max-w-lg flex-col items-center text-center">
                  <h1 className="text-2xl font-bold tracking-tight text-ink md:text-3xl">
                    {track.title}
                  </h1>
                  <div className="mt-1.5 flex flex-wrap items-center justify-center gap-2 text-sm text-ink-muted">
                    <span className="font-medium text-ink">{track.artist}</span>
                    {track.album && (
                      <>
                        <span className="sarau-datum-sep" aria-hidden="true" />
                        <span>{track.album}</span>
                      </>
                    )}
                  </div>
                  {audioSpec && (
                    <span className="mt-2.5 inline-flex items-center gap-1.5 rounded-[4px] border border-border-subtle bg-surface px-2 py-0.5 text-xs tabular-nums text-ink-muted">
                      <span className="sarau-square-dot" aria-hidden="true" />
                      <span>{audioSpec}</span>
                    </span>
                  )}
                </div>

                <LayoutGroup id="np-vis">
                  <div className="flex items-center gap-1 rounded-lg border border-border-subtle bg-surface p-1">
                    {(
                      [
                        ["aurora", t.visAurora],
                        ["bars", t.visBars],
                        ["vinyl", t.visVinyl],
                      ] as Array<[VisualizerStyle, string]>
                    ).map(([id, label]) => {
                      const active = visStyle === id;
                      return (
                        <button
                          key={id}
                          type="button"
                          onClick={() => setVisStyle(id)}
                          className={`btn-press relative rounded-[5px] px-3 py-1 text-xs font-medium ${
                            active ? "text-accent-ink" : "text-ink-muted hover:text-ink"
                          }`}
                        >
                          {active && (
                            <motion.span
                              layoutId="np-vis-pill"
                              transition={{ type: "spring", stiffness: 520, damping: 36 }}
                              className="pointer-events-none absolute inset-0 rounded-[5px] bg-accent"
                            />
                          )}
                          <span className="relative z-10 whitespace-nowrap">{label}</span>
                        </button>
                      );
                    })}
                  </div>
                </LayoutGroup>
              </motion.div>
            ) : tab === "cover" ? (
              <motion.div
                key="stage-cover"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
                className="mx-auto grid w-full max-w-5xl flex-1 grid-cols-1 items-center gap-8 py-6 md:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]"
              >
                <div className="flex justify-center md:justify-end">
                  <motion.div
                    animate={{ scale: isPlaying ? 1 : 0.95 }}
                    transition={{ type: "spring", stiffness: 300, damping: 26 }}
                    className="aspect-square w-full max-w-[360px] overflow-hidden rounded-lg bg-surface-elevated"
                    style={{ boxShadow: "var(--shadow-cover)" }}
                  >
                    <motion.div
                      key={track.id}
                      initial={{ opacity: 0, scale: 0.97 }}
                      animate={{ opacity: 1, scale: 1 }}
                      transition={{ duration: 0.24, ease: [0.22, 1, 0.36, 1] }}
                      className="h-full w-full"
                    >
                      <Artwork
                        coverId={track.cover_art_id}
                        alt={track.album}
                        size={800}
                        priority
                        className="h-full w-full"
                      />
                    </motion.div>
                  </motion.div>
                </div>

                <div className="flex min-w-0 flex-col items-start gap-2.5 text-left">
                  <div className="flex items-center gap-2 text-xs text-ink-subtle">
                    <span className="sarau-square-dot" aria-hidden="true" />
                    <span>Na vitrola</span>
                  </div>
                  <h1 className="text-3xl font-bold tracking-tight text-ink md:text-4xl">
                    {track.title}
                  </h1>
                  <div className="flex flex-col items-start gap-1">
                    <button
                      type="button"
                      disabled={!track.artist_id}
                      onClick={() => {
                        if (track.artist_id) {
                          setOpen(false);
                          navigate({ name: "artist", id: track.artist_id });
                        }
                      }}
                      className="max-w-full truncate text-lg font-medium text-ink-muted enabled:hover:text-ink enabled:hover:underline disabled:cursor-default"
                    >
                      {track.artist}
                    </button>
                    <button
                      type="button"
                      disabled={!track.album_id}
                      onClick={() => {
                        if (track.album_id) {
                          setOpen(false);
                          navigate({ name: "album", id: track.album_id });
                        }
                      }}
                      className="max-w-full truncate text-sm text-ink-subtle enabled:hover:text-ink enabled:hover:underline disabled:cursor-default"
                    >
                      {track.album}
                    </button>
                  </div>
                  {audioSpec && (
                    <div className="mt-2 inline-flex items-center gap-2 rounded-[4px] border border-border bg-surface px-2.5 py-1 text-xs tabular-nums text-ink-muted">
                      <span className="sarau-square-dot" aria-hidden="true" />
                      <span>{audioSpec}</span>
                    </div>
                  )}
                </div>
              </motion.div>
            ) : (
              <motion.div
                key="stage-lyrics"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
                className="mx-auto grid min-h-0 w-full max-w-6xl flex-1 grid-cols-1 items-center gap-8 py-6 lg:grid-cols-[minmax(0,0.85fr)_minmax(0,1.15fr)]"
              >
                <div className="hidden flex-col items-start gap-5 lg:flex">
                  <motion.div
                    animate={{ scale: isPlaying ? 1 : 0.95 }}
                    transition={{ type: "spring", stiffness: 300, damping: 26 }}
                    className="aspect-square w-full max-w-xs overflow-hidden rounded-lg bg-surface-elevated"
                    style={{ boxShadow: "var(--shadow-cover)" }}
                  >
                    <Artwork
                      coverId={track.cover_art_id}
                      alt={track.album}
                      size={600}
                      priority
                      className="h-full w-full"
                    />
                  </motion.div>
                  <div className="flex max-w-xs flex-col items-start text-left">
                    <h1 className="text-xl font-bold tracking-tight text-ink">{track.title}</h1>
                    <button
                      type="button"
                      disabled={!track.artist_id}
                      onClick={() => {
                        if (track.artist_id) {
                          setOpen(false);
                          navigate({ name: "artist", id: track.artist_id });
                        }
                      }}
                      className="mt-1 max-w-full truncate text-sm text-ink-muted enabled:hover:text-ink enabled:hover:underline disabled:cursor-default"
                    >
                      {track.artist}
                    </button>
                    <button
                      type="button"
                      disabled={!track.album_id}
                      onClick={() => {
                        if (track.album_id) {
                          setOpen(false);
                          navigate({ name: "album", id: track.album_id });
                        }
                      }}
                      className="mt-0.5 max-w-full truncate text-xs text-ink-subtle enabled:hover:text-ink enabled:hover:underline disabled:cursor-default"
                    >
                      {track.album}
                    </button>
                    {audioSpec && (
                      <span className="mt-2 rounded-[4px] border border-border-subtle bg-surface px-2 py-0.5 text-[11px] tabular-nums text-ink-subtle">
                        {audioSpec}
                      </span>
                    )}
                  </div>
                </div>

                <div className="flex h-full min-h-0 w-full flex-col items-center overflow-hidden">
                  <div className="mb-2 flex shrink-0 flex-col items-center text-center lg:hidden">
                    <h1 className="text-xl font-bold tracking-tight text-ink">{track.title}</h1>
                    <button
                      type="button"
                      disabled={!track.artist_id}
                      onClick={() => {
                        if (track.artist_id) {
                          setOpen(false);
                          navigate({ name: "artist", id: track.artist_id });
                        }
                      }}
                      className="mt-0.5 max-w-full truncate text-sm text-ink-muted enabled:hover:text-ink enabled:hover:underline disabled:cursor-default"
                    >
                      {track.artist}
                    </button>
                  </div>

                  <div className="flex w-full flex-1 flex-col items-center overflow-y-auto px-4 py-6 text-center lg:items-start lg:text-left">
                    {lyricsLoading ? (
                      <p className="my-auto text-sm text-ink-muted">Carregando letra…</p>
                    ) : !lyrics || lyrics.lines.length === 0 ? (
                      <p className="my-auto max-w-sm text-sm text-ink-muted">
                        Nenhuma letra encontrada no Navidrome para esta faixa.
                      </p>
                    ) : (
                      <div className="flex w-full max-w-2xl flex-col gap-3 pb-20">
                        {lyrics.lines.map((line, idx) => {
                          const isActive = lyrics.synced && idx === activeLineIndex;
                          const isPast =
                            lyrics.synced && activeLineIndex >= 0 && idx < activeLineIndex;
                          const text = line.text.trim() || " ";

                          if (lyrics.synced && line.start_ms !== null) {
                            const targetMs = line.start_ms;
                            return (
                              <button
                                key={`${idx}-${targetMs}`}
                                ref={
                                  isActive
                                    ? (el) => {
                                        activeLineRef.current = el;
                                      }
                                    : undefined
                                }
                                type="button"
                                onClick={() => seekTo(targetMs)}
                                className={`rounded-md px-2 py-1 text-center text-xl leading-relaxed font-medium transition-opacity duration-200 md:text-2xl lg:text-left ${
                                  isActive
                                    ? "text-accent-strong opacity-100"
                                    : isPast
                                      ? "text-ink-muted opacity-45 hover:opacity-90"
                                      : "text-ink opacity-70 hover:opacity-100"
                                }`}
                              >
                                {text}
                              </button>
                            );
                          }

                          return (
                            <p
                              key={idx}
                              className="text-lg leading-relaxed text-ink-muted md:text-xl"
                            >
                              {text}
                            </p>
                          );
                        })}
                        {lyrics.source && (
                          <p className="mt-6 text-xs text-ink-subtle">{lyrics.source}</p>
                        )}
                      </div>
                    )}
                  </div>
                </div>
              </motion.div>
            )}
          </AnimatePresence>

          {/* Bottom transport console */}
          <div className="relative z-10 mx-auto flex w-full max-w-2xl shrink-0 flex-col gap-5 pb-2">
            <div className="flex flex-col gap-1">
              <ScrubSlider
                value={displayedPosMs}
                max={Math.max(durationMs, 1)}
                ariaLabel="Posição da reprodução"
                onChange={(val) => setDragPosMs(val)}
                onCommit={(val) => {
                  setDragPosMs(null);
                  seekTo(val);
                }}
              />
              <div className="flex items-center justify-between text-xs tabular-nums text-ink-muted">
                <span>{formatDuration(displayedPosMs)}</span>
                <span>{formatDuration(durationMs)}</span>
              </div>
            </div>

            <div className="flex items-center justify-center gap-5">
              <button
                type="button"
                onClick={toggleShuffle}
                aria-label="Ordem aleatória"
                className={`btn-press rounded-md p-2 ${
                  snapshot?.shuffle
                    ? "bg-accent-soft text-accent-strong"
                    : "text-ink-muted hover:bg-surface-hover hover:text-ink"
                }`}
              >
                <Shuffle className="h-5 w-5" />
              </button>

              <button
                type="button"
                onClick={previousTrack}
                aria-label="Faixa anterior"
                className="btn-press rounded-md p-2 text-ink hover:bg-surface-hover"
              >
                <SkipBack className="h-6 w-6 fill-current" />
              </button>

              <button
                type="button"
                onClick={togglePlayPause}
                aria-label={isPlaying ? "Pausar" : "Tocar"}
                className="btn-press flex h-13 w-16 items-center justify-center rounded-lg bg-accent text-accent-ink hover:bg-accent-strong"
              >
                <AnimatePresence mode="wait" initial={false}>
                  {isPlaying ? (
                    <motion.span
                      key="hero-pause"
                      initial={{ opacity: 0, scale: 0.9 }}
                      animate={{ opacity: 1, scale: 1 }}
                      exit={{ opacity: 0, scale: 0.9 }}
                      transition={{ duration: 0.11 }}
                      className="inline-flex"
                    >
                      <Pause className="h-6 w-6 fill-current" />
                    </motion.span>
                  ) : (
                    <motion.span
                      key="hero-play"
                      initial={{ opacity: 0, scale: 0.9 }}
                      animate={{ opacity: 1, scale: 1 }}
                      exit={{ opacity: 0, scale: 0.9 }}
                      transition={{ duration: 0.11 }}
                      className="inline-flex"
                    >
                      <Play className="h-6 w-6 translate-x-0.5 fill-current" />
                    </motion.span>
                  )}
                </AnimatePresence>
              </button>

              <button
                type="button"
                onClick={nextTrack}
                aria-label="Próxima faixa"
                className="btn-press rounded-md p-2 text-ink hover:bg-surface-hover"
              >
                <SkipForward className="h-6 w-6 fill-current" />
              </button>

              <button
                type="button"
                onClick={cycleRepeat}
                aria-label="Modo de repetição"
                className={`btn-press rounded-md p-2 ${
                  snapshot?.repeat !== "off"
                    ? "bg-accent-soft text-accent-strong"
                    : "text-ink-muted hover:bg-surface-hover hover:text-ink"
                }`}
              >
                {snapshot?.repeat === "one" ? (
                  <Repeat1 className="h-5 w-5" />
                ) : (
                  <Repeat className="h-5 w-5" />
                )}
              </button>
            </div>

            <div className="flex items-center justify-center gap-2.5">
              <button
                type="button"
                onClick={toggleRadio}
                aria-label="Rádio infinita"
                className={`btn-press flex items-center gap-1.5 rounded-md border px-3 py-1.5 text-xs font-medium ${
                  snapshot?.radio_enabled
                    ? "border-accent-border bg-accent-soft text-accent-strong"
                    : "border-border-subtle bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
                }`}
              >
                <Radio className="h-3.5 w-3.5" />
                <span className="whitespace-nowrap">Rádio infinita</span>
              </button>
              <SleepTimerButton />
              <button
                type="button"
                onClick={() => setPartyOpen(true)}
                aria-label="Modo Festa"
                className={`btn-press flex items-center gap-1.5 rounded-md border px-3 py-1.5 text-xs font-medium ${
                  partyStatus?.active
                    ? "border-accent-border bg-accent-soft text-accent-strong"
                    : "border-border-subtle bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
                }`}
              >
                <PartyPopper className="h-3.5 w-3.5" />
                <span className="whitespace-nowrap">Festa</span>
              </button>
            </div>
          </div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
