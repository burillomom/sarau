import { useEffect } from "react";
import {
  CheckCircle2,
  Disc3,
  Download,
  ExternalLink,
  Loader2,
  RotateCcw,
  SkipForward,
  Trash2,
  X,
} from "lucide-react";
import {
  cancelDownload,
  clearFinishedDownloads,
  nextDownloadSource,
  retryDownload,
} from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import type { DownloadJob, DownloadJobStatus } from "../types/protocol";

function isActiveStatus(status: DownloadJobStatus): boolean {
  return status === "searching" || status === "downloading" || status === "processing";
}

function statusBadge(job: DownloadJob): { label: string; className: string } {
  switch (job.status) {
    case "searching":
      return {
        label: "Buscando",
        className: "border-accent/40 bg-accent-soft text-accent-strong",
      };
    case "downloading":
      return {
        label: job.quality_label ?? "Baixando",
        className: "border-accent/40 bg-accent-soft text-accent-strong",
      };
    case "processing":
      return {
        label: "Tags & Scan",
        className: "border-accent-border bg-accent-soft text-accent-strong",
      };
    case "completed":
      return {
        label: "Pronto",
        className: "border-ok/40 bg-ok/15 text-ok",
      };
    case "failed":
      return {
        label: "Falhou",
        className: "border-danger/40 bg-danger-soft text-danger",
      };
    case "cancelled":
      return {
        label: "Cancelado",
        className: "border-border bg-surface-elevated text-ink-subtle",
      };
  }
}

