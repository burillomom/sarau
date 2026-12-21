import type { AlbumDetail, Track } from "../types/protocol";
import { WORDMARK_BODY, WORDMARK_RATIO, WORDMARK_SQUARE } from "../components/BrandMark";

export type StoryStyle = "vinyl" | "poster" | "glass" | "obi";
export type StoryTheme = "dark" | "light";

export interface StoryCardOptions {
  style: StoryStyle;
  theme: StoryTheme;
  featuredTrackId: string | null;
  showTracklist: boolean;
  showQuality: boolean;
}

export interface RgbColor {
  r: number;
  g: number;
  b: number;
}

export interface StoryPalette {
  accent: RgbColor;
  swatches: RgbColor[];
}

export const STORY_WIDTH = 1080;
export const STORY_HEIGHT = 1920;

const FONT_DISPLAY = '"Space Grotesk", "Inter", system-ui, sans-serif';
const FONT_BODY = '"Plus Jakarta Sans", "Inter", system-ui, sans-serif';
const FONT_MONO = '"JetBrains Mono", ui-monospace, monospace';

const FALLBACK_ACCENT: RgbColor = { r: 230, g: 168, b: 86 };
const FALLBACK_SWATCHES: RgbColor[] = [
  { r: 230, g: 168, b: 86 },
  { r: 132, g: 82, b: 64 },
  { r: 62, g: 76, b: 96 },
  { r: 214, g: 204, b: 192 },
];

export function defaultThemeForStyle(style: StoryStyle): StoryTheme {
  return style === "poster" ? "light" : "dark";
}

function rgbStr(c: RgbColor, alpha = 1): string {
  return `rgba(${c.r}, ${c.g}, ${c.b}, ${alpha})`;
}

function luminance(c: RgbColor): number {
  return 0.299 * c.r + 0.587 * c.g + 0.114 * c.b;
}

export function contrastInk(c: RgbColor): string {
  return luminance(c) > 138 ? "#100e0e" : "#faf6f0";
}

export function darkenForLight(c: RgbColor, maxLum = 136): RgbColor {
  const lum = luminance(c);
  if (lum <= maxLum || lum === 0) return c;
  const s = maxLum / lum;
  return {
    r: Math.max(0, Math.round(c.r * s)),
    g: Math.max(0, Math.round(c.g * s)),
    b: Math.max(0, Math.round(c.b * s)),
  };
}

function colorDistSq(a: RgbColor, b: RgbColor): number {
  const dr = a.r - b.r;
  const dg = a.g - b.g;
  const db = a.b - b.b;
  return dr * dr + dg * dg + db * db;
}

export function extractCoverPalette(img: HTMLImageElement | null): StoryPalette {
  if (!img) {
    return { accent: FALLBACK_ACCENT, swatches: FALLBACK_SWATCHES };
  }
  try {
    const size = 48;
    const tiny = document.createElement("canvas");
    tiny.width = size;
    tiny.height = size;
    const ctx = tiny.getContext("2d");
    if (!ctx) return { accent: FALLBACK_ACCENT, swatches: FALLBACK_SWATCHES };
    ctx.drawImage(img, 0, 0, size, size);
    const data = ctx.getImageData(0, 0, size, size).data;

    // Quantize pixels into 5-bit buckets to approximate dominant colors fast.
    const buckets = new Map<string, { r: number; g: number; b: number; count: number }>();
    for (let i = 0; i < data.length; i += 4) {
      if (data[i + 3] < 200) continue;
      const r = data[i];
      const g = data[i + 1];
      const b = data[i + 2];
      const key = `${r >> 4}-${g >> 4}-${b >> 4}`;
      const prev = buckets.get(key);
      if (prev) {
        prev.r += r;
        prev.g += g;
        prev.b += b;
        prev.count += 1;
      } else {
        buckets.set(key, { r, g, b, count: 1 });
      }
    }

    const sorted = Array.from(buckets.values())
      .sort((a, b) => b.count - a.count)
      .map((b) => ({
        r: Math.round(b.r / b.count),
        g: Math.round(b.g / b.count),
        b: Math.round(b.b / b.count),
      }));

    const picked: RgbColor[] = [];
    for (const c of sorted) {
      if (picked.every((p) => colorDistSq(c, p) > 1500)) {
        picked.push(c);
      }
      if (picked.length === 6) break;
    }
    while (picked.length < 4) {
      picked.push(FALLBACK_SWATCHES[picked.length % FALLBACK_SWATCHES.length]);
    }

    const satScore = (c: RgbColor) => {
      const mx = Math.max(c.r, c.g, c.b);
      const mn = Math.min(c.r, c.g, c.b);
      const sat = mx === 0 ? 0 : (mx - mn) / mx;
      const avg = (c.r + c.g + c.b) / 3;
      const lumOk = avg >= 55 && avg <= 215 ? 1.0 : 0.25;
      return sat * lumOk;
    };

    let accent = picked.reduce((best, cur) => (satScore(cur) > satScore(best) ? cur : best), picked[0]);
    const mx = Math.max(accent.r, accent.g, accent.b, 1);
    if (mx < 185) {
      const scale = 200 / mx;
      accent = {
        r: Math.min(255, Math.round(accent.r * scale)),
        g: Math.min(255, Math.round(accent.g * scale)),
        b: Math.min(255, Math.round(accent.b * scale)),
      };
    }

    return { accent, swatches: picked.slice(0, 4) };
  } catch {
    return { accent: FALLBACK_ACCENT, swatches: FALLBACK_SWATCHES };
  }
}

export function loadCoverImage(url: string | null): Promise<HTMLImageElement | null> {
  if (!url) return Promise.resolve(null);
  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = url;
  });
}

