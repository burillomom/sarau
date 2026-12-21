import { useEffect, useRef, useState } from "react";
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

export function IslandApp() {
  const [state, setState] = useState<IslandStatePayload>(DEFAULT_STATE);
  const [expanded, setExpanded] = useState(false);
  const leaveTimerRef = useRef<number | null>(null);

  useEffect(() => {
    void getInitialIslandState().then((initial) => {
      if (initial) {
        setState(initial);
        applyTint((initial.tint as AccentTint) || "brass");
      }
    });

    let unlisten: (() => void) | null = null;
    void tauriListen<IslandStatePayload>("sarau://island-state", (payload) => {
      setState(payload);
      applyTint((payload.tint as AccentTint) || "brass");
    }).then((fn) => {
      unlisten = fn;
    });

    return () => {
      unlisten?.();
      if (leaveTimerRef.current !== null) window.clearTimeout(leaveTimerRef.current);
    };
  }, []);

  const handleEnter = () => {
    if (leaveTimerRef.current !== null) {
      window.clearTimeout(leaveTimerRef.current);
      leaveTimerRef.current = null;
    }
    if (!expanded) {
      setExpanded(true);
      setIslandExpanded(true);
    }
  };

  const handleLeave = () => {
    if (leaveTimerRef.current !== null) window.clearTimeout(leaveTimerRef.current);
    leaveTimerRef.current = window.setTimeout(() => {
      setExpanded(false);
      setIslandExpanded(false);
      leaveTimerRef.current = null;
    }, 220);
  };

  const progress =
    state.durationMs > 0 ? Math.min(1, Math.max(0, state.positionMs / state.durationMs)) : 0;

  return (
    <MotionConfig reducedMotion="user">
      <div
        className="flex h-screen w-screen items-start justify-center bg-transparent p-1 select-none"
        onPointerEnter={handleEnter}
        onPointerLeave={handleLeave}
      >
        <motion.div
          layout
          transition={{ type: "spring", stiffness: 460, damping: 34 }}
          className={`relative overflow-hidden border border-white/12 bg-[#0d0d12]/92 text-ink shadow-[0_14px_38px_rgba(0,0,0,0.55)] backdrop-blur-xl ${
            expanded ? "w-full rounded-2xl p-3" : "flex h-[36px] w-full items-center gap-2.5 rounded-full px-2.5"
          }`}
          style={{
            borderColor: state.playing ? "color-mix(in oklch, var(--color-accent) 45%, transparent)" : undefined,
          }}
        >
          <AnimatePresence mode="wait" initial={false}>
            {!expanded ? (
              <motion.div
                key="pill"
                initial={{ opacity: 0, scale: 0.96 }}
                animate={{ opacity: 1, scale: 1 }}
                exit={{ opacity: 0, scale: 0.96 }}
                transition={{ duration: 0.14 }}
                className="flex w-full items-center gap-2.5"
                data-tauri-drag-region
              >
                {state.coverUrl ? (
                  <img
                    src={state.coverUrl}
                    alt=""
                    className="h-6 w-6 shrink-0 rounded-full object-cover"
                    draggable={false}
                  />
                ) : (
                  <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-accent-soft text-accent">
                    <Music2 className="h-3 w-3" />
                  </span>
                )}
                <span className="min-w-0 flex-1 truncate text-xs font-medium text-ink">
                  {state.hasTrack ? state.title : "Sarau"}
                </span>
                <span
                  className={`flex items-end gap-[2px] ${state.playing ? "" : "eq-paused opacity-55"}`}
                  aria-hidden="true"
                >
                  <span className="eq-bar !h-3 !w-[2px]" />
                  <span className="eq-bar !h-3 !w-[2px]" />
                  <span className="eq-bar !h-3 !w-[2px]" />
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
                    className="group relative h-14 w-14 shrink-0 overflow-hidden rounded-xl bg-surface-elevated"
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
                    <div className="truncate text-sm font-semibold text-ink">
                      {state.hasTrack ? state.title : "Nada tocando"}
                    </div>
                    <div className="truncate text-xs text-ink-muted">
                      {state.hasTrack ? state.artist : "Abra o Sarau para começar"}
                    </div>
                    {state.deviceName && (
                      <div className="mt-0.5 truncate text-[10px] font-medium tracking-wide text-accent uppercase">
                        {state.deviceName}
                      </div>
                    )}
                  </button>

                  <div className="flex shrink-0 items-center gap-1">
                    <button
                      type="button"
                      onClick={() => sendIslandCommand("previous")}
                      aria-label="Anterior"
                      className="btn-press rounded-full p-1.5 text-ink-muted hover:bg-white/10 hover:text-ink"
                    >
                      <SkipBack className="h-4 w-4 fill-current" />
                    </button>
                    <button
                      type="button"
                      onClick={() => sendIslandCommand("toggle_play_pause")}
                      aria-label={state.playing ? "Pausar" : "Tocar"}
                      className="btn-press flex h-9 w-9 items-center justify-center rounded-full bg-accent text-accent-ink hover:bg-accent-strong"
                    >
                      {state.playing ? (
                        <Pause className="h-4 w-4 fill-current" />
                      ) : (
                        <Play className="h-4 w-4 translate-x-0.5 fill-current" />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => sendIslandCommand("next")}
                      aria-label="Próxima"
                      className="btn-press rounded-full p-1.5 text-ink-muted hover:bg-white/10 hover:text-ink"
                    >
                      <SkipForward className="h-4 w-4 fill-current" />
                    </button>
                  </div>
                </div>

                {/* Progress bar */}
                <div className="flex items-center gap-2">
                  <span className="w-8 text-right font-mono text-[10px] text-ink-subtle tabular-nums">
                    {formatDuration(state.positionMs)}
                  </span>
                  <div className="h-1 flex-1 overflow-hidden rounded-full bg-white/12">
                    <div
                      className="h-full origin-left rounded-full bg-accent transition-transform duration-200"
                      style={{ transform: `scaleX(${progress})` }}
                    />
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
