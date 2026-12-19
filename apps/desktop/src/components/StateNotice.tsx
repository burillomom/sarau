import { AlertCircle, Disc3, Settings } from "lucide-react";
import { useSarauStore } from "../store/useSarauStore";

interface StateNoticeProps {
  kind: "loading" | "error" | "empty";
  title?: string;
  message: string;
  showConfigure?: boolean;
}

export function StateNotice({ kind, title, message, showConfigure = false }: StateNoticeProps) {
  const setSetupOpen = useSarauStore((s) => s.setSetupOpen);

  if (kind === "loading") {
    return (
      <div className="flex flex-col gap-3 py-10">
        <div className="h-6 w-44 rounded-md bg-surface-elevated" />
        <div className="album-grid mt-2">
          {Array.from({ length: 6 }).map((_, i) => (
            <div key={i} className="flex flex-col gap-2">
              <div className="aspect-square w-full rounded-lg bg-surface-elevated" />
              <div className="h-4 w-3/4 rounded bg-surface-elevated" />
              <div className="h-3 w-1/2 rounded bg-surface" />
            </div>
          ))}
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto flex max-w-md flex-col items-center justify-center rounded-xl border border-border-subtle bg-surface px-6 py-12 text-center">
      {kind === "error" ? (
        <AlertCircle className="mb-3 h-7 w-7 text-danger" />
      ) : (
        <Disc3 className="mb-3 h-7 w-7 text-ink-subtle" />
      )}
      {title && <h2 className="text-base font-semibold text-ink">{title}</h2>}
      <p className="mt-1.5 text-sm text-ink-muted">{message}</p>
      {showConfigure && (
        <button
          type="button"
          onClick={() => setSetupOpen(true)}
          className="btn-press mt-5 inline-flex items-center gap-2 rounded-lg bg-accent px-4 py-2 text-sm font-semibold text-accent-ink hover:bg-accent-strong"
        >
          <Settings className="h-4 w-4" />
          <span>Configurar Hub</span>
        </button>
      )}
    </div>
  );
}
