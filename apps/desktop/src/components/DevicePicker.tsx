import { AnimatePresence, LayoutGroup, motion } from "motion/react";
import { Check, Cpu, Globe, Laptop, Smartphone, Speaker, Tv, X } from "lucide-react";
import type { DeviceKind } from "../types/protocol";
import { formatDeviceKind } from "../lib/format";
import { useStrings } from "../lib/i18n";
import { useSarauStore } from "../store/useSarauStore";

function DeviceIcon({ kind }: { kind: DeviceKind }) {
  switch (kind) {
    case "desktop":
      return <Laptop className="h-4 w-4" />;
    case "web":
      return <Globe className="h-4 w-4" />;
    case "android":
      return <Smartphone className="h-4 w-4" />;
    case "fire_tv":
      return <Tv className="h-4 w-4" />;
    case "alexa":
      return <Speaker className="h-4 w-4" />;
    case "daemon":
      return <Cpu className="h-4 w-4" />;
  }
}

export function DevicePicker() {
  const t = useStrings();
  const open = useSarauStore((s) => s.devicePickerOpen);
  const setOpen = useSarauStore((s) => s.setDevicePickerOpen);
  const snapshot = useSarauStore((s) => s.snapshot);
  const config = useSarauStore((s) => s.config);
  const handoffTo = useSarauStore((s) => s.handoffTo);

  const devices = snapshot?.devices ?? [];
  const activeId = snapshot?.active_device_id ?? null;

  return (
    <AnimatePresence>
      {open && (
        <>
          <div
            className="fixed inset-0 z-40"
            onClick={() => setOpen(false)}
            aria-hidden="true"
          />
          <motion.div
            initial={{ opacity: 0, scale: 0.95, y: 8, filter: "blur(4px)" }}
            animate={{ opacity: 1, scale: 1, y: 0, filter: "blur(0px)" }}
            exit={{ opacity: 0, scale: 0.97, y: 4, filter: "blur(3px)" }}
            transition={{ duration: 0.22, ease: [0.22, 1, 0.36, 1] }}
            role="dialog"
            aria-label={t.devicesTitle}
            className="fixed right-4 bottom-24 z-50 w-80 origin-bottom-right rounded-xl bg-surface-elevated p-4"
            style={{ boxShadow: "var(--shadow-popover)" }}
          >
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-ink">{t.devicesTitle}</h2>
                <p className="text-xs text-ink-muted">
                  {t.devicesSubtitle}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setOpen(false)}
                aria-label={t.close}
                className="btn-press rounded-md p-1 text-ink-muted hover:bg-surface-hover hover:text-ink"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {devices.length === 0 ? (
              <p className="rounded-lg bg-surface px-3 py-4 text-center text-xs text-ink-muted">
                Nenhum dispositivo conectado ao Hub no momento.
              </p>
            ) : (
              <LayoutGroup id="device-picker">
                <div className="flex flex-col gap-1">
                  {devices.map((dev) => {
                    const isActive = dev.id === activeId;
                    const isThis = dev.id === config.deviceId;
                    return (
                      <button
                        key={dev.id}
                        type="button"
                        disabled={!dev.capabilities.can_play_audio}
                        onClick={() => handoffTo(dev.id)}
                        className={`btn-press relative flex w-full items-center justify-between rounded-lg px-3 py-2.5 text-left ${
                          isActive ? "text-accent-strong" : "text-ink hover:bg-surface-hover"
                        }`}
                      >
                        {isActive && (
                          <motion.span
                            layoutId="device-active-pill"
                            transition={{ type: "spring", stiffness: 500, damping: 36 }}
                            className="pointer-events-none absolute inset-0 rounded-lg border border-accent-border/40 bg-accent-soft"
                          />
                        )}
                        <span className="relative z-10 flex min-w-0 items-center gap-3">
                          <span
                            className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-lg ${
                              isActive
                                ? "bg-accent text-accent-ink"
                                : "bg-surface text-ink-muted"
                            }`}
                          >
                            <DeviceIcon kind={dev.kind} />
                          </span>
                          <span className="flex min-w-0 flex-col">
                            <span className="truncate text-sm font-medium">
                              {dev.name}
                            </span>
                            <span className="truncate text-xs text-ink-muted">
                              {formatDeviceKind(dev.kind)}
                              {isThis ? " (este dispositivo)" : ""}
                            </span>
                          </span>
                        </span>

                        {isActive && (
                          <span className="relative z-10 flex items-center gap-1 text-xs font-medium text-accent">
                            <Check className="h-3.5 w-3.5" />
                          </span>
                        )}
                      </button>
                    );
                  })}
                </div>
              </LayoutGroup>
            )}
          </motion.div>
        </>
      )}
    </AnimatePresence>
  );
}