function mostFrequent<T>(values: T[]): T | null {
  if (values.length === 0) return null;
  const counts = new Map<T, number>();
  let best = values[0];
  let bestCount = 0;
  for (const v of values) {
    const next = (counts.get(v) ?? 0) + 1;
    counts.set(v, next);
    if (next > bestCount) {
      best = v;
      bestCount = next;
    }
  }
  return best;
}

export function formatStoryQuality(tracks: Track[], albumFormat?: string | null): string {
  const codecs = tracks
    .map((t) => t.suffix?.trim().toUpperCase())
    .filter((v): v is string => Boolean(v));
  const codec = mostFrequent(codecs) ?? albumFormat?.trim().toUpperCase() ?? "";

  const depths = tracks
    .map((t) => t.bit_depth)
    .filter((v): v is number => typeof v === "number" && v > 0);
  const depth = mostFrequent(depths);

  const rates = tracks
    .map((t) => t.sampling_rate)
    .filter((v): v is number => typeof v === "number" && v > 0);
  const rate = mostFrequent(rates);

  if (!codec) return "";
  if (depth && rate) {
    const khz = rate >= 1000 ? (rate / 1000).toFixed(rate % 1000 === 0 ? 0 : 1) : String(rate);
    return `${codec} ${depth}/${khz}`;
  }
  if (depth) return `${codec} ${depth}-BIT`;
  if (codec === "MP3") {
    const brs = tracks
      .map((t) => t.bit_rate)
      .filter((v): v is number => typeof v === "number" && v > 0);
    if (brs.length > 0) {
      const avg = Math.round(brs.reduce((a, b) => a + b, 0) / brs.length);
      return `MP3 ${avg}`;
    }
  }
  return codec;
}

function formatMinutesLabel(ms: number): string {
  const mins = Math.max(1, Math.round(ms / 60_000));
  if (mins < 60) return `${mins} MIN`;
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return m > 0 ? `${h}H ${m}M` : `${h}H`;
}

export function pickVisibleTracks(
  tracks: Track[],
  featuredTrackId: string | null,
  maxCount: number,
): Array<{ track: Track; displayIndex: number; isFeatured: boolean }> {
  if (tracks.length === 0 || maxCount <= 0) return [];
  const indexed = tracks.map((track, idx) => ({
    track,
    displayIndex: idx + 1,
    isFeatured: featuredTrackId !== null && track.id === featuredTrackId,
  }));
  if (indexed.length <= maxCount) return indexed;

  const featuredIdx = featuredTrackId ? indexed.findIndex((item) => item.track.id === featuredTrackId) : -1;
  if (featuredIdx < 0 || featuredIdx < maxCount) {
    return indexed.slice(0, maxCount);
  }
  const idealStart = featuredIdx - Math.floor(maxCount / 2);
  const start = Math.max(0, Math.min(idealStart, indexed.length - maxCount));
  return indexed.slice(start, start + maxCount);
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
) {
  const rr = Math.max(0, Math.min(r, w / 2, h / 2));
  ctx.beginPath();
  ctx.moveTo(x + rr, y);
  ctx.arcTo(x + w, y, x + w, y + h, rr);
  ctx.arcTo(x + w, y + h, x, y + h, rr);
  ctx.arcTo(x, y + h, x, y, rr);
  ctx.arcTo(x, y, x + w, y, rr);
  ctx.closePath();
}

function truncateText(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string {
  if (ctx.measureText(text).width <= maxWidth) return text;
  let clipped = text;
  while (clipped.length > 1 && ctx.measureText(`${clipped}…`).width > maxWidth) {
    clipped = clipped.slice(0, -1);
  }
  return `${clipped}…`;
}

function wrapLines(
  ctx: CanvasRenderingContext2D,
  text: string,
  maxWidth: number,
  maxLines: number,
): string[] {
  const words = text.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [""];
  const lines: string[] = [];
  let current = "";
  for (let i = 0; i < words.length; i += 1) {
    const word = words[i];
    const candidate = current ? `${current} ${word}` : word;
    if (ctx.measureText(candidate).width <= maxWidth) {
      current = candidate;
    } else if (!current) {
      lines.push(truncateText(ctx, word, maxWidth));
      current = "";
    } else {
      lines.push(current);
      current = word;
    }
    if (lines.length === maxLines - 1 && i < words.length - 1) {
      const rest = current ? `${current} ${words.slice(i + 1).join(" ")}` : words.slice(i + 1).join(" ");
      lines.push(truncateText(ctx, rest, maxWidth));
      return lines;
    }
  }
  if (current) lines.push(truncateText(ctx, current, maxWidth));
  return lines.slice(0, maxLines);
}

let cachedBodyPath: Path2D | null = null;
let cachedSquarePath: Path2D | null = null;

function drawSarauWordmark(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  height: number,
  inkColor: string,
  accentColor: string,
  align: "left" | "center" | "right" = "left",
) {
  const width = height * WORDMARK_RATIO;
  let drawX = x;
  if (align === "center") drawX = x - width / 2;
  else if (align === "right") drawX = x - width;

  if (!cachedBodyPath && typeof Path2D !== "undefined") {
    cachedBodyPath = new Path2D(WORDMARK_BODY);
    cachedSquarePath = new Path2D(WORDMARK_SQUARE);
  }

  ctx.save();
  ctx.translate(drawX, y);
  const scale = height / 64.0;
  ctx.scale(scale, scale);
  if (cachedBodyPath && cachedSquarePath) {
    ctx.fillStyle = inkColor;
    ctx.fill(cachedBodyPath, "nonzero");
    ctx.fillStyle = accentColor;
    ctx.fill(cachedSquarePath);
  } else {
    ctx.fillStyle = inkColor;
    ctx.font = `700 58px ${FONT_DISPLAY}`;
    ctx.textBaseline = "alphabetic";
    ctx.fillText("sarau", 0, 52);
    ctx.fillStyle = accentColor;
    ctx.fillRect(160, 38, 14, 14);
  }
  ctx.restore();
}

function drawCoverWithShadow(
  ctx: CanvasRenderingContext2D,
  coverImg: HTMLImageElement | null,
  x: number,
  y: number,
  size: number,
  radius: number,
  palette: StoryPalette,
  shadowAlpha = 0.58,
  shadowBlur = 46,
  shadowOffsetY = 26,
  borderColor = "rgba(255,255,255,0.16)",
) {
  ctx.save();
  ctx.shadowColor = `rgba(0,0,0,${shadowAlpha})`;
  ctx.shadowBlur = shadowBlur;
  ctx.shadowOffsetY = shadowOffsetY;
  drawRoundedRect(ctx, x, y, size, size, radius);
  ctx.fillStyle = "#1c1a1d";
  ctx.fill();
  ctx.restore();

  ctx.save();
  drawRoundedRect(ctx, x, y, size, size, radius);
  ctx.clip();
  if (coverImg) {
    const iw = coverImg.naturalWidth || size;
    const ih = coverImg.naturalHeight || size;
    const side = Math.min(iw, ih);
    const sx = (iw - side) / 2;
    const sy = (ih - side) / 2;
    ctx.drawImage(coverImg, sx, sy, side, side, x, y, size, size);
  } else {
    const grad = ctx.createLinearGradient(x, y, x + size, y + size);
    grad.addColorStop(0, rgbStr(palette.accent, 0.55));
    grad.addColorStop(1, rgbStr(palette.swatches[1] ?? FALLBACK_SWATCHES[1], 0.9));
    ctx.fillStyle = grad;
    ctx.fillRect(x, y, size, size);
  }
  ctx.restore();

  if (borderColor) {
    drawRoundedRect(ctx, x, y, size, size, radius);
    ctx.strokeStyle = borderColor;
    ctx.lineWidth = 2;
    ctx.stroke();
  }
}

function drawRadialGlow(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  radius: number,
  color: RgbColor,
  peakAlpha: number,
) {
  const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, radius);
  g.addColorStop(0, rgbStr(color, peakAlpha));
  g.addColorStop(0.55, rgbStr(color, peakAlpha * 0.25));
  g.addColorStop(1, rgbStr(color, 0));
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
}

