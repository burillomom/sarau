import { AnimatePresence, motion } from "motion/react";
import { ChevronDown, ChevronUp, Trash2, X } from "lucide-react";
import { formatDuration } from "../lib/format";
import { useStrings } from "../lib/i18n";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "./Artwork";

export function QueueDrawer() {
  const t = useStrings();
  const open = useSarauStore((s) => s.queueOpen);
  const setOpen = useSarauStore((s) => s.setQueueOpen);
  const snapshot = useSarauStore((s) => s.snapshot);
  const sendCommand = useSarauStore((s) => s.sendCommand);

  const queue = snapshot?.queue ?? [];
  const currentIdx = snapshot?.current_index ?? null;
  const currentTrack = currentIdx !== null ? queue[currentIdx] : undefined;

  return (
    <AnimatePresence>
      {open && (
        <>
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.18 }}
            className="fixed inset-0 z-30 bg-scrim"
            onClick={() => setOpen(false)}
            aria-hidden="true"
          />
          <motion.aside
            initial={{ x: "100%" }}
            animate={{ x: 0 }}
            exit={{ x: "100%" }}
            transition={{ duration: 0.26, ease: [0.22, 1, 0.36, 1] }}
            role="dialog"
            aria-label={t.queue}
            className="fixed top-0 right-0 bottom-[82px] z-40 flex w-full max-w-sm flex-col border-l border-border bg-surface"
          >
            <div className="flex items-center justify-between border-b border-border-subtle px-5 py-4">
              <div>
                <h2 className="text-base font-semibold text-ink">{t.queue}</h2>
                <p className="text-xs text-ink-muted tabular-nums">
                  {queue.length} {t.tracks.toLowerCase()}
                </p>
              </div>
              <div className="flex items-center gap-1">
                {queue.length > 0 && (
                  <button
                    type="button"
                    onClick={() => sendCommand({ action: "clear_queue" })}
                    aria-label={t.clearQueue}
                    title={t.clearQueue}
                    className="btn-press rounded-md p-1.5 text-ink-muted hover:bg-surface-hover hover:text-danger"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setOpen(false)}
                  aria-label="Fechar fila"
                  className="btn-press rounded-md p-1.5 text-ink-muted hover:bg-surface-hover hover:text-ink"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto px-3 py-3">
              {queue.length === 0 ? (
                <p className="px-3 py-10 text-center text-sm text-ink-muted">
                  A fila está vazia. Escolha um álbum ou música para começar.
                </p>
              ) : (
                <div className="flex flex-col gap-0.5">
                  {currentTrack && (
                    <div className="mb-3 px-2">
                      <div className="mb-1.5 text-xs font-medium text-ink-subtle">
                        Tocando agora
                      </div>
                      <div className="flex items-center gap-3 rounded-md border-l-2 border-accent bg-surface-active p-2.5">
                        <Artwork
                          coverId={currentTrack.cover_art_id}
                          alt={currentTrack.album}
                          size={120}
                          className="h-11 w-11 shrink-0 rounded-[4px]"
                        />
                        <div className="min-w-0 flex-1">
                          <div className="truncate text-sm font-medium text-accent-strong">
                            {currentTrack.title}
                          </div>
                          <div className="truncate text-xs text-ink-muted">
                            {currentTrack.artist}
                          </div>
                        </div>
                        <span className="text-xs tabular-nums text-ink-muted">
                          {formatDuration(currentTrack.duration_ms)}
                        </span>
                      </div>
                    </div>
                  )}

                  <div className="px-2 pb-1 text-xs font-medium text-ink-subtle">
                    Na fila
                  </div>
                  {queue.map((track, idx) => {
                    if (idx === currentIdx) return null;
                    return (
                      <div
                        key={`${track.id}-${idx}`}
                        className="row-hover group flex items-center gap-3 rounded-lg px-2 py-2 hover:bg-surface-hover"
                      >
                        <button
                          type="button"
                          onClick={() => sendCommand({ action: "jump_to_index", index: idx })}
                          className="flex min-w-0 flex-1 items-center gap-3 text-left"
                        >
                          <Artwork
                            coverId={track.cover_art_id}
                            alt={track.album}
                            size={120}
                            className="h-9 w-9 shrink-0 rounded-[4px]"
                          />
                          <div className="min-w-0 flex-1">
                            <div className="truncate text-sm font-medium text-ink">
                              {track.title}
                            </div>
                            <div className="truncate text-xs text-ink-muted">
                              {track.artist}
                            </div>
                          </div>
                        </button>
                        <span className="text-xs tabular-nums text-ink-subtle group-hover:hidden">
                          {formatDuration(track.duration_ms)}
                        </span>
                        <div className="hidden items-center gap-0.5 group-hover:flex focus-within:flex">
                          <button
                            type="button"
                            disabled={idx === 0}
                            onClick={() =>
                              sendCommand({ action: "move_queue_item", from: idx, to: idx - 1 })
                            }
                            aria-label={`Subir ${track.title} na fila`}
                            className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-ink"
                          >
                            <ChevronUp className="h-3.5 w-3.5" />
                          </button>
                          <button
                            type="button"
                            disabled={idx === queue.length - 1}
                            onClick={() =>
                              sendCommand({ action: "move_queue_item", from: idx, to: idx + 1 })
                            }
                            aria-label={`Descer ${track.title} na fila`}
                            className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-ink"
                          >
                            <ChevronDown className="h-3.5 w-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => sendCommand({ action: "remove_from_queue", index: idx })}
                            aria-label={`Remover ${track.title} da fila`}
                            className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-danger"
                          >
                            <X className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </motion.aside>
        </>
      )}
    </AnimatePresence>
  );
}
