import { useCallback, useEffect, useRef, useState, type CSSProperties, type MouseEvent } from "react";
import { MotionConfig, motion } from "motion/react";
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
  position: "top-center",
};

const HOVER_OPEN_DELAY_MS = 45;
const HOVER_CLOSE_DELAY_MS = 180;

const SHELL_SPRING = {
  type: "spring" as const,
  stiffness: 420,
  damping: 32,
  mass: 0.82,
};

export function IslandApp() {
  const [state, setState] = useState<IslandStatePayload>(DEFAULT_STATE);
  const [position, setPosition] = useState<string>("top-center");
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
      if (prev) setIslandExpanded(false);
      return false;
    });
  }, [clearTimers]);

  const expandNow = useCallback(() => {
    clearTimers();
    setExpanded((prev) => {
      if (!prev) setIslandExpanded(true);
      return true;
    });
  }, [clearTimers]);

  useEffect(() => {
    void getInitialIslandState().then((initial) => {
      if (initial) {
        setState(initial);
        if (initial.position) setPosition(initial.position);
        applyTint((initial.tint as AccentTint) || "brass");
      }
    });

    let unlistenState: (() => void) | null = null;
    let unlistenCollapse: (() => void) | null = null;
    let unlistenPos: (() => void) | null = null;

    void tauriListen<IslandStatePayload>("sarau://island-state", (payload) => {
      setState(payload);
      if (payload.position) setPosition(payload.position);
      applyTint((payload.tint as AccentTint) || "brass");
    }).then((fn) => {
      unlistenState = fn;
    });

    void tauriListen("sarau://island-collapse", () => {
      collapseNow();
    }).then((fn) => {
      unlistenCollapse = fn;
    });

    void tauriListen<string>("sarau://island-position", (pos) => {
      if (pos) setPosition(pos);
    }).then((fn) => {
      unlistenPos = fn;
    });

    const handleBlur = () => collapseNow();
    const handleMouseLeave = () => collapseNow();
    window.addEventListener("blur", handleBlur);
    document.addEventListener("mouseleave", handleMouseLeave);

    return () => {
      unlistenState?.();
      unlistenCollapse?.();
      unlistenPos?.();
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

  const alignClass =
    position === "top-left"
      ? "justify-start pl-[36px]"
      : position === "top-right"
        ? "justify-end pr-[36px]"
        : "justify-center";

  const borderColor = state.playing
    ? "color-mix(in oklch, var(--island-accent, var(--color-accent)) 36%, rgba(255,255,255,0.10))"
    : "rgba(255,255,255,0.11)";

  const shellShadow = expanded
    ? "0 18px 36px -6px rgba(0,0,0,0.56), 0 4px 12px -2px rgba(0,0,0,0.38), inset 0 1px 0 rgba(255,255,255,0.09)"
    : "0 4px 14px rgba(0,0,0,0.42), 0 1px 3px rgba(0,0,0,0.50), inset 0 1px 0 rgba(255,255,255,0.09)";

  return (
    <MotionConfig reducedMotion="user">
      <div
        className={`flex h-screen w-screen items-start bg-transparent pt-[6px] select-none ${alignClass}`}
        style={styleVars}
      >
        <motion.div
          onPointerEnter={handleEnter}
          onPointerLeave={handleLeave}
          onClick={!expanded ? expandNow : undefined}
          initial={false}
          animate={{
            width: expanded ? 360 : 138,
            height: expanded ? 124 : 30,
            borderRadius: expanded ? 24 : 15,
            boxShadow: shellShadow,
          }}
          transition={SHELL_SPRING}
          className={`relative shrink-0 overflow-hidden border bg-[#09090d]/95 text-ink backdrop-blur-xl will-change-[width,height,border-radius] ${
            expanded ? "" : "cursor-pointer"
          }`}
          style={{ borderColor }}
        >
          {/* Collapsed Dynamic Island Pill Layer */}
          <motion.div
            initial={false}
            animate={{
              opacity: expanded ? 0 : 1,
              scale: expanded ? 0.92 : 1,
              filter: expanded ? "blur(4px)" : "blur(0px)",
            }}
            transition={{ duration: 0.16, ease: [0.22, 1, 0.36, 1] }}
            style={{ pointerEvents: expanded ? "none" : "auto" }}
            className="absolute inset-0 flex items-center justify-between px-[7px]"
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

          {/* Expanded Player Card Layer (simultaneous crossfade + blur dissolve) */}
          <motion.div
            initial={false}
            animate={{
              opacity: expanded ? 1 : 0,
              scale: expanded ? 1 : 0.94,
              filter: expanded ? "blur(0px)" : "blur(5px)",
            }}
            transition={{
              duration: 0.2,
              delay: expanded ? 0.04 : 0,
              ease: [0.22, 1, 0.36, 1],
            }}
            style={{ pointerEvents: expanded ? "auto" : "none" }}
            className={`absolute top-0 flex h-[124px] w-[360px] flex-col justify-between p-3 ${
              position === "top-left"
                ? "left-0"
                : position === "top-right"
                  ? "right-0"
                  : "left-1/2 -translate-x-1/2"
            }`}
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
                <div className="h-1 w-full overflow-hidden rounded-full bg-white/14 transition-transform duration-150 group-hover:scale-y-125">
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
        </motion.div>
      </div>
    </MotionConfig>
  );
}