let grainCanvasCache: HTMLCanvasElement | null = null;
function applySubtleGrain(ctx: CanvasRenderingContext2D, alpha = 0.045) {
  if (!grainCanvasCache) {
    const g = document.createElement("canvas");
    g.width = 180;
    g.height = 320;
    const gctx = g.getContext("2d");
    if (!gctx) return;
    const img = gctx.createImageData(g.width, g.height);
    let seed = 42;
    const nextRand = () => {
      seed = (seed * 1664525 + 1013904223) >>> 0;
      return seed / 0xffffffff;
    };
    for (let i = 0; i < img.data.length; i += 4) {
      const v = Math.floor(110 + nextRand() * 36);
      img.data[i] = v;
      img.data[i + 1] = v;
      img.data[i + 2] = v;
      img.data[i + 3] = 255;
    }
    gctx.putImageData(img, 0, 0);
    grainCanvasCache = g;
  }
  ctx.save();
  ctx.globalAlpha = alpha;
  ctx.globalCompositeOperation = "soft-light";
  ctx.drawImage(grainCanvasCache, 0, 0, STORY_WIDTH, STORY_HEIGHT);
  ctx.restore();
}

function getAlbumGenreLabel(detail: AlbumDetail): string {
  const raw = detail.album.genres?.length
    ? detail.album.genres.slice(0, 2).join(" · ")
    : detail.album.genre ?? "";
  return raw ? raw.toUpperCase() : "ÁLBUM";
}

function getPrimaryGenreShort(detail: AlbumDetail): string {
  const first = detail.album.genres?.[0] ?? detail.album.genre ?? "ÁLBUM";
  return first.toUpperCase();
}

function getTrackCount(detail: AlbumDetail): number {
  return detail.tracks.length > 0 ? detail.tracks.length : detail.album.song_count;
}

function getTotalDurationMs(detail: AlbumDetail): number {
  if (detail.album.duration_ms > 0) return detail.album.duration_ms;
  return detail.tracks.reduce((acc, t) => acc + t.duration_ms, 0);
}

function findFeaturedTrack(detail: AlbumDetail, featuredTrackId: string | null): Track | null {
  if (!featuredTrackId) return null;
  return detail.tracks.find((t) => t.id === featuredTrackId) ?? null;
}

