import { useEffect, useMemo, useState } from "react";
import { AnimatePresence, motion } from "motion/react";
import { Check, Copy, PartyPopper, Power, Radio, X } from "lucide-react";
import { getPartyQrMatrix, getPartyStatus, startParty, stopParty } from "../lib/api";
import type { PartyStatus, QrMatrix } from "../types/protocol";
import { useSarauStore } from "../store/useSarauStore";
import { QrMatrixSvg } from "./QrMatrixSvg";
import { Artwork } from "./Artwork";

export function PartyModal() {
  const open = useSarauStore((s) => s.partyOpen);
  const setOpen = useSarauStore((s) => s.setPartyOpen);
  const config = useSarauStore((s) => s.config);
  const setPartyStatusGlobal = useSarauStore((s) => s.setPartyStatus);

  const [status, setStatus] = useState<PartyStatus | null>(null);
  const [baseUrl, setBaseUrl] = useState(config.hubUrl);
  const [matrix, setMatrix] = useState<QrMatrix | null>(null);
  const [busy, setBusy] = useState(false);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setBaseUrl(config.hubUrl);
  }, [config.hubUrl]);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    const load = async () => {
      try {
        const s = await getPartyStatus(config);
        if (!cancelled) {
          setStatus(s);
          setPartyStatusGlobal(s);
        }
      } catch (err) {
        if (!cancelled) setError(err instanceof Error ? err.message : "Erro ao carregar Modo Festa");
      }
    };
    void load();
    const timer = window.setInterval(load, 3500);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [open, config, setPartyStatusGlobal]);

  const guestUrl = useMemo(() => {
    if (!status?.active || !status.guest_path) return "";
    const cleanBase = baseUrl.trim().replace(/\/+$/, "");
    return `${cleanBase}${status.guest_path}`;
  }, [baseUrl, status?.active, status?.guest_path]);

  useEffect(() => {
    if (!open || !guestUrl) {
      setMatrix(null);
      return;
    }
    let cancelled = false;
    getPartyQrMatrix(config, guestUrl)
      .then((m) => {
        if (!cancelled) setMatrix(m);
      })
      .catch(() => {
        if (!cancelled) setMatrix(null);
      });
    return () => {
      cancelled = true;
    };
  }, [open, config, guestUrl]);

  const handleToggle = async () => {
    setBusy(true);
    setError(null);
    try {
      const next = status?.active ? await stopParty(config) : await startParty(config);
      setStatus(next);
      setPartyStatusGlobal(next);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Falha ao atualizar Modo Festa");
    } finally {
      setBusy(false);
    }
  };

  const handleCopy = async () => {
    if (!guestUrl) return;
    try {
      await navigator.clipboard.writeText(guestUrl);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      // clipboard unavailable
    }
  };

  return (
    <AnimatePresence>
      {open && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.16 }}
            className="absolute inset-0 bg-backdrop"
            onClick={() => setOpen(false)}
          />
          <motion.div
            initial={{ opacity: 0, scale: 0.97, y: 8 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.985, y: 4 }}
            transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
            role="dialog"
            aria-label="Modo Festa"
            className="relative z-10 max-h-[90dvh] w-full max-w-md overflow-y-auto rounded-2xl bg-surface-elevated p-6"
            style={{ boxShadow: "var(--shadow-popover)" }}
          >
            <div className="mb-4 flex items-start justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-accent-soft text-accent">
                  <PartyPopper className="h-4.5 w-4.5" />
                </div>
                <div>
                  <h2 className="text-lg font-semibold text-ink">Modo Festa</h2>
                  <p className="text-xs text-ink-muted">
                    Convidados escaneiam o QR Code para pedir músicas na fila.
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setOpen(false)}
                aria-label="Fechar Modo Festa"
                className="btn-press rounded-md p-1 text-ink-muted hover:bg-surface-hover hover:text-ink"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {error && (
              <p className="mb-3 rounded-lg bg-danger-soft px-3 py-2 text-xs text-danger">
                {error}
              </p>
            )}

            {status?.active && status.code ? (
              <div className="flex flex-col items-center gap-4">
                <div className="flex flex-col items-center gap-2.5 rounded-2xl border border-border bg-surface p-4">
                  {matrix ? (
                    <QrMatrixSvg matrix={matrix} size={208} />
                  ) : (
                    <div className="flex h-[208px] w-[208px] items-center justify-center rounded-lg bg-surface-elevated text-xs text-ink-subtle">
                      Gerando QR…
                    </div>
                  )}
                  <div className="flex items-center gap-2.5 text-xs">
                    <span className="inline-flex items-center gap-1 rounded-[4px] bg-ok-soft px-2 py-0.5 font-medium text-ok">
                      <Radio className="h-3 w-3" /> Ativo
                    </span>
                    <span className="text-base font-bold tabular-nums text-ink">
                      {status.code}
                    </span>
                  </div>
                </div>

                <div className="w-full space-y-2">
                  <label className="flex flex-col gap-1 text-xs">
                    <span className="font-medium text-ink-muted">URL acessível pelos convidados</span>
                    <div className="flex gap-1.5">
                      <input
                        type="url"
                        value={baseUrl}
                        onChange={(e) => setBaseUrl(e.target.value)}
                        className="min-w-0 flex-1 rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-ink"
                      />
                      <button
                        type="button"
                        onClick={handleCopy}
                        className="btn-press inline-flex items-center gap-1 rounded-lg border border-border bg-surface px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover"
                      >
                        {copied ? <Check className="h-3.5 w-3.5 text-ok" /> : <Copy className="h-3.5 w-3.5" />}
                        <span>{copied ? "Copiado" : "Copiar"}</span>
                      </button>
                    </div>
                  </label>
                  <p className="truncate font-mono text-[11px] text-ink-subtle">{guestUrl}</p>
                </div>

                {status.recent_additions.length > 0 && (
                  <div className="w-full">
                    <div className="mb-2 flex items-center justify-between text-xs font-medium text-ink-subtle">
                      <span>Pedidos recentes</span>
                      <span>{status.added_count} no total</span>
                    </div>
                    <div className="flex max-h-40 flex-col gap-1.5 overflow-y-auto pr-1">
                      {status.recent_additions.slice(0, 8).map((item, idx) => (
                        <div
                          key={`${item.track_id}-${item.added_at_ms}-${idx}`}
                          className="flex items-center gap-2.5 rounded-lg bg-surface px-2.5 py-2"
                        >
                          <Artwork
                            coverId={item.cover_art_id}
                            alt={item.title}
                            size={80}
                            className="h-8 w-8 shrink-0 rounded"
                          />
                          <div className="min-w-0 flex-1">
                            <div className="truncate text-xs font-medium text-ink">{item.title}</div>
                            <div className="flex items-center gap-1.5 truncate text-[11px] text-ink-muted">
                              <span className="truncate">{item.artist}</span>
                              <span className="sarau-datum-sep" aria-hidden="true" />
                              <span>por {item.guest_name}</span>
                            </div>
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                <button
                  type="button"
                  disabled={busy}
                  onClick={handleToggle}
                  className="btn-press inline-flex w-full items-center justify-center gap-2 rounded-xl bg-danger-soft px-4 py-2.5 text-sm font-semibold text-danger hover:opacity-90"
                >
                  <Power className="h-4 w-4" />
                  <span>{busy ? "Encerrando…" : "Encerrar Modo Festa"}</span>
                </button>
              </div>
            ) : (
              <div className="flex flex-col items-center gap-4 py-4 text-center">
                <p className="max-w-xs text-sm leading-relaxed text-ink-muted">
                  Seus convidados acessam uma página leve direto no celular para buscar e adicionar
                  faixas na fila, sem acesso às configurações ou senha do Navidrome.
                </p>
                <button
                  type="button"
                  disabled={busy}
                  onClick={handleToggle}
                  className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-5 py-2.5 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
                >
                  <PartyPopper className="h-4 w-4" />
                  <span>{busy ? "Iniciando…" : "Iniciar Modo Festa"}</span>
                </button>
              </div>
            )}
          </motion.div>
        </div>
      )}
    </AnimatePresence>
  );
}
