import { useCallback, useEffect, useRef, useState, type CSSProperties, type MouseEvent } from "react";
import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { ExternalLink, Music2, Pause, Play, SkipBack, SkipForward } from "lucide-react";
import {
  getInitialIslandState,
  sendIslandCommand,
  setIslandExpanded,
  tauriListen,
  type IslandStatePayload,
} from "../lib/tauriBridge";
import { applyTint, type AccentTint } from "../lib/config";
import { formatDuration } from "../lib/format";
import { extractCoverPalette, loadCoverImage } from "../lib/storyCard";

const DEFAULT_STATE: IslandStatePayload = {
  title: "Sarau",
  artist: "",
  album: "",
  coverUrl: null,
  deviceName: "",
  playing: false,
  hasTrack: false,
  positionMs: 0,
  durationMs: 0,
  tint: "brass",
};

const HOVER_OPEN_DELAY_MS = 70;
const HOVER_CLOSE_DELAY_MS = 200;

export function IslandApp() {
  const [state, setState] = useState<IslandStatePayload>(DEFAULT_STATE);
  const [expanded, setExpanded] = useState(false);
  const [accentColor, setAccentColor] = useState<string | null>(null);
  const openTimerRef = useRef<number | null>(null);
  const closeTimerRef = useRef<number | null>(null);
  const lastCoverRef = useRef<string | null>(null);

  const clearTimers = useCallback(() => {
    if (openTimerRef.current !== null) {
      window.clearTimeout(openTimerRef.current);
      openTimerRef.current = null;
    }
    if (closeTimerRef.current !== null) {
      window.clearTimeout(closeTimerRef.current);
      closeTimerRef.current = null;
    }
  }, []);

  const collapseNow = useCallback(() => {
    clearTimers();
    setExpanded((prev) => {
      if (prev) {
        setIslandExpanded(false);
      }
      return false;
    });
  }, [clearTimers]);

  const expandNow = useCallback(() => {
    clearTimers();
    setExpanded((prev) => {
      if (!prev) {
        setIslandExpanded(true);
      }
      return true;
    });
  }, [clearTimers]);

  useEffect(() => {
    void getInitialIslandState().then((initial) => {
      if (initial) {
        setState(initial);
        applyTint((initial.tint as AccentTint) || "brass");
      }
    });

    let unlistenState: (() => void) | null = null;
    let unlistenCollapse: (() => void) | null = null;

    void tauriListen<IslandStatePayload>("sarau://island-state", (payload) => {
      setState(payload);
      applyTint((payload.tint as AccentTint) || "brass");
    }).then((fn) => {
      unlistenState = fn;
    });

    void tauriListen("sarau://island-collapse", () => {
      collapseNow();
    }).then((fn) => {
      unlistenCollapse = fn;
    });

    const handleBlur = () => collapseNow();
    const handleMouseLeave = () => collapseNow();
    window.addEventListener("blur", handleBlur);
    document.addEventListener("mouseleave", handleMouseLeave);

    return () => {
      unlistenState?.();
      unlistenCollapse?.();
      window.removeEventListener("blur", handleBlur);
      document.removeEventListener("mouseleave", handleMouseLeave);
      clearTimers();
    };
  }, [clearTimers, collapseNow]);

  useEffect(() => {
    if (state.coverUrl === lastCoverRef.current) return;
    lastCoverRef.current = state.coverUrl;
    if (!state.coverUrl) {
      setAccentColor(null);
      return;
    }
    let cancelled = false;
    void loadCoverImage(state.coverUrl).then((img) => {
      if (cancelled) return;
      if (!img) {
        setAccentColor(null);
        return;
      }
      const { accent } = extractCoverPalette(img);
      setAccentColor(`rgb(${accent.r}, ${accent.g}, ${accent.b})`);
    });
    return () => {
      cancelled = true;
    };
  }, [state.coverUrl]);

  const handleEnter = () => {
    if (closeTimerRef.current !== null) {
      window.clearTimeout(closeTimerRef.current);
      closeTimerRef.current = null;
    }
    if (expanded || openTimerRef.current !== null) return;
    openTimerRef.current = window.setTimeout(() => {
      openTimerRef.current = null;
      setExpanded(true);
      setIslandExpanded(true);
    }, HOVER_OPEN_DELAY_MS);
  };

  const handleLeave = () => {
    if (openTimerRef.current !== null) {
      window.clearTimeout(openTimerRef.current);
      openTimerRef.current = null;
    }
    if (closeTimerRef.current !== null) {
      window.clearTimeout(closeTimerRef.current);
    }
    closeTimerRef.current = window.setTimeout(() => {
      closeTimerRef.current = null;
      setExpanded(false);
      setIslandExpanded(false);
    }, HOVER_CLOSE_DELAY_MS);
  };

  const handleSeek = (e: MouseEvent<HTMLDivElement>) => {
    if (state.durationMs <= 0) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const ratio = Math.min(1, Math.max(0, (e.clientX - rect.left) / rect.width));
    sendIslandCommand("seek", Math.round(ratio * state.durationMs));
  };

  const progress =
    state.durationMs > 0 ? Math.min(1, Math.max(0, state.positionMs / state.durationMs)) : 0;

  const styleVars = (
    accentColor ? { "--island-accent": accentColor } : {}
  ) as CSSProperties;

  return (
    <MotionConfig reducedMotion="user">
      <div
        className="flex h-screen w-screen items-start justify-center bg-transparent pt-[2px] select-none"
        style={styleVars}
      >
        <motion.div
          layout
          onPointerEnter={handleEnter}
          onPointerLeave={handleLeave}
          onClick={!expanded ? expandNow : undefined}
          transition={{ type: "spring", stiffness: 500, damping: 36 }}
          className={`relative overflow-hidden border bg-[#09090d]/95 text-ink backdrop-blur-xl ${
            expanded
              ? "w-[356px] rounded-[22px] p-3 shadow-[0_18px_44px_rgba(0,0,0,0.62)]"
              : "flex h-[30px] w-[136px] cursor-pointer items-center justify-between rounded-full px-[7px] shadow-[0_6px_18px_rgba(0,0,0,0.52)]"
          }`}
          style={{
            borderColor: state.playing
              ? "color-mix(in oklch, var(--island-accent, var(--color-accent)) 38%, rgba(255,255,255,0.10))"
              : "rgba(255,255,255,0.11)",
          }}
        >
          <AnimatePresence mode="wait" initial={false}>
            {!expanded ? (
              <motion.div
                key="pill"
                initial={{ opacity: 0, scale: 0.92 }}
                animate={{ opacity: 1, scale: 1 }}
                exit={{ opacity: 0, scale: 0.92 }}
                transition={{ duration: 0.14 }}
                className="flex w-full items-center justify-between"
              >
                <div className="relative flex h-5 w-5 shrink-0 items-center justify-center">
                  {state.playing && (
                    <span
                      className="pointer-events-none absolute -inset-[3px] rounded-full opacity-45 blur-[5px]"
                      style={{ backgroundColor: "var(--island-accent, var(--color-accent))" }}
                    />
                  )}
                  {state.coverUrl ? (
                    <img
                      src={state.coverUrl}
                      alt=""
                      className="relative h-5 w-5 rounded-[6px] object-cover ring-1 ring-white/15"
                      draggable={false}
                    />
                  ) : (
                    <span className="relative flex h-5 w-5 items-center justify-center rounded-[6px] bg-white/10 text-[var(--island-accent,var(--color-accent))]">
                      <Music2 className="h-3 w-3" />
                    </span>
                  )}
                </div>

                <span
                  className={`flex items-center gap-[3px] pr-1 ${
                    state.playing ? "" : "island-wave-paused"
                  }`}
                  aria-hidden="true"
                >
                  <span className="island-wave-bar" />
                  <span className="island-wave-bar" />
                  <span className="island-wave-bar" />
                  <span className="island-wave-bar" />
                  <span className="island-wave-bar" />
                </span>
              </motion.div>
            ) : (
              <motion.div
                key="expanded"
                initial={{ opacity: 0, y: 4 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
                className="flex flex-col gap-2.5"
              >
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={() => sendIslandCommand("focus_main")}
                    className="group relative h-[52px] w-[52px] shrink-0 overflow-hidden rounded-[12px] bg-surface-elevated ring-1 ring-white/12"
                    title="Abrir Sarau"
                  >
                    {state.coverUrl ? (
                      <img src={state.coverUrl} alt="" className="h-full w-full object-cover" />
                    ) : (
                      <div className="flex h-full w-full items-center justify-center text-ink-subtle">
                        <Music2 className="h-5 w-5" />
                      </div>
                    )}
                    <span className="absolute inset-0 flex items-center justify-center bg-black/45 opacity-0 transition-opacity group-hover:opacity-100">
                      <ExternalLink className="h-4 w-4 text-white" />
                    </span>
                  </button>

                  <button
                    type="button"
                    onClick={() => sendIslandCommand("focus_main")}
                    className="min-w-0 flex-1 text-left"
                  >
                    <div className="truncate text-[13px] font-semibold leading-tight text-ink">
                      {state.hasTrack ? state.title : "Nada tocando"}
                    </div>
                    <div className="truncate text-[11px] text-ink-muted">
                      {state.hasTrack ? state.artist : "Abra o Sarau para começar"}
                    </div>
                    {state.deviceName && (
                      <div
                        className="mt-1 inline-flex max-w-full items-center truncate rounded-full bg-white/8 px-2 py-[1px] text-[9px] font-semibold tracking-wider uppercase"
                        style={{ color: "var(--island-accent, var(--color-accent))" }}
                      >
                        <span className="truncate">{state.deviceName}</span>
                      </div>
                    )}
                  </button>

                  <div className="flex shrink-0 items-center gap-0.5">
                    <button
                      type="button"
                      onClick={() => sendIslandCommand("previous")}
                      aria-label="Anterior"
                      className="btn-press rounded-full p-1.5 text-ink-muted hover:bg-white/10 hover:text-ink"
                    >
                      <SkipBack className="h-3.5 w-3.5 fill-current" />
                    </button>
                    <button
                      type="button"
                      onClick={() => sendIslandCommand("toggle_play_pause")}
                      aria-label={state.playing ? "Pausar" : "Tocar"}
                      className="btn-press flex h-8 w-8 items-center justify-center rounded-full text-black transition-transform hover:brightness-110"
                      style={{ backgroundColor: "var(--island-accent, var(--color-accent))" }}
                    >
                      {state.playing ? (
                        <Pause className="h-3.5 w-3.5 fill-current" />
                      ) : (
                        <Play className="h-3.5 w-3.5 translate-x-[1px] fill-current" />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => sendIslandCommand("next")}
                      aria-label="Próxima"
                      className="btn-press rounded-full p-1.5 text-ink-muted hover:bg-white/10 hover:text-ink"
                    >
                      <SkipForward className="h-3.5 w-3.5 fill-current" />
                    </button>
                  </div>
                </div>

                {/* Clickable seek bar */}
                <div className="flex items-center gap-2">
                  <span className="w-8 text-right font-mono text-[10px] text-ink-subtle tabular-nums">
                    {formatDuration(state.positionMs)}
                  </span>
                  <div
                    role="slider"
                    aria-label="Progresso"
                    aria-valuemin={0}
                    aria-valuemax={Math.round(state.durationMs / 1000)}
                    aria-valuenow={Math.round(state.positionMs / 1000)}
                    onClick={handleSeek}
                    className="group relative flex h-4 flex-1 cursor-pointer items-center"
                  >
                    <div className="h-1 w-full overflow-hidden rounded-full bg-white/14 transition-all group-hover:h-[5px]">
                      <div
                        className="h-full origin-left rounded-full transition-transform duration-200"
                        style={{
                          transform: `scaleX(${progress})`,
                          backgroundColor: "var(--island-accent, var(--color-accent))",
                        }}
                      />
                    </div>
                  </div>
                  <span className="w-8 font-mono text-[10px] text-ink-subtle tabular-nums">
                    {formatDuration(state.durationMs)}
                  </span>
                </div>
              </motion.div>
            )}
          </AnimatePresence>
        </motion.div>
      </div>
    </MotionConfig>
  );
}