// ============================================================================
// 1. VINIL & LUZ
// ============================================================================
function renderVinylCard(
  ctx: CanvasRenderingContext2D,
  detail: AlbumDetail,
  coverImg: HTMLImageElement | null,
  palette: StoryPalette,
  opts: StoryCardOptions,
) {
  const isLight = opts.theme === "light";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;
  const bg = isLight ? "#f4efe6" : "#0e0c0d";
  const ink = isLight ? "#151314" : "#fcf8f2";
  const muted = isLight ? "rgba(21,19,20,0.62)" : "rgba(242,236,228,0.72)";
  const subtle = isLight ? "rgba(21,19,20,0.45)" : "rgba(242,236,228,0.48)";
  const line = isLight ? "rgba(21,19,20,0.14)" : "rgba(255,255,255,0.16)";

  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  drawRadialGlow(ctx, 480, 620, 820, palette.accent, isLight ? 0.24 : 0.48);
  drawRadialGlow(ctx, 220, 1520, 640, palette.swatches[1] ?? palette.accent, isLight ? 0.12 : 0.22);

  // Header
  ctx.textBaseline = "top";
  ctx.textAlign = "left";
  ctx.fillStyle = subtle;
  ctx.font = `600 22px ${FONT_MONO}`;
  ctx.fillText("OUVINDO NO SARAU", 88, 210);

  const quality = opts.showQuality ? formatStoryQuality(detail.tracks, detail.album.audio_format) : "";
  if (quality) {
    ctx.textAlign = "right";
    ctx.fillStyle = rgbStr(accentSafe, 0.96);
    ctx.font = `600 22px ${FONT_MONO}`;
    ctx.fillText(quality, STORY_WIDTH - 88, 210);
  }

  // Vinyl disc peeking out right of the sleeve
  const sleeveSize = 640;
  const sleeveX = 88;
  const sleeveY = 335;
  const discR = 306;
  const discCx = sleeveX + sleeveSize - 24;
  const discCy = sleeveY + sleeveSize / 2;

  ctx.save();
  ctx.shadowColor = isLight ? "rgba(0,0,0,0.28)" : "rgba(0,0,0,0.62)";
  ctx.shadowBlur = 44;
  ctx.shadowOffsetY = 24;
  ctx.beginPath();
  ctx.arc(discCx, discCy, discR, 0, Math.PI * 2);
  ctx.fillStyle = "#121113";
  ctx.fill();
  ctx.restore();

  ctx.save();
  ctx.beginPath();
  ctx.arc(discCx, discCy, discR, 0, Math.PI * 2);
  ctx.strokeStyle = "rgba(80,76,74,0.85)";
  ctx.lineWidth = 2;
  ctx.stroke();

  for (let r = 126; r < discR - 12; r += 10) {
    ctx.beginPath();
    ctx.arc(discCx, discCy, r, 0, Math.PI * 2);
    ctx.strokeStyle = (Math.floor(r / 10) % 2 === 0) ? "rgba(255,248,240,0.13)" : "rgba(255,248,240,0.05)";
    ctx.lineWidth = 1;
    ctx.stroke();
  }

  // Gloss reflection arc
  ctx.beginPath();
  ctx.arc(discCx, discCy, discR - 22, -Math.PI * 0.36, -Math.PI * 0.08);
  ctx.strokeStyle = "rgba(255,250,244,0.20)";
  ctx.lineWidth = 18;
  ctx.stroke();

  // Center label
  ctx.beginPath();
  ctx.arc(discCx, discCy, 104, 0, Math.PI * 2);
  ctx.fillStyle = rgbStr(palette.accent);
  ctx.fill();
  ctx.beginPath();
  ctx.arc(discCx, discCy, 88, 0, Math.PI * 2);
  ctx.strokeStyle = isLight ? "rgba(255,255,255,0.45)" : "rgba(255,255,255,0.28)";
  ctx.lineWidth = 2;
  ctx.stroke();
  ctx.beginPath();
  ctx.arc(discCx, discCy, 20, 0, Math.PI * 2);
  ctx.fillStyle = bg;
  ctx.fill();
  ctx.restore();

  // Album sleeve cover
  drawCoverWithShadow(
    ctx,
    coverImg,
    sleeveX,
    sleeveY,
    sleeveSize,
    22,
    palette,
    isLight ? 0.30 : 0.65,
    48,
    30,
    isLight ? "rgba(20,18,19,0.10)" : "rgba(255,255,255,0.18)",
  );

  // Title & Artist
  let ty = sleeveY + sleeveSize + 68;
  ctx.textAlign = "left";
  ctx.textBaseline = "top";
  ctx.fillStyle = ink;
  ctx.font = `700 74px ${FONT_DISPLAY}`;
  const titleLines = wrapLines(ctx, detail.album.name, STORY_WIDTH - 176, 2);
  titleLines.forEach((ln) => {
    ctx.fillText(ln, 88, ty);
    ty += 82;
  });

  ctx.fillStyle = muted;
  ctx.font = `500 40px ${FONT_BODY}`;
  ctx.fillText(truncateText(ctx, detail.album.artist, STORY_WIDTH - 176), 88, ty + 14);

  const ly = Math.max(ty + 96, sleeveY + sleeveSize + 266);
  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(88, ly);
  ctx.lineTo(STORY_WIDTH - 88, ly);
  ctx.stroke();

  const cols: Array<[string, string]> = [
    ["ANO", detail.album.year ? String(detail.album.year) : "—"],
    ["GÊNERO", getPrimaryGenreShort(detail)],
    ["FAIXAS", String(getTrackCount(detail))],
    ["DURAÇÃO", formatMinutesLabel(getTotalDurationMs(detail))],
  ];
  const colW = (STORY_WIDTH - 176) / 4;
  cols.forEach(([k, v], i) => {
    const cx = 88 + i * colW;
    ctx.fillStyle = subtle;
    ctx.font = `500 19px ${FONT_MONO}`;
    ctx.fillText(k, cx, ly + 28);
    ctx.fillStyle = ink;
    ctx.font = `600 26px ${FONT_BODY}`;
    ctx.fillText(truncateText(ctx, v, colW - 14), cx, ly + 60);
  });

  // Highlight track pill OR compact tracklist teaser
  const featured = findFeaturedTrack(detail, opts.featuredTrackId);
  const py = ly + 138;
  if (featured) {
    drawRoundedRect(ctx, 88, py, STORY_WIDTH - 176, 86, 22);
    ctx.fillStyle = isLight ? "rgba(20,18,19,0.06)" : "rgba(255,255,255,0.08)";
    ctx.fill();
    ctx.strokeStyle = isLight ? "rgba(20,18,19,0.12)" : "rgba(255,255,255,0.14)";
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.beginPath();
    ctx.arc(134, py + 43, 12, 0, Math.PI * 2);
    ctx.fillStyle = rgbStr(accentSafe);
    ctx.fill();

    ctx.textBaseline = "middle";
    ctx.textAlign = "left";
    ctx.fillStyle = ink;
    ctx.font = `500 29px ${FONT_BODY}`;
    ctx.fillText(
      truncateText(ctx, `Destaque · ${featured.title}`, STORY_WIDTH - 176 - 104),
      168,
      py + 44,
    );
  } else if (opts.showTracklist && detail.tracks.length > 0) {
    const teaser = detail.tracks.slice(0, 3).map((t) => t.title).join("  ·  ");
    ctx.textAlign = "left";
    ctx.textBaseline = "top";
    ctx.fillStyle = subtle;
    ctx.font = `500 22px ${FONT_MONO}`;
    ctx.fillText(truncateText(ctx, teaser, STORY_WIDTH - 176), 88, py + 24);
  }

  // Wordmark footer
  drawSarauWordmark(
    ctx,
    STORY_WIDTH / 2,
    STORY_HEIGHT - 220,
    46,
    ink,
    rgbStr(accentSafe),
    "center",
  );
  applySubtleGrain(ctx, isLight ? 0.03 : 0.045);
}