export function DownloadsView() {
  const config = useSarauStore((s) => s.config);
  const slskdEnabled = useSarauStore((s) => s.slskdEnabled);
  const jobs = useSarauStore((s) => s.downloadJobs);
  const refreshDownloads = useSarauStore((s) => s.refreshDownloads);
  const navigate = useSarauStore((s) => s.navigate);

  useEffect(() => {
    void refreshDownloads();
    const id = window.setInterval(() => {
      void refreshDownloads();
    }, 3000);
    return () => window.clearInterval(id);
  }, [refreshDownloads]);

  const hasFinished = jobs.some((j) => !isActiveStatus(j.status));
  const activeCount = jobs.filter((j) => isActiveStatus(j.status)).length;

  const handleAction = async (fn: () => Promise<unknown>) => {
    try {
      await fn();
    } finally {
      void refreshDownloads();
    }
  };

  return (
    <div className="flex flex-col gap-6 pb-8">
      <header className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2.5 text-2xl font-semibold tracking-tight text-ink">
            <Download className="h-6 w-6 text-accent" />
            <span>Downloads</span>
          </h1>
          <p className="mt-0.5 text-sm text-ink-muted">
            Auto-download via slskd (FLAC 16/44 primeiro, MP3 320 como fallback) + organização
            automática na biblioteca / Navidrome.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          {activeCount > 0 && (
            <span className="inline-flex items-center gap-1.5 rounded-[4px] border border-accent-border bg-accent-soft px-3 py-1 text-xs tabular-nums text-accent-strong">
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
              <span>{activeCount} ativo{activeCount > 1 ? "s" : ""}</span>
            </span>
          )}
          {hasFinished && (
            <button
              type="button"
              onClick={() => handleAction(() => clearFinishedDownloads(config))}
              className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-surface px-3.5 py-1.5 text-xs font-medium whitespace-nowrap text-ink-muted hover:bg-surface-hover hover:text-ink"
            >
              <Trash2 className="h-3.5 w-3.5" />
              <span>Limpar concluídos</span>
            </button>
          )}
        </div>
      </header>

      {!slskdEnabled ? (
        <div className="rounded-2xl border border-border bg-surface p-8 text-center">
          <Download className="mx-auto h-9 w-9 text-ink-subtle" />
          <h2 className="mt-3 text-base font-semibold text-ink">slskd não configurado</h2>
          <p className="mt-1 text-sm text-ink-muted">
            Defina <code className="font-mono text-xs">SARAU_SLSKD_URL</code> e{" "}
            <code className="font-mono text-xs">SARAU_SLSKD_API_KEY</code> no Hub para habilitar
            downloads automáticos.
          </p>
        </div>
      ) : jobs.length === 0 ? (
        <div className="rounded-2xl border border-border bg-surface p-10 text-center">
          <Download className="mx-auto h-10 w-10 text-ink-subtle" />
          <h2 className="mt-3 text-base font-semibold text-ink">Nenhum download na fila</h2>
          <p className="mt-1 text-sm text-ink-muted">
            Clique em qualquer álbum faltando na página de um artista ou pesquise um álbum fora da
            biblioteca em <strong>Buscar</strong>.
          </p>
        </div>
      ) : (
        <div className="flex flex-col gap-3">
          {jobs.map((job) => {
            const badge = statusBadge(job);
            const active = isActiveStatus(job.status);
            return (
              <div
                key={job.id}
                className="flex flex-col gap-3 rounded-[8px] border border-border-subtle bg-surface p-4 sm:flex-row sm:items-center"
              >
                <div className="flex min-w-0 flex-1 items-center gap-3.5">
                  <div className="flex h-16 w-16 shrink-0 items-center justify-center overflow-hidden rounded-[6px] border border-border-subtle bg-surface-elevated">
                    {job.cover_url ? (
                      <img
                        src={job.cover_url}
                        alt={job.album}
                        className="h-full w-full object-cover"
                      />
                    ) : (
                      <Disc3 className="h-7 w-7 text-ink-subtle" />
                    )}
                  </div>

                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="truncate text-sm font-semibold text-ink">{job.album}</span>
                      <span
                        className={`rounded-[3px] border px-2 py-0.5 text-[11px] font-medium ${badge.className}`}
                      >
                        {badge.label}
                      </span>
                      {job.attempt > 0 && job.total_candidates > 0 && active && (
                        <span className="text-[11px] tabular-nums text-ink-subtle">
                          fonte {job.attempt}/{job.total_candidates}
                        </span>
                      )}
                    </div>
                    <div className="mt-0.5 flex flex-wrap items-center gap-2 truncate text-xs text-ink-muted">
                      <span>{job.artist}</span>
                      {job.year && (
                        <>
                          <span className="sarau-datum-sep" aria-hidden="true" />
                          <span className="tabular-nums">{job.year}</span>
                        </>
                      )}
                      {job.current_peer && active && (
                        <>
                          <span className="sarau-datum-sep" aria-hidden="true" />
                          <span>peer {job.current_peer}</span>
                        </>
                      )}
                    </div>
                    <div className="mt-1 flex items-center gap-1.5 text-xs text-ink-subtle">
                      {job.status === "completed" && (
                        <CheckCircle2 className="h-3.5 w-3.5 shrink-0 text-ok" />
                      )}
                      {active && <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-accent" />}
                      <span className="truncate">{job.status_detail}</span>
                    </div>

                    {(job.status === "downloading" || job.status === "processing") && (
                      <div className="mt-2 flex items-center gap-2.5">
                        <div className="h-1.5 flex-1 overflow-hidden rounded-[2px] bg-surface-elevated">
                          <div
                            className={`h-full w-full origin-left rounded-[2px] transition-transform duration-300 ${
                              job.status === "processing" ? "bg-accent-strong" : "bg-accent"
                            }`}
                            style={{ transform: `scaleX(${Math.max(0.04, Math.min(1, job.percent / 100))})` }}
                          />
                        </div>
                        <span className="shrink-0 text-[11px] tabular-nums text-ink-muted">
                          {job.total_tracks > 0
                            ? `${job.completed_tracks}/${job.total_tracks} (${job.percent}%)`
                            : `${job.percent}%`}
                        </span>
                      </div>
                    )}
                  </div>
                </div>

                <div className="flex shrink-0 flex-wrap items-center gap-2 sm:justify-end">
                  {job.navidrome_album_id && (
                    <button
                      type="button"
                      onClick={() => navigate({ name: "album", id: job.navidrome_album_id! })}
                      className="btn-press inline-flex items-center gap-1.5 rounded-[6px] bg-accent px-3.5 py-1.5 text-xs font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
                    >
                      <ExternalLink className="h-3.5 w-3.5" />
                      <span>Abrir álbum</span>
                    </button>
                  )}

                  {job.status === "downloading" && job.attempt < job.total_candidates && (
                    <button
                      type="button"
                      onClick={() => handleAction(() => nextDownloadSource(config, job.id))}
                      className="btn-press inline-flex items-center gap-1 rounded-[6px] border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium whitespace-nowrap text-ink hover:bg-surface-hover"
                    >
                      <SkipForward className="h-3.5 w-3.5" />
                      <span>Trocar fonte</span>
                    </button>
                  )}

                  {active && (
                    <button
                      type="button"
                      onClick={() => handleAction(() => cancelDownload(config, job.id))}
                      className="btn-press inline-flex items-center gap-1 rounded-[6px] border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium whitespace-nowrap text-ink-muted hover:bg-danger-soft hover:text-danger"
                    >
                      <X className="h-3.5 w-3.5" />
                      <span>Cancelar</span>
                    </button>
                  )}

                  {(job.status === "failed" || job.status === "cancelled") && (
                    <button
                      type="button"
                      onClick={() => handleAction(() => retryDownload(config, job.id))}
                      className="btn-press inline-flex items-center gap-1 rounded-[6px] border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium whitespace-nowrap text-ink hover:bg-surface-hover"
                    >
                      <RotateCcw className="h-3.5 w-3.5" />
                      <span>Tentar novamente</span>
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
