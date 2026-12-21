import { useEffect, useState } from "react";
import { AnimatePresence, motion } from "motion/react";
import { Moon, X } from "lucide-react";
import { useSarauStore } from "../store/useSarauStore";

const PRESET_MINUTES = [15, 30, 45, 60];

export function formatRemaining(endsAtMs: number | null | undefined, nowMs: number): string {
  if (!endsAtMs) return "";
  const diffSec = Math.max(0, Math.ceil((endsAtMs - nowMs) / 1000));
  const m = Math.floor(diffSec / 60);
  const s = diffSec % 60;
  return `${m}:${String(s).padStart(2, "0")}`;
}

export function SleepTimerButton() {
  const snapshot = useSarauStore((s) => s.snapshot);
  const setSleepTimer = useSarauStore((s) => s.setSleepTimer);
  const [open, setOpen] = useState(false);
  const [nowMs, setNowMs] = useState(Date.now());

  const active = snapshot?.sleep_timer ?? null;

  useEffect(() => {
    if (!active || active.mode !== "after_ms") return;
    const id = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(id);
  }, [active]);

  const badge =
    active?.mode === "after_ms"
      ? formatRemaining(active.ends_at_ms, nowMs)
      : active?.mode === "end_of_album"
        ? "Álbum"
        : "";

  return (
    <div className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-label="Sleep Timer"
        title="Sleep Timer"
        className={`btn-press flex items-center gap-1 rounded-lg px-2 py-1.5 text-xs font-medium ${
          active
            ? "bg-accent-soft text-accent-strong"
            : "text-ink-muted hover:bg-surface-hover hover:text-ink"
        }`}
      >
        <Moon className="h-4 w-4" />
        {badge && <span className="font-mono text-[11px] tabular-nums">{badge}</span>}
      </button>

      <AnimatePresence>
        {open && (
          <>
            <div className="fixed inset-0 z-40" onClick={() => setOpen(false)} />
            <motion.div
              initial={{ opacity: 0, y: 6, scale: 0.96 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: 4, scale: 0.97 }}
              transition={{ duration: 0.16, ease: [0.22, 1, 0.36, 1] }}
              className="absolute right-0 bottom-10 z-50 w-48 rounded-xl border border-border bg-surface-elevated p-2"
              style={{ boxShadow: "var(--shadow-popover)" }}
            >
              <div className="flex items-center justify-between px-2 py-1 text-[11px] font-semibold tracking-wider text-ink-subtle uppercase">
                <span>Sleep Timer</span>
                {active && (
                  <button
                    type="button"
                    onClick={() => {
                      setSleepTimer(null);
                      setOpen(false);
                    }}
                    className="rounded p-0.5 text-ink-muted hover:text-ink"
                    aria-label="Desativar timer"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                )}
              </div>
              <div className="mt-1 flex flex-col gap-0.5">
                {PRESET_MINUTES.map((mins) => (
                  <button
                    key={mins}
                    type="button"
                    onClick={() => {
                      setSleepTimer({
                        mode: "after_ms",
                        ends_at_ms: Date.now() + mins * 60_000,
                      });
                      setOpen(false);
                    }}
                    className="btn-press rounded-lg px-2.5 py-1.5 text-left text-xs text-ink hover:bg-surface-hover"
                  >
                    {mins} minutos
                  </button>
                ))}
                <button
                  type="button"
                  onClick={() => {
                    setSleepTimer({ mode: "end_of_album" });
                    setOpen(false);
                  }}
                  className="btn-press rounded-lg px-2.5 py-1.5 text-left text-xs text-ink hover:bg-surface-hover"
                >
                  Fim do álbum atual
                </button>
                {active && (
                  <button
                    type="button"
                    onClick={() => {
                      setSleepTimer(null);
                      setOpen(false);
                    }}
                    className="btn-press mt-1 rounded-lg px-2.5 py-1.5 text-left text-xs font-medium text-danger hover:bg-danger-soft"
                  >
                    Desativar
                  </button>
                )}
              </div>
            </motion.div>
          </>
        )}
      </AnimatePresence>
    </div>
  );
}