// ============================================================================
// 2. POSTER EDITORIAL SUÍÇO (supports Light & Dark!)
// ============================================================================
function renderPosterCard(
  ctx: CanvasRenderingContext2D,
  detail: AlbumDetail,
  coverImg: HTMLImageElement | null,
  palette: StoryPalette,
  opts: StoryCardOptions,
) {
  const isLight = opts.theme === "light";
  const paper = isLight ? "#f3eee5" : "#111012";
  const ink = isLight ? "#141213" : "#f5f1ea";
  const muted = isLight ? "#605952" : "rgba(245,241,234,0.62)";
  const line = isLight ? "rgba(20,18,19,0.18)" : "rgba(245,241,234,0.20)";
  const border = isLight ? "rgba(20,18,19,0.24)" : "rgba(245,241,234,0.24)";
  const strongLine = isLight ? "rgba(20,18,19,0.75)" : "rgba(245,241,234,0.72)";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;

  ctx.fillStyle = paper;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  const mx = 68;
  const myTop = 185;
  const myBot = 1735;
  ctx.strokeStyle = border;
  ctx.lineWidth = 2;
  ctx.strokeRect(mx, myTop, STORY_WIDTH - mx * 2, myBot - myTop);

  // Header bar
  const quality = opts.showQuality ? formatStoryQuality(detail.tracks, detail.album.audio_format) : "";
  const catNo = String(Math.max(1, getTrackCount(detail))).padStart(3, "0");
  ctx.textBaseline = "top";
  ctx.textAlign = "left";
  ctx.fillStyle = muted;
  ctx.font = `600 20px ${FONT_MONO}`;
  ctx.fillText(`CATÁLOGO DE ESCUTA · NO. ${catNo}`, mx + 34, myTop + 26);

  const headerRight = [detail.album.year ? String(detail.album.year) : null, quality || null]
    .filter(Boolean)
    .join(" · ");
  if (headerRight) {
    ctx.textAlign = "right";
    ctx.fillStyle = ink;
    ctx.fillText(headerRight, STORY_WIDTH - mx - 34, myTop + 26);
  }

  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(mx, myTop + 72);
  ctx.lineTo(STORY_WIDTH - mx, myTop + 72);
  ctx.stroke();

  // Sharp square artwork
  const covSize = STORY_WIDTH - (mx + 34) * 2;
  drawCoverWithShadow(
    ctx,
    coverImg,
    mx + 34,
    myTop + 102,
    covSize,
    4,
    palette,
    isLight ? 0.14 : 0.45,
    24,
    10,
    isLight ? "rgba(20,18,19,0.12)" : "rgba(255,255,255,0.14)",
  );

  // Album title + artist/genre + color swatches
  const ty = myTop + 102 + covSize + 30;
  ctx.textAlign = "left";
  ctx.textBaseline = "top";
  ctx.fillStyle = ink;
  ctx.font = `700 48px ${FONT_DISPLAY}`;
  ctx.fillText(
    truncateText(ctx, detail.album.name.toUpperCase(), covSize),
    mx + 34,
    ty,
  );

  ctx.fillStyle = muted;
  ctx.font = `600 25px ${FONT_BODY}`;
  ctx.fillText(
    truncateText(ctx, `${detail.album.artist}  /  ${getAlbumGenreLabel(detail)}`, covSize - 160),
    mx + 34,
    ty + 66,
  );

  const swY = ty + 66;
  palette.swatches.forEach((sw, i) => {
    const sx = STORY_WIDTH - mx - 34 - (4 - i) * 34 + 6;
    ctx.fillStyle = rgbStr(sw);
    ctx.fillRect(sx, swY, 26, 26);
    if (isLight && luminance(sw) > 225) {
      ctx.strokeStyle = "rgba(20,18,19,0.22)";
      ctx.lineWidth = 1;
      ctx.strokeRect(sx, swY, 26, 26);
    }
  });

  // Tracklist (2 columns, up to 8 tracks with smart featured window)
  const tly = ty + 122;
  ctx.strokeStyle = strongLine;
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.moveTo(mx + 34, tly);
  ctx.lineTo(STORY_WIDTH - mx - 34, tly);
  ctx.stroke();

  if (opts.showTracklist && detail.tracks.length > 0) {
    const visible = pickVisibleTracks(detail.tracks, opts.featuredTrackId, 8);
    const colW = (covSize - 24) / 2;
    visible.forEach((item, i) => {
      const col = Math.floor(i / 4);
      const row = i % 4;
      const tx = mx + 34 + col * (colW + 24);
      const ry = tly + 28 + row * 50;
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = item.isFeatured ? rgbStr(accentSafe) : muted;
      ctx.font = `700 20px ${FONT_MONO}`;
      ctx.fillText(String(item.displayIndex).padStart(2, "0"), tx, ry + 3);

      ctx.fillStyle = item.isFeatured ? ink : isLight ? "rgba(20,18,19,0.88)" : "rgba(245,241,234,0.86)";
      ctx.font = `${item.isFeatured ? 700 : 500} 22px ${FONT_BODY}`;
      ctx.fillText(truncateText(ctx, item.track.title, colW - 46), tx + 42, ry);
    });
  } else {
    const featured = findFeaturedTrack(detail, opts.featuredTrackId);
    if (featured) {
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = rgbStr(accentSafe);
      ctx.font = `700 20px ${FONT_MONO}`;
      ctx.fillText("FAIXA DESTAQUE", mx + 34, tly + 42);
      ctx.fillStyle = ink;
      ctx.font = `700 38px ${FONT_DISPLAY}`;
      ctx.fillText(truncateText(ctx, featured.title, covSize), mx + 34, tly + 76);
    } else {
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = muted;
      ctx.font = `500 22px ${FONT_MONO}`;
      ctx.fillText(
        `${getTrackCount(detail)} FAIXAS  ·  ${formatMinutesLabel(getTotalDurationMs(detail))}`,
        mx + 34,
        tly + 80,
      );
    }
  }

  // Footer
  const fy = myBot - 84;
  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(mx, fy);
  ctx.lineTo(STORY_WIDTH - mx, fy);
  ctx.stroke();

  drawSarauWordmark(ctx, mx + 34, fy + 22, 36, ink, rgbStr(accentSafe), "left");

  ctx.textAlign = "right";
  ctx.textBaseline = "middle";
  ctx.fillStyle = muted;
  ctx.font = `500 19px ${FONT_MONO}`;
  const footerSpec = [
    `${getTrackCount(detail)} FAIXAS`,
    formatMinutesLabel(getTotalDurationMs(detail)),
    quality || null,
  ]
    .filter(Boolean)
    .join(" · ");
  ctx.fillText(footerSpec, STORY_WIDTH - mx - 34, fy + 41);

  applySubtleGrain(ctx, isLight ? 0.04 : 0.045);
}

