import { useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "motion/react";
import { Check, Copy, Download, Moon, Share2, Sun, X } from "lucide-react";
import type { AlbumDetail } from "../types/protocol";
import { buildCoverUrl } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import {
  buildStoryFilename,
  copyStoryCardToClipboard,
  defaultThemeForStyle,
  downloadStoryCardPng,
  extractCoverPalette,
  loadCoverImage,
  renderAlbumStoryCanvas,
  STORY_HEIGHT,
  STORY_WIDTH,
  type StoryPalette,
  type StoryStyle,
  type StoryTheme,
} from "../lib/storyCard";

interface AlbumShareModalProps {
  open: boolean;
  onClose: () => void;
  detail: AlbumDetail;
  currentPlayingTrackId: string | null;
}

const STYLE_OPTIONS: Array<{ id: StoryStyle; label: string }> = [
  { id: "vinyl", label: "Vinil" },
  { id: "poster", label: "Poster" },
  { id: "glass", label: "Vidro" },
  { id: "obi", label: "OBI" },
];

export function AlbumShareModal({
  open,
  onClose,
  detail,
  currentPlayingTrackId,
}: AlbumShareModalProps) {
  const config = useSarauStore((s) => s.config);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  const defaultFeaturedId = useMemo(() => {
    if (currentPlayingTrackId && detail.tracks.some((t) => t.id === currentPlayingTrackId)) {
      return currentPlayingTrackId;
    }
    const starred = detail.tracks.find((t) => t.starred);
    if (starred) return starred.id;
    return detail.tracks[0]?.id ?? null;
  }, [detail.tracks, currentPlayingTrackId]);

  const [style, setStyle] = useState<StoryStyle>("vinyl");
  const [theme, setTheme] = useState<StoryTheme>("dark");
  const [themeTouched, setThemeTouched] = useState(false);
  const [featuredTrackId, setFeaturedTrackId] = useState<string | null>(defaultFeaturedId);
  const [showTracklist, setShowTracklist] = useState(true);
  const [showQuality, setShowQuality] = useState(true);

  const [coverImg, setCoverImg] = useState<HTMLImageElement | null>(null);
  const [palette, setPalette] = useState<StoryPalette>(() => extractCoverPalette(null));
  const [loadingCover, setLoadingCover] = useState(false);
  const [copied, setCopied] = useState(false);
  const [downloaded, setDownloaded] = useState(false);
  const [feedbackErr, setFeedbackErr] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    setFeaturedTrackId(defaultFeaturedId);
    setThemeTouched(false);
    setTheme(defaultThemeForStyle(style));
    setCopied(false);
    setDownloaded(false);
    setFeedbackErr(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, detail.album.id, defaultFeaturedId]);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    const url = detail.album.cover_art_id
      ? buildCoverUrl(config, detail.album.cover_art_id, 1000)
      : null;
    setLoadingCover(true);
    loadCoverImage(url).then((img) => {
      if (cancelled) return;
      setCoverImg(img);
      setPalette(extractCoverPalette(img));
      setLoadingCover(false);
    });
    return () => {
      cancelled = true;
    };
  }, [open, config, detail.album.cover_art_id]);

  useEffect(() => {
    if (!open) return;
    const canvas = canvasRef.current;
    if (!canvas) return;
    try {
      renderAlbumStoryCanvas(
        detail,
        coverImg,
        palette,
        { style, theme, featuredTrackId, showTracklist, showQuality },
        canvas,
      );
    } catch {
      // Ignore render failure during teardown
    }
  }, [open, detail, coverImg, palette, style, theme, featuredTrackId, showTracklist, showQuality]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  const handleSelectStyle = (next: StoryStyle) => {
    setStyle(next);
    if (!themeTouched) {
      setTheme(defaultThemeForStyle(next));
    }
  };

  const handleSelectTheme = (next: StoryTheme) => {
    setThemeTouched(true);
    setTheme(next);
  };

  const handleDownload = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    try {
      setFeedbackErr(null);
      downloadStoryCardPng(canvas, buildStoryFilename(detail, style));
      setDownloaded(true);
      window.setTimeout(() => setDownloaded(false), 2000);
    } catch (err) {
      setFeedbackErr(err instanceof Error ? err.message : "Erro ao exportar PNG.");
    }
  };

  const handleCopy = async () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    try {
      setFeedbackErr(null);
      const ok = await copyStoryCardToClipboard(canvas);
      if (!ok) {
        setFeedbackErr("Seu navegador não permite copiar imagens — use Baixar PNG.");
        return;
      }
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setFeedbackErr("Falha ao copiar imagem — use Baixar PNG.");
    }
  };

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.18 }}
          onClick={onClose}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
        >
          <motion.div
            initial={{ opacity: 0, scale: 0.96, y: 12 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.96, y: 12 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
            onClick={(e) => e.stopPropagation()}
            className="flex max-h-[92vh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-border bg-surface shadow-2xl md:flex-row"
          >
            {/* Preview Column */}
            <div className="flex flex-1 items-center justify-center bg-bg/90 p-5 md:p-6">
              <div className="relative flex aspect-[9/16] max-h-[68vh] w-auto max-w-full items-center justify-center overflow-hidden rounded-2xl border border-border-subtle shadow-2xl">
                <canvas
                  ref={canvasRef}
                  width={STORY_WIDTH}
                  height={STORY_HEIGHT}
                  className="h-full w-full object-contain"
                />
                {loadingCover && (
                  <div className="pointer-events-none absolute inset-0 flex items-center justify-center bg-bg/40 text-xs font-medium text-ink-muted backdrop-blur-[2px]">
                    Carregando capa…
                  </div>
                )}
              </div>
            </div>

            {/* Controls Column */}
            <div className="flex w-full shrink-0 flex-col gap-5 overflow-y-auto border-t border-border-subtle p-5 md:w-[340px] md:border-t-0 md:border-l">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <div className="flex items-center gap-2 text-xs font-semibold tracking-wider text-accent uppercase">
                    <Share2 className="h-3.5 w-3.5" />
                    <span>Compartilhar Story</span>
                  </div>
                  <h2 className="mt-1 truncate text-base font-semibold text-ink">
                    {detail.album.name}
                  </h2>
                  <p className="truncate text-xs text-ink-muted">{detail.album.artist}</p>
                </div>
                <button
                  type="button"
                  onClick={onClose}
                  aria-label="Fechar"
                  className="btn-press inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-full border border-border text-ink-muted hover:bg-surface-hover hover:text-ink"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              {/* Style Picker */}
              <div className="flex flex-col gap-2">
                <span className="text-[11px] font-semibold tracking-wider text-ink-subtle uppercase">
                  Modelo
                </span>
                <div className="grid grid-cols-2 gap-2">
                  {STYLE_OPTIONS.map((opt) => {
                    const active = style === opt.id;
                    return (
                      <button
                        key={opt.id}
                        type="button"
                        onClick={() => handleSelectStyle(opt.id)}
                        className={`btn-press rounded-xl border px-3 py-2 text-sm font-medium transition-colors ${
                          active
                            ? "border-accent bg-accent/15 text-accent"
                            : "border-border bg-bg/50 text-ink-muted hover:bg-surface-hover hover:text-ink"
                        }`}
                      >
                        {opt.label}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Theme Toggle (applies to ALL 4 styles, including Poster!) */}
              <div className="flex flex-col gap-2">
                <span className="text-[11px] font-semibold tracking-wider text-ink-subtle uppercase">
                  Tema do card
                </span>
                <div className="grid grid-cols-2 gap-2 rounded-xl border border-border bg-bg/50 p-1">
                  <button
                    type="button"
                    onClick={() => handleSelectTheme("dark")}
                    className={`btn-press inline-flex items-center justify-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                      theme === "dark"
                        ? "bg-surface-elevated text-ink shadow-sm"
                        : "text-ink-muted hover:text-ink"
                    }`}
                  >
                    <Moon className="h-3.5 w-3.5" />
                    <span>Escuro</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => handleSelectTheme("light")}
                    className={`btn-press inline-flex items-center justify-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                      theme === "light"
                        ? "bg-surface-elevated text-ink shadow-sm"
                        : "text-ink-muted hover:text-ink"
                    }`}
                  >
                    <Sun className="h-3.5 w-3.5" />
                    <span>Claro</span>
                  </button>
                </div>
              </div>

              {/* Featured Track Picker */}
              <div className="flex flex-col gap-2">
                <label
                  htmlFor="story-featured-track"
                  className="text-[11px] font-semibold tracking-wider text-ink-subtle uppercase"
                >
                  Faixa destaque
                </label>
                <select
                  id="story-featured-track"
                  value={featuredTrackId ?? ""}
                  onChange={(e) => setFeaturedTrackId(e.target.value || null)}
                  className="w-full rounded-xl border border-border bg-bg/70 px-3 py-2 text-sm text-ink outline-none focus:border-accent"
                >
                  <option value="">Nenhuma</option>
                  {detail.tracks.map((track, idx) => (
                    <option key={track.id} value={track.id}>
                      {String(idx + 1).padStart(2, "0")} · {track.title}
                    </option>
                  ))}
                </select>
              </div>

              {/* Extra Toggles */}
              <div className="flex flex-col gap-2">
                <span className="text-[11px] font-semibold tracking-wider text-ink-subtle uppercase">
                  Detalhes
                </span>
                <div className="flex flex-col gap-2">
                  <label className="flex cursor-pointer items-center justify-between rounded-xl border border-border bg-bg/50 px-3 py-2.5 text-sm text-ink">
                    <span>Tracklist</span>
                    <input
                      type="checkbox"
                      checked={showTracklist}
                      onChange={(e) => setShowTracklist(e.target.checked)}
                      className="h-4 w-4 accent-[var(--color-accent)]"
                    />
                  </label>
                  <label className="flex cursor-pointer items-center justify-between rounded-xl border border-border bg-bg/50 px-3 py-2.5 text-sm text-ink">
                    <span>Badge de áudio</span>
                    <input
                      type="checkbox"
                      checked={showQuality}
                      onChange={(e) => setShowQuality(e.target.checked)}
                      className="h-4 w-4 accent-[var(--color-accent)]"
                    />
                  </label>
                </div>
              </div>

              {feedbackErr && (
                <p className="rounded-lg border border-red-500/30 bg-red-500/10 px-3 py-2 text-xs text-red-300">
                  {feedbackErr}
                </p>
              )}

              {/* Actions */}
              <div className="mt-auto flex flex-col gap-2 pt-2">
                <button
                  type="button"
                  onClick={handleDownload}
                  className="btn-press inline-flex w-full items-center justify-center gap-2 rounded-full bg-accent px-4 py-2.5 text-sm font-semibold text-accent-ink hover:bg-accent-strong"
                >
                  {downloaded ? <Check className="h-4 w-4" /> : <Download className="h-4 w-4" />}
                  <span>{downloaded ? "PNG salvo!" : "Baixar PNG (1080×1920)"}</span>
                </button>
                <button
                  type="button"
                  onClick={handleCopy}
                  className="btn-press inline-flex w-full items-center justify-center gap-2 rounded-full border border-border bg-surface-elevated px-4 py-2.5 text-sm font-medium text-ink hover:bg-surface-hover"
                >
                  {copied ? <Check className="h-4 w-4 text-accent" /> : <Copy className="h-4 w-4" />}
                  <span>{copied ? "Copiado!" : "Copiar imagem"}</span>
                </button>
              </div>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
