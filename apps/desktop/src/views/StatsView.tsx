import { useEffect, useState } from "react";
import { LayoutGroup, motion } from "motion/react";
import {
  BarChart3,
  Clock,
  Disc3,
  Headphones,
  Mic2,
  Share2,
} from "lucide-react";
import { getStats, getStatsMonths } from "../lib/api";
import { formatMonthLabel } from "../lib/wrappedCard";
import type { ListeningStats } from "../types/protocol";
import { useSarauStore } from "../store/useSarauStore";
import { Artwork } from "../components/Artwork";
import { WrappedShareModal } from "../components/WrappedShareModal";

type StatsRange = "7d" | "30d" | "month" | "year" | "all";

const RANGES: Array<{ id: StatsRange; label: string }> = [
  { id: "7d", label: "7 dias" },
  { id: "30d", label: "30 dias" },
  { id: "month", label: "Mensal" },
  { id: "year", label: "Este ano" },
  { id: "all", label: "Tudo" },
];

function currentMonthKeyLocal(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`;
}

function formatHoursMinutes(ms: number): string {
  const totalMin = Math.floor(ms / 60_000);
  const h = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  if (h <= 0) return `${m} min`;
  return `${h}h ${m}m`;
}

export function StatsView() {
  const config = useSarauStore((s) => s.config);
  const navigate = useSarauStore((s) => s.navigate);

  const [range, setRange] = useState<StatsRange>("30d");
  const [months, setMonths] = useState<string[]>(() => [currentMonthKeyLocal()]);
  const [selectedMonth, setSelectedMonth] = useState<string>(() => currentMonthKeyLocal());
  const [stats, setStats] = useState<ListeningStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [cardOpen, setCardOpen] = useState(false);

  useEffect(() => {
    let cancelled = false;
    getStatsMonths(config)
      .then((list) => {
        if (!cancelled && list.length > 0) {
          setMonths(list);
          if (!list.includes(selectedMonth)) {
            setSelectedMonth(list[0]);
          }
        }
      })
      .catch(() => {
        // Keep current month fallback.
      });
    return () => {
      cancelled = true;
    };
  }, [config]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    const apiRange = range === "month" ? "30d" : range;
    const monthParam = range === "month" ? selectedMonth : undefined;
    getStats(config, apiRange, monthParam)
      .then((data) => {
        if (!cancelled) {
          setStats(data);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Falha ao carregar estatísticas.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, range, selectedMonth]);

  const activePeriodLabel =
    range === "month"
      ? formatMonthLabel(selectedMonth)
      : RANGES.find((r) => r.id === range)?.label ?? "30 dias";

  const handleOpenCard = () => {
    if (!stats || stats.total_plays === 0) return;
    setCardOpen(true);
  };

  const maxHour = Math.max(1, ...(stats?.by_hour.map((b) => b.plays) ?? [1]));
  const maxGenre = Math.max(1, ...(stats?.top_genres.map((g) => g.plays) ?? [1]));

  return (
    <div className="flex flex-col gap-6 pb-8">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2.5 text-2xl font-semibold tracking-tight text-ink">
            <BarChart3 className="h-6 w-6 text-accent" />
            <span>Resumo de Escuta</span>
          </h1>
          <p className="mt-0.5 text-sm text-ink-muted">
            Seu Wrapped local salvo direto no seu Hub, com privacidade total.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {range === "month" && (
            <select
              value={selectedMonth}
              onChange={(e) => setSelectedMonth(e.target.value)}
              aria-label="Selecionar mês"
              className="rounded-[6px] border border-border bg-surface px-3 py-1.5 text-xs font-medium text-ink"
            >
              {months.map((m) => (
                <option key={m} value={m} className="bg-surface text-ink">
                  {formatMonthLabel(m)}
                </option>
              ))}
            </select>
          )}

          <LayoutGroup id="stats-range">
            <div className="flex items-center gap-1 rounded-[8px] border border-border bg-surface p-1">
              {RANGES.map((opt) => {
                const active = range === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => setRange(opt.id)}
                    className={`btn-press relative rounded-[5px] px-3 py-1 text-xs font-medium whitespace-nowrap ${
                      active ? "text-accent-ink" : "text-ink-muted hover:text-ink"
                    }`}
                  >
                    {active && (
                      <motion.span
                        layoutId="stats-range-pill"
                        transition={{ type: "spring", stiffness: 520, damping: 36 }}
                        className="pointer-events-none absolute inset-0 rounded-[5px] bg-accent"
                      />
                    )}
                    <span className="relative z-10">{opt.label}</span>
                  </button>
                );
              })}
            </div>
          </LayoutGroup>

          <button
            type="button"
            onClick={handleOpenCard}
            disabled={!stats || stats.total_plays === 0}
            className="btn-press inline-flex items-center gap-1.5 rounded-[6px] bg-accent px-3.5 py-1.5 text-xs font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong disabled:opacity-40"
          >
            <Share2 className="h-3.5 w-3.5" />
            <span>{range === "month" ? "Gerar Card Mensal" : "Gerar Card"}</span>
          </button>
        </div>
      </div>

      {error && (
        <div className="rounded-xl bg-danger-soft px-4 py-3 text-sm text-danger">{error}</div>
      )}

      {loading && !stats ? (
        <div className="grid grid-cols-2 gap-4 md:grid-cols-4">
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="h-24 animate-pulse rounded-2xl bg-surface" />
          ))}
        </div>
      ) : stats && stats.total_plays === 0 ? (
        <div className="rounded-2xl border border-border bg-surface p-10 text-center">
          <Headphones className="mx-auto h-10 w-10 text-ink-subtle" />
          <h2 className="mt-3 text-base font-semibold text-ink">Nenhuma faixa registrada ainda</h2>
          <p className="mt-1 text-sm text-ink-muted">
            Ouça algumas músicas neste período para desbloquear seu resumo, horários favoritos e
            ranking de álbuns.
          </p>
        </div>
      ) : (
        stats && (
          <>
            {/* Hero KPIs */}
            <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
              <div className="rounded-[8px] border border-border bg-surface p-4">
                <div className="flex items-center gap-2 text-xs text-ink-subtle">
                  <Clock className="h-3.5 w-3.5 text-accent" />
                  <span>Tempo ouvido</span>
                </div>
                <div className="mt-2 text-2xl font-bold tracking-tight text-ink tabular-nums">
                  {formatHoursMinutes(stats.total_listened_ms)}
                </div>
              </div>
              <div className="rounded-[8px] border border-border bg-surface p-4">
                <div className="flex items-center gap-2 text-xs text-ink-subtle">
                  <Headphones className="h-3.5 w-3.5 text-accent" />
                  <span>Reproduções</span>
                </div>
                <div className="mt-2 text-2xl font-bold tracking-tight text-ink tabular-nums">
                  {stats.total_plays}
                </div>
              </div>
              <div className="rounded-[8px] border border-border bg-surface p-4">
                <div className="flex items-center gap-2 text-xs text-ink-subtle">
                  <Disc3 className="h-3.5 w-3.5 text-accent" />
                  <span>Álbuns únicos</span>
                </div>
                <div className="mt-2 text-2xl font-bold tracking-tight text-ink tabular-nums">
                  {stats.unique_albums}
                </div>
              </div>
              <div className="rounded-[8px] border border-border bg-surface p-4">
                <div className="flex items-center gap-2 text-xs text-ink-subtle">
                  <Mic2 className="h-3.5 w-3.5 text-accent" />
                  <span>Horário favorito</span>
                </div>
                <div className="mt-2 text-2xl font-bold tracking-tight text-ink tabular-nums">
                  {stats.peak_hour !== null
                    ? `${String(stats.peak_hour).padStart(2, "0")}h`
                    : "-"}
                </div>
              </div>
            </div>

            {/* Top Albums */}
            {stats.top_albums.length > 0 && (
              <section>
                <h2 className="mb-3 text-base font-semibold text-ink">Álbuns mais ouvidos</h2>
                <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6">
                  {stats.top_albums.slice(0, 6).map((a, idx) => (
                    <button
                      key={`${a.album_id ?? a.album}-${idx}`}
                      type="button"
                      onClick={() => {
                        if (a.album_id) navigate({ name: "album", id: a.album_id });
                      }}
                      className="group flex flex-col gap-2 rounded-[8px] border border-border-subtle bg-surface p-2.5 text-left hover:border-accent-border hover:bg-surface-hover"
                    >
                      <div className="relative aspect-square w-full overflow-hidden rounded-[5px] bg-surface-elevated">
                        <Artwork
                          coverId={a.cover_art_id}
                          alt={a.album}
                          size={300}
                          className="h-full w-full"
                        />
                        <span className="absolute top-1.5 left-1.5 rounded-[3px] bg-bg/90 px-1.5 py-0.5 text-[10px] font-semibold tabular-nums text-ink">
                          {String(idx + 1).padStart(2, "0")}
                        </span>
                      </div>
                      <div className="min-w-0">
                        <div className="truncate text-xs font-semibold text-ink">{a.album}</div>
                        <div className="truncate text-[11px] text-ink-muted">{a.artist}</div>
                        <div className="mt-1 flex items-center justify-between text-[11px] tabular-nums text-accent-strong">
                          <span>{a.plays}x</span>
                          <span className="text-ink-subtle">{formatHoursMinutes(a.listened_ms)}</span>
                        </div>
                      </div>
                    </button>
                  ))}
                </div>
              </section>
            )}

            {/* Hour chart + Devices */}
            <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
              <div className="rounded-2xl border border-border bg-surface p-5 lg:col-span-2">
                <h2 className="mb-4 text-sm font-semibold text-ink">Horários que você mais ouve</h2>
                <div className="flex h-36 items-end gap-1">
                  {stats.by_hour.map((bucket) => {
                    const pct = Math.max(4, Math.round((bucket.plays / maxHour) * 100));
                    const isPeak = bucket.hour === stats.peak_hour;
                    return (
                      <div
                        key={bucket.hour}
                        className="group flex flex-1 flex-col items-center gap-1"
                        title={`${String(bucket.hour).padStart(2, "0")}h: ${bucket.plays} plays`}
                      >
                        <div className="flex h-28 w-full items-end">
                          <div
                            className={`w-full rounded-t transition-[background-color,opacity] duration-150 ${
                              isPeak ? "bg-accent" : bucket.plays > 0 ? "bg-accent/45" : "bg-surface-elevated"
                            }`}
                            style={{ height: `${bucket.plays > 0 ? pct : 4}%` }}
                          />
                        </div>
                        {bucket.hour % 3 === 0 && (
                          <span className="font-mono text-[9px] text-ink-subtle">
                            {String(bucket.hour).padStart(2, "0")}
                          </span>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>

              <div className="rounded-2xl border border-border bg-surface p-5">
                <h2 className="mb-3 text-sm font-semibold text-ink">Dispositivos</h2>
                <div className="flex flex-col gap-2.5">
                  {stats.by_device.map((d) => {
                    const share =
                      stats.total_plays > 0
                        ? Math.round((d.plays / stats.total_plays) * 100)
                        : 0;
                    return (
                      <div key={`${d.device_id}-${d.device_name}`} className="flex flex-col gap-1">
                        <div className="flex items-center justify-between text-xs">
                          <span className="truncate font-medium text-ink">{d.device_name}</span>
                          <span className="font-mono text-[11px] text-ink-muted">
                            {d.plays} ({share}%)
                          </span>
                        </div>
                        <div className="h-1.5 overflow-hidden rounded-full bg-surface-elevated">
                          <div
                            className="h-full rounded-full bg-accent"
                            style={{ width: `${Math.max(4, share)}%` }}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            </div>

            {/* Top Artists + Top Genres */}
            <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
              <div className="rounded-[8px] border border-border bg-surface p-5">
                <h2 className="mb-3 text-sm font-semibold text-ink">Artistas mais ouvidos</h2>
                <div className="flex flex-col gap-1.5">
                  {stats.top_artists.slice(0, 8).map((ar, i) => (
                    <button
                      key={`${ar.artist_id ?? ar.artist}-${i}`}
                      type="button"
                      onClick={() => {
                        if (ar.artist_id) navigate({ name: "artist", id: ar.artist_id });
                      }}
                      className="flex items-center gap-3 rounded-[6px] px-2 py-1.5 text-left hover:bg-surface-hover"
                    >
                      <span className="w-5 text-xs tabular-nums text-ink-subtle">
                        {String(i + 1).padStart(2, "0")}
                      </span>
                      <Artwork
                        coverId={ar.cover_art_id}
                        alt={ar.artist}
                        size={80}
                        className="h-9 w-9 shrink-0 rounded-[4px]"
                      />
                      <span className="min-w-0 flex-1 truncate text-sm font-medium text-ink">
                        {ar.artist}
                      </span>
                      <span className="text-xs tabular-nums text-ink-muted">{ar.plays}x</span>
                    </button>
                  ))}
                </div>
              </div>

              <div className="rounded-[8px] border border-border bg-surface p-5">
                <h2 className="mb-3 text-sm font-semibold text-ink">Gêneros dominantes</h2>
                {stats.top_genres.length === 0 ? (
                  <p className="text-xs text-ink-subtle">Sem gêneros nos registros ainda.</p>
                ) : (
                  <div className="flex flex-col gap-2.5">
                    {stats.top_genres.map((g) => {
                      const pct = Math.max(6, Math.round((g.plays / maxGenre) * 100));
                      return (
                        <div key={g.genre} className="flex flex-col gap-1">
                          <div className="flex items-center justify-between text-xs">
                            <span className="font-medium text-ink">{g.genre}</span>
                            <span className="text-[11px] tabular-nums text-ink-muted">
                              {g.plays}x
                            </span>
                          </div>
                          <div className="h-1.5 overflow-hidden rounded-[2px] bg-surface-elevated">
                            <div
                              className="h-full rounded-[2px] bg-accent"
                              style={{ width: `${pct}%` }}
                            />
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>
          </>
        )
      )}

      {stats && (
        <WrappedShareModal
          open={cardOpen}
          onClose={() => setCardOpen(false)}
          stats={stats}
          periodLabel={activePeriodLabel}
          fileSuffix={range === "month" ? selectedMonth : range}
        />
      )}
    </div>
  );
}