// ============================================================================
// 3. VIDRO ATMOSFÉRICO
// ============================================================================
function renderGlassCard(
  ctx: CanvasRenderingContext2D,
  detail: AlbumDetail,
  coverImg: HTMLImageElement | null,
  palette: StoryPalette,
  opts: StoryCardOptions,
) {
  const isLight = opts.theme === "light";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;
  const ink = isLight ? "#151314" : "#fcf9f4";
  const muted = isLight ? "rgba(21,19,20,0.70)" : "rgba(245,238,230,0.82)";

  // Blurred full-bleed backdrop
  ctx.save();
  if (coverImg) {
    ctx.filter = "blur(68px) saturate(1.38)";
    const scale = Math.max(STORY_WIDTH / coverImg.naturalWidth, STORY_HEIGHT / coverImg.naturalHeight) * 1.15;
    const dw = coverImg.naturalWidth * scale;
    const dh = coverImg.naturalHeight * scale;
    ctx.drawImage(coverImg, (STORY_WIDTH - dw) / 2, (STORY_HEIGHT - dh) / 2, dw, dh);
    ctx.filter = "none";
  } else {
    const bgGrad = ctx.createLinearGradient(0, 0, STORY_WIDTH, STORY_HEIGHT);
    bgGrad.addColorStop(0, rgbStr(palette.accent, 0.7));
    bgGrad.addColorStop(1, rgbStr(palette.swatches[1] ?? FALLBACK_SWATCHES[1], 0.9));
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
  }
  ctx.restore();

  // Always reset filter outside save just in case
  ctx.filter = "none";

  // Tint veil & vignette
  ctx.fillStyle = isLight ? "rgba(246,241,234,0.44)" : "rgba(10,8,10,0.46)";
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  const vig = ctx.createRadialGradient(
    STORY_WIDTH / 2,
    STORY_HEIGHT * 0.48,
    180,
    STORY_WIDTH / 2,
    STORY_HEIGHT * 0.48,
    1120,
  );
  vig.addColorStop(0, isLight ? "rgba(255,252,248,0.12)" : "rgba(0,0,0,0)");
  vig.addColorStop(1, isLight ? "rgba(220,210,198,0.52)" : "rgba(8,7,9,0.58)");
  ctx.fillStyle = vig;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  // Central frosted glass card
  const cardX = 84;
  const cardY = 265;
  const cardW = STORY_WIDTH - 168;
  const cardH = 1310;

  ctx.save();
  ctx.shadowColor = isLight ? "rgba(20,18,19,0.18)" : "rgba(0,0,0,0.55)";
  ctx.shadowBlur = 54;
  ctx.shadowOffsetY = 30;
  drawRoundedRect(ctx, cardX, cardY, cardW, cardH, 52);
  ctx.fillStyle = isLight ? "rgba(250,246,240,0.62)" : "rgba(18,15,16,0.54)";
  ctx.fill();
  ctx.restore();

  drawRoundedRect(ctx, cardX, cardY, cardW, cardH, 52);
  ctx.strokeStyle = isLight ? "rgba(20,18,19,0.16)" : "rgba(255,255,255,0.28)";
  ctx.lineWidth = 2;
  ctx.stroke();

  const pad = 54;
  const covSize = cardW - pad * 2;
  drawCoverWithShadow(
    ctx,
    coverImg,
    cardX + pad,
    cardY + pad,
    covSize,
    32,
    palette,
    isLight ? 0.24 : 0.50,
    32,
    18,
    isLight ? "rgba(20,18,19,0.10)" : "rgba(255,255,255,0.18)",
  );

  // Title, artist, optional featured track
  const cy = cardY + pad + covSize + 44;
  ctx.textAlign = "center";
  ctx.textBaseline = "top";
  ctx.fillStyle = ink;
  ctx.font = `700 48px ${FONT_DISPLAY}`;
  ctx.fillText(truncateText(ctx, detail.album.name, covSize), STORY_WIDTH / 2, cy);

  ctx.fillStyle = muted;
  ctx.font = `500 34px ${FONT_BODY}`;
  ctx.fillText(truncateText(ctx, detail.album.artist, covSize), STORY_WIDTH / 2, cy + 66);

  const featured = findFeaturedTrack(detail, opts.featuredTrackId);
  let waveY = cy + 160;
  if (featured) {
    ctx.fillStyle = rgbStr(accentSafe);
    ctx.font = `600 22px ${FONT_MONO}`;
    ctx.fillText(
      truncateText(ctx, `♪  ${featured.title}`, covSize),
      STORY_WIDTH / 2,
      cy + 122,
    );
    waveY = cy + 190;
  }

  // Minimalist waveform graphic (deterministic per album)
  const bars = 34;
  const barW = 10;
  const gap = 10;
  const totalBw = bars * barW + (bars - 1) * gap;
  const bx0 = (STORY_WIDTH - totalBw) / 2;
  let seed = 0;
  for (let i = 0; i < detail.album.id.length; i += 1) {
    seed = (seed * 31 + detail.album.id.charCodeAt(i)) >>> 0;
  }
  const rand = () => {
    seed = (seed * 1664525 + 1013904223) >>> 0;
    return seed / 0xffffffff;
  };
  for (let i = 0; i < bars; i += 1) {
    const bh = 14 + Math.round(rand() * 40);
    const active = i < 20;
    ctx.fillStyle = active
      ? rgbStr(accentSafe, 0.96)
      : isLight
        ? "rgba(21,19,20,0.18)"
        : "rgba(255,255,255,0.28)";
    drawRoundedRect(ctx, bx0 + i * (barW + gap), waveY - bh / 2, barW, bh, 5);
    ctx.fill();
  }

  // Spec pill
  const quality = opts.showQuality ? formatStoryQuality(detail.tracks, detail.album.audio_format) : "";
  const pillParts = [
    detail.album.year ? String(detail.album.year) : null,
    quality || null,
    `${getTrackCount(detail)} FAIXAS`,
  ].filter(Boolean);
  if (pillParts.length > 0) {
    const pillText = pillParts.join("  ·  ");
    ctx.font = `600 21px ${FONT_MONO}`;
    const pw = ctx.measureText(pillText).width + 60;
    const px0 = (STORY_WIDTH - pw) / 2;
    const py0 = waveY + 56;
    drawRoundedRect(ctx, px0, py0, pw, 54, 27);
    ctx.fillStyle = isLight ? "rgba(21,19,20,0.08)" : "rgba(255,255,255,0.12)";
    ctx.fill();
    ctx.strokeStyle = isLight ? "rgba(21,19,20,0.14)" : "rgba(255,255,255,0.24)";
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillStyle = ink;
    ctx.fillText(pillText, STORY_WIDTH / 2, py0 + 27);
  }

  drawSarauWordmark(
    ctx,
    STORY_WIDTH / 2,
    cardY + cardH + 74,
    46,
    ink,
    rgbStr(accentSafe),
    "center",
  );
  applySubtleGrain(ctx, isLight ? 0.03 : 0.045);
}

// ============================================================================
// 4. ENCARTE OBI
// ============================================================================
function renderObiCard(
  ctx: CanvasRenderingContext2D,
  detail: AlbumDetail,
  coverImg: HTMLImageElement | null,
  palette: StoryPalette,
  opts: StoryCardOptions,
) {
  const isLight = opts.theme === "light";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;
  const bg = isLight ? "#f4efe6" : "#0c0b0c";
  const ink = isLight ? "#151314" : "#fcf8f2";
  const muted = isLight ? "rgba(21,19,20,0.66)" : "rgba(242,236,228,0.78)";
  const subtle = isLight ? "rgba(21,19,20,0.44)" : "rgba(240,236,228,0.42)";
  const line = isLight ? "rgba(21,19,20,0.14)" : "rgba(255,255,255,0.16)";

  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  drawRadialGlow(ctx, 820, 440, 740, palette.accent, isLight ? 0.16 : 0.34);

  // Left vertical OBI strip
  const obiX = 72;
  const obiW = 118;
  const obiTop = 210;
  const obiBot = 1700;
  drawRoundedRect(ctx, obiX, obiTop, obiW, obiBot - obiTop, 22);
  ctx.fillStyle = rgbStr(palette.accent);
  ctx.fill();

  const obiInk = contrastInk(palette.accent);
  const obiMuted = luminance(palette.accent) > 138 ? "rgba(16,14,14,0.42)" : "rgba(250,246,240,0.42)";

  const quality = opts.showQuality ? formatStoryQuality(detail.tracks, detail.album.audio_format) : "";
  const stripLabel = [
    "SARAU LOSSLESS",
    detail.album.year ? String(detail.album.year) : null,
    quality || null,
  ]
    .filter(Boolean)
    .join("  ·  ");

  ctx.save();
  ctx.translate(obiX + obiW / 2, obiTop + (obiBot - 140 - obiTop) / 2);
  ctx.rotate(-Math.PI / 2);
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillStyle = obiInk;
  ctx.font = `700 23px ${FONT_MONO}`;
  ctx.fillText(stripLabel, 0, 0);
  ctx.restore();

  ctx.strokeStyle = obiMuted;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(obiX + 24, obiBot - 140);
  ctx.lineTo(obiX + obiW - 24, obiBot - 140);
  ctx.stroke();

  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillStyle = obiInk;
  ctx.font = `700 40px ${FONT_DISPLAY}`;
  ctx.fillText("LP", obiX + obiW / 2, obiBot - 88);
  ctx.font = `700 22px ${FONT_MONO}`;
  ctx.fillText(String(getTrackCount(detail)).padStart(3, "0"), obiX + obiW / 2, obiBot - 44);

  // Right content column
  const rx = obiX + obiW + 46;
  const rw = STORY_WIDTH - rx - 72;

  drawCoverWithShadow(
    ctx,
    coverImg,
    rx,
    obiTop,
    rw,
    20,
    palette,
    isLight ? 0.24 : 0.60,
    42,
    24,
    isLight ? "rgba(21,19,20,0.12)" : "rgba(255,255,255,0.16)",
  );

  // 4-color DNA bar
  const py = obiTop + rw + 34;
  const swW = (rw - 36) / 4;
  palette.swatches.forEach((sw, i) => {
    drawRoundedRect(ctx, rx + i * (swW + 12), py, swW, 18, 9);
    ctx.fillStyle = rgbStr(sw);
    ctx.fill();
  });

  // Title & Artist
  let ty = py + 48;
  ctx.textAlign = "left";
  ctx.textBaseline = "top";
  ctx.fillStyle = ink;
  ctx.font = `700 66px ${FONT_DISPLAY}`;
  const titleLines = wrapLines(ctx, detail.album.name, rw, 2);
  titleLines.forEach((ln) => {
    ctx.fillText(ln, rx, ty);
    ty += 74;
  });

  ctx.fillStyle = muted;
  ctx.font = `600 38px ${FONT_BODY}`;
  ctx.fillText(truncateText(ctx, detail.album.artist, rw), rx, ty + 10);

  // Tracklist preview (up to 5 tracks, smart window for featured)
  const tly = ty + 78;
  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(rx, tly);
  ctx.lineTo(rx + rw, tly);
  ctx.stroke();

  if (opts.showTracklist && detail.tracks.length > 0) {
    const visible = pickVisibleTracks(detail.tracks, opts.featuredTrackId, 5);
    visible.forEach((item, i) => {
      const ry = tly + 26 + i * 50;
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = item.isFeatured ? rgbStr(accentSafe) : subtle;
      ctx.font = `600 21px ${FONT_MONO}`;
      ctx.fillText(String(item.displayIndex).padStart(2, "0"), rx, ry + 3);

      ctx.fillStyle = item.isFeatured ? ink : isLight ? "rgba(21,19,20,0.78)" : "rgba(252,248,242,0.74)";
      ctx.font = `${item.isFeatured ? 700 : 400} 25px ${FONT_BODY}`;
      ctx.fillText(truncateText(ctx, item.track.title, rw - 54), rx + 50, ry);
    });
  } else {
    const featured = findFeaturedTrack(detail, opts.featuredTrackId);
    if (featured) {
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = rgbStr(accentSafe);
      ctx.font = `600 20px ${FONT_MONO}`;
      ctx.fillText("DESTAQUE", rx, tly + 32);
      ctx.fillStyle = ink;
      ctx.font = `600 32px ${FONT_DISPLAY}`;
      ctx.fillText(truncateText(ctx, featured.title, rw), rx, tly + 66);
    }
  }

  // Footer
  drawSarauWordmark(ctx, rx, obiBot - 52, 42, ink, rgbStr(accentSafe), "left");

  ctx.textAlign = "right";
  ctx.textBaseline = "alphabetic";
  ctx.fillStyle = subtle;
  ctx.font = `500 20px ${FONT_MONO}`;
  ctx.fillText(truncateText(ctx, getAlbumGenreLabel(detail), rw - 240), rx + rw, obiBot - 16);

  applySubtleGrain(ctx, isLight ? 0.03 : 0.045);
}

export function renderAlbumStoryCanvas(
  detail: AlbumDetail,
  coverImg: HTMLImageElement | null,
  palette: StoryPalette,
  opts: StoryCardOptions,
  targetCanvas?: HTMLCanvasElement,
): HTMLCanvasElement {
  const canvas = targetCanvas ?? document.createElement("canvas");
  if (canvas.width !== STORY_WIDTH) canvas.width = STORY_WIDTH;
  if (canvas.height !== STORY_HEIGHT) canvas.height = STORY_HEIGHT;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    throw new Error("Canvas 2D indisponível neste navegador.");
  }

  ctx.clearRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
  switch (opts.style) {
    case "vinyl":
      renderVinylCard(ctx, detail, coverImg, palette, opts);
      break;
    case "poster":
      renderPosterCard(ctx, detail, coverImg, palette, opts);
      break;
    case "glass":
      renderGlassCard(ctx, detail, coverImg, palette, opts);
      break;
    case "obi":
      renderObiCard(ctx, detail, coverImg, palette, opts);
      break;
  }
  return canvas;
}

export function buildStoryFilename(detail: AlbumDetail, style: StoryStyle): string {
  const slug = `${detail.album.artist}-${detail.album.name}`
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 48);
  return `sarau-${slug || "album"}-${style}.png`;
}

export function downloadStoryCardPng(canvas: HTMLCanvasElement, filename: string): void {
  const url = canvas.toDataURL("image/png");
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
}

export async function copyStoryCardToClipboard(canvas: HTMLCanvasElement): Promise<boolean> {
  if (typeof navigator === "undefined" || !navigator.clipboard || typeof ClipboardItem === "undefined") {
    return false;
  }
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"));
  if (!blob) return false;
  await navigator.clipboard.write([new ClipboardItem({ "image/png": blob })]);
  return true;
}
